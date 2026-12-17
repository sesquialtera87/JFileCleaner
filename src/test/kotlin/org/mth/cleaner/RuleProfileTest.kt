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

import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createFile
import kotlin.io.path.name
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RuleProfileTest {

    @TempDir
    lateinit var dir: Path

    private fun file(name: String): Path = dir.resolve(name).also { it.parent.createDirectories() }.createFile()

    @Test
    fun `an exact name wins over a pattern`() {
        val exact = Rule("backup.tmp", exact = true, label = "backup.tmp")
        val profile = RuleProfile("t", "T", listOf(Rule(".tmp"), exact))
        assertEquals(exact, profile.match(file("backup.tmp")))
    }

    @Test
    fun `the longest pattern wins`() {
        val short = Rule(".tmp")
        val long = Rule(".tmp", label = "~*.tmp", prefix = "~")
        val profile = RuleProfile("t", "T", listOf(short, long))
        assertEquals(long, profile.match(file("~x.tmp")))
        assertEquals(short, profile.match(file("x.tmp")))
    }

    @Test
    fun `names are compared ignoring case`() {
        val profile = RuleProfile("t", "T", listOf(Rule(".aux"), Rule("thumbs.db", exact = true)))
        assertEquals(".aux", profile.match(file("MAIN.AUX"))?.label)
        assertEquals("thumbs.db", profile.match(file("Thumbs.DB"))?.label)
    }

    @Test
    fun `a rule with a source needs the source file next to the match`() {
        val profile = RuleProfile("t", "T", listOf(Rule(".aux", source = "tex")))
        file("main.tex")
        assertEquals(".aux", profile.match(file("main.aux"))?.label)
        assertNull(profile.match(file("orphan.aux")))
    }

    @Test
    fun `scanning groups the files by rule and descends only when recursive`() {
        val profile = RuleProfile("t", "T", listOf(Rule(".aux"), Rule(".log")))
        file("a.aux").writeText("12345")
        file("b.aux")
        file("c.log")
        file("keep.txt")
        file("sub/d.aux")

        val flat = scanFolder(dir, false, profile).associate { m -> m.rule.label to m.files.map { it.path.name } }
        assertEquals(mapOf(".aux" to listOf("a.aux", "b.aux"), ".log" to listOf("c.log")), flat)

        val deep = scanFolder(dir, true, profile).first { it.rule.label == ".aux" }
        assertEquals(listOf("a.aux", "b.aux", "d.aux"), deep.files.map { it.path.name })
        assertEquals(5, deep.files.sumOf { it.size })
    }

    @Test
    fun `symbolic links are not matched`() {
        val target = file("real.aux")
        val link = runCatching { Files.createSymbolicLink(dir.resolve("link.aux"), target) }.getOrNull() ?: return // not supported here
        val found = scanFolder(dir, true, RuleProfile("t", "T", listOf(Rule(".aux")))).flatMap { it.files }.map { it.path }
        assertEquals(listOf(target), found)
        assertTrue(Files.isSymbolicLink(link))
    }

    @Test
    fun `all extensions makes a rule for each extension`() {
        assertEquals(".pdf", AllExtensions.match(file("Paper.PDF"))?.label)
        assertNull(AllExtensions.match(file("Makefile")))
    }
}
