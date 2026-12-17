/*
 * Copyright (c) 2026 Mattia Marelli
 *
 * Permission is hereby granted, free of charge, to any person
 * obtaining a copy of this software and associated documentation
 * files (the "Software"), to deal in the Software without
 * restriction, including without limitation the rights to use,
 * copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the
 * Software is furnished to do so, subject to the following
 * conditions:
 *
 * The above copyright notice and this permission notice shall be
 * included in all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
 * EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES
 * OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND
 * NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT
 * HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING
 * FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR
 * OTHER DEALINGS IN THE SOFTWARE.
 */

package org.mth.cleaner

import org.tinylog.Logger
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import kotlin.io.path.extension
import kotlin.io.path.name

/**
 * Selects the files whose name starts with [prefix] and ends with [suffix], with at least one character between them,
 * or, if [exact], the files named [suffix]. Names are compared in lower case: [prefix] and [suffix] are lower case.
 *
 * If [source] is given, a file `X<suffix>` matches only when `X.<source>` exists in the same folder:
 * e.g. `main.aux` is removed only if `main.tex` is there. It applies only to rules without [prefix].
 *
 * [label] is what the user sees: the pattern as written, without the `*` when it is only a suffix.
 */
data class Rule(
    val suffix: String,
    val source: String? = null,
    val exact: Boolean = false,
    val label: String = suffix,
    val prefix: String = "",
) {
    /** Whether a file named [lowerName], in lower case, is selected; the [source] condition is not checked */
    fun matches(lowerName: String): Boolean = if (exact) {
        lowerName == suffix
    } else {
        lowerName.length > prefix.length + suffix.length && lowerName.startsWith(prefix) && lowerName.endsWith(suffix)
    }

    /** The pattern as written in a profile, `*` included */
    val pattern: String get() = if (exact || prefix.isNotEmpty()) label else "*$label"
}

/** Folders of version control systems: never entered, whatever the profile */
val VERSION_CONTROL_FOLDERS = listOf(".git", ".hg", ".svn", ".bzr") // NON-NLS

/**
 * A file selected by a rule, with its size at scan time
 */
data class FileEntry(val path: Path, val size: Long)

/**
 * The files of a folder matched by a rule
 */
data class RuleMatch(val rule: Rule, val files: List<FileEntry>)

sealed interface Profile {
    /** Stable identifier, saved in the preferences: the file name for the profiles read from file */
    val id: String

    /** Name shown to the user */
    val name: String

    /** Whether the rules found are selected right after a scan */
    val preselect: Boolean

    /** The rule matching [file], or null */
    fun match(file: Path): Rule?

    /** Patterns of the folders not entered when scanning subfolders, besides [VERSION_CONTROL_FOLDERS] */
    val skipped: List<Rule> get() = emptyList()

    /** Whether a subfolder named [name] is not entered when scanning subfolders */
    fun skipsFolder(name: String): Boolean {
        val lower = name.lowercase()
        return lower in VERSION_CONTROL_FOLDERS || skipped.any { it.matches(lower) }
    }
}

/**
 * One rule for each extension found: the original behaviour of the application
 */
object AllExtensions : Profile {
    override val id = "extensions" // NON-NLS
    override val name: String get() = ApplicationContext.i18nString("profile.extensions")
    override val preselect = false

    override fun match(file: Path): Rule? {
        val ext = file.extension.lowercase()
        return if (ext.isEmpty()) null else Rule(".$ext")
    }
}

/**
 * A fixed set of rules; an exact name wins over a pattern, and when more patterns match, the longest one
 * (prefix plus suffix) wins
 */
class RuleProfile(
    override val id: String,
    override val name: String,
    rules: List<Rule>,
    override val preselect: Boolean = true,
    override val skipped: List<Rule> = emptyList(),
) : Profile {

    val rules = rules.sortedByDescending { it.prefix.length + it.suffix.length }

    private val exactNames = rules.filter { it.exact }.associateBy { it.suffix }
    private val patterns = this.rules.filterNot { it.exact }

    override fun match(file: Path): Rule? {
        val name = file.name
        val lower = name.lowercase()
        exactNames[lower]?.let { return it }
        val rule = patterns.firstOrNull { it.matches(lower) } ?: return null

        if (rule.source != null) {
            val stem = name.substring(0, name.length - rule.suffix.length)
            if (!Files.isRegularFile(file.resolveSibling("$stem.${rule.source}"))) {
                return null
            }
        }
        return rule
    }
}

/**
 * Collects the files under [root] matched by [profile], grouped by rule and sorted by suffix.
 * Symbolic links are never followed nor matched; the subfolders skipped by [profile] are not entered.
 */
fun scanFolder(root: Path, recursive: Boolean, profile: Profile, cancelled: () -> Boolean = { false }): List<RuleMatch> {
    val matches = HashMap<Rule, MutableList<FileEntry>>()

    fun visit(file: Path, attrs: BasicFileAttributes) {
        if (!attrs.isRegularFile) return
        val rule = profile.match(file) ?: return
        matches.getOrPut(rule) { mutableListOf() }.add(FileEntry(file, attrs.size()))
    }

    if (recursive) {
        Files.walkFileTree(
            root,
            object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult =
                    if (dir != root && profile.skipsFolder(dir.name)) FileVisitResult.SKIP_SUBTREE else FileVisitResult.CONTINUE

                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    visit(file, attrs)
                    return if (cancelled()) FileVisitResult.TERMINATE else FileVisitResult.CONTINUE
                }

                override fun visitFileFailed(file: Path, exc: IOException) = FileVisitResult.CONTINUE
            },
        )
    } else {
        Files.newDirectoryStream(root).use { stream ->
            for (file in stream) {
                try {
                    visit(file, Files.readAttributes(file, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS))
                } catch (e: IOException) {
                    Logger.warn { "Cannot read $file" } // NON-NLS
                }
            }
        }
    }

    return matches.map { (rule, files) -> RuleMatch(rule, files.sortedBy { it.path }) }.sortedBy { it.rule.label.lowercase() }
}
