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
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import java.util.Properties
import kotlin.io.path.nameWithoutExtension

/**
 * Cleaning profiles, read from the `.properties` files of [folder], one profile per file:
 *
 * ```
 * name=LaTeX auxiliary files
 * source=tex
 * preselect=true
 * patterns=*.aux, *.log, *.synctex.gz
 * ```
 *
 * - `patterns` (required): comma separated, each one a file name with at most one `*` standing for any text:
 *   a suffix, e.g. `*.aux` or `*-blx.bib`, a prefix, e.g. `~$*`, both, e.g. `.~lock.*#`,
 *   or a whole file name, e.g. `Thumbs.db`
 * - `source` (optional): extension of the file that must exist next to a match, with the same base name;
 *   it applies only to the suffix patterns, those starting with `*`
 * - `name` (optional, default: the file name), also translated as `name_<language>`, e.g. `name_it`
 * - `preselect` (optional, default `true`)
 * - `skip` (optional): comma separated names of the subfolders not to enter, with the syntax of `patterns`,
 *   e.g. `node_modules, .venv`; the folders of version control, like `.git`, are always skipped
 *
 * The built-in profiles listed in `profiles/profiles.list` are copied into [folder] when missing.
 * A file with errors is skipped; the errors are collected in [errors].
 */
object ProfileStore {

    val folder: Path = ApplicationContext.APP_FOLDER.resolve("profiles") // NON-NLS

    private const val RESOURCES = "/org/mth/cleaner/profiles/" // NON-NLS

    /** Profiles currently available, "All extensions" first */
    var profiles: List<Profile> = listOf(AllExtensions)
        private set

    /** One message for each profile file that could not be loaded */
    var errors: List<String> = emptyList()
        private set

    fun byId(id: String?): Profile = profiles.firstOrNull { it.id == id } ?: AllExtensions

    /**
     * Copies the missing built-in profiles, then reads all the profile files
     */
    @Suppress("HardCodedStringLiteral")
    fun reload() {
        val errors = mutableListOf<String>()
        val loaded = mutableListOf<Profile>()

        try {
            Files.createDirectories(folder)
            installBuiltIns()
        } catch (e: IOException) {
            Logger.error(e, "Cannot prepare the profile folder $folder")
            errors += "$folder: ${e.message}"
        }

        try {
            Files.newDirectoryStream(folder, "*.properties").use { stream ->
                for (file in stream.sortedBy { it.fileName.toString().lowercase() }) {
                    try {
                        loaded += parse(file)
                    } catch (e: ProfileException) {
                        Logger.warn { "Profile skipped, ${file.fileName}: ${e.message}" }
                        errors += "${file.fileName}: ${e.message}"
                    } catch (e: IOException) {
                        Logger.warn { "Profile skipped, ${file.fileName}: ${e.message}" }
                        errors += "${file.fileName}: ${e.message}"
                    }
                }
            }
        } catch (e: IOException) {
            Logger.error(e, "Cannot read the profile folder $folder")
        }

        profiles = listOf(AllExtensions) + loaded.sortedBy { it.name.lowercase() }
        this.errors = errors
    }

    @Suppress("HardCodedStringLiteral")
    private fun installBuiltIns() {
        val index = javaClass.getResourceAsStream(RESOURCES + "profiles.list")?.bufferedReader(UTF_8)?.use { it.readLines() } ?: return

        index.map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.forEach { name ->
            val target = folder.resolve("$name.properties")
            if (Files.notExists(target)) {
                javaClass.getResourceAsStream("$RESOURCES$name.properties")?.use { Files.copy(it, target) }
                    ?: Logger.warn { "Built-in profile not found: $name" }
            }
        }
    }

    /** A profile file that cannot be used, with the reason in the user language */
    internal class ProfileException(message: String) : Exception(message)

    private fun message(key: String, vararg args: Any): String = ApplicationContext.i18nString("profile.error.$key").format(*args)

    /** Reads a profile file, named `<id>.properties`; throws [ProfileException] when it cannot be used */
    @Suppress("HardCodedStringLiteral")
    internal fun parse(file: Path): RuleProfile {
        val properties = Properties()
        Files.newBufferedReader(file, UTF_8).use { properties.load(it) }

        val id = file.nameWithoutExtension
        if (id == AllExtensions.id) throw ProfileException(message("reserved", id))

        val source = properties.getProperty("source")?.trim()?.removePrefix(".")?.ifEmpty { null }
        if (source != null && source.any { it in "*?/\\ ," }) throw ProfileException(message("source", source))

        val preselect = when (properties.getProperty("preselect")?.trim()?.lowercase()) {
            null, "", "true" -> true
            "false" -> false
            else -> throw ProfileException(message("preselect"))
        }

        val patterns = properties.getProperty("patterns")?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        if (patterns.isEmpty()) throw ProfileException(message("noPatterns"))

        val rules = patterns.map { pattern -> parsePattern(pattern, source) }
            .distinctBy { Triple(it.exact, it.prefix, it.suffix) }

        val skipped = properties.getProperty("skip")?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            .map { pattern -> parsePattern(pattern, null) }
            .distinctBy { Triple(it.exact, it.prefix, it.suffix) }

        // a translated name, e.g. name_it, wins over the plain one
        val name = sequenceOf("name_${Locale.getDefault().language}", "name")
            .mapNotNull { properties.getProperty(it)?.trim()?.ifEmpty { null } }
            .firstOrNull() ?: id
        return RuleProfile(id, name, rules, preselect, skipped)
    }

    /** A rule from a pattern with at most one `*`: a whole name, a suffix (`*.aux`), a prefix (`~$*`) or both (`.~lock.*#`) */
    private fun parsePattern(pattern: String, source: String?): Rule {
        if (pattern == "*" || pattern.count { it == '*' } > 1 || pattern.any { it in "?/\\" }) {
            throw ProfileException(message("pattern", pattern))
        }

        val star = pattern.indexOf('*')
        return when {
            star < 0 -> Rule(pattern.lowercase(), exact = true, label = pattern)

            star == 0 -> {
                val suffix = pattern.substring(1)
                if (source != null && suffix.equals(".$source", ignoreCase = true)) {
                    throw ProfileException(message("matchesSource", pattern))
                }
                Rule(suffix.lowercase(), source)
            }

            else -> Rule(pattern.substring(star + 1).lowercase(), label = pattern, prefix = pattern.substring(0, star).lowercase())
        }
    }
}
