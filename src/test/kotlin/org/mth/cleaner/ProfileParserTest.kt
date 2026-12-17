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
import java.nio.file.Path
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProfileParserTest {

    @TempDir
    lateinit var dir: Path

    private fun parse(content: String, id: String = "test"): RuleProfile {
        val file = dir.resolve("$id.properties")
        file.writeText(content)
        return ProfileStore.parse(file)
    }

    private fun invalid(content: String, id: String = "test") {
        assertFailsWith<ProfileStore.ProfileException> { parse(content, id) }
    }

    @Test
    fun `each kind of pattern becomes the right rule`() {
        val rules = parse("source=tex\npatterns=*.aux, ~$*, .~lock.*#, Thumbs.db").rules.associateBy { it.label }

        assertEquals(Rule(".aux", source = "tex"), rules[".aux"])
        assertEquals(Rule("", label = "~$*", prefix = "~$"), rules["~$*"])
        assertEquals(Rule("#", label = ".~lock.*#", prefix = ".~lock."), rules[".~lock.*#"])
        assertEquals(Rule("thumbs.db", exact = true, label = "Thumbs.db"), rules["Thumbs.db"])
    }

    @Test
    fun `the source applies only to suffix patterns`() {
        val rules = parse("source=tex\npatterns=*.aux, ~*.tmp").rules.associateBy { it.label }
        assertEquals("tex", rules[".aux"]?.source)
        assertNull(rules["~*.tmp"]?.source)
    }

    @Test
    fun `a leading dot of the source is ignored`() {
        assertEquals("tex", parse("source=.tex\npatterns=*.aux").rules.single().source)
    }

    @Test
    fun `patterns are split on commas and duplicates are dropped`() {
        val profile = parse("patterns=*.aux,  *.AUX , *.log,\\\n  *.toc")
        assertEquals(listOf(".aux", ".log", ".toc"), profile.rules.map { it.suffix }.sorted())
    }

    @Test
    fun `defaults apply when only the patterns are given`() {
        val profile = parse("patterns=*.aux", id = "my-profile")
        assertEquals("my-profile", profile.id)
        assertEquals("my-profile", profile.name)
        assertEquals(true, profile.preselect)
    }

    @Test
    fun `the name in the user language wins`() {
        assertEquals("English", parse("name=Plain\nname_en=English\nname_it=Italiano\npatterns=*.aux").name)
        assertEquals("Plain", parse("name=Plain\nname_it=Italiano\npatterns=*.aux").name)
    }

    @Test
    fun `preselect can be turned off`() {
        assertFalse(parse("preselect=false\npatterns=*.aux").preselect)
    }

    @Test
    fun `invalid patterns are rejected`() {
        listOf("*", "a*b*c", "a?b*", "dir/*.aux", "*.aux\\\\x").forEach { invalid("patterns=$it") }
    }

    @Test
    fun `a pattern matching the source files is rejected`() {
        invalid("source=tex\npatterns=*.aux, *.TEX")
    }

    @Test
    fun `invalid profiles are rejected`() {
        invalid("name=No patterns")
        invalid("patterns= , ")
        invalid("preselect=maybe\npatterns=*.aux")
        invalid("source=a*b\npatterns=*.aux")
        invalid("patterns=*.aux", id = AllExtensions.id)
    }

    @Test
    fun `skipped folders use the syntax of the patterns`() {
        val skipped = parse("patterns=*.pyc\nskip=.venv, *.egg-info, build-*, .VENV").skipped
        assertEquals(listOf(".venv", "*.egg-info", "build-*"), skipped.map { it.pattern })
        assertEquals(listOf(true, false, false), skipped.map { it.exact })
    }

    @Test
    fun `the source does not apply to skipped folders`() {
        assertNull(parse("source=tex\npatterns=*.aux\nskip=*.d").skipped.single().source)
    }

    @Test
    fun `without skip no folder is skipped but version control`() {
        val profile = parse("patterns=*.aux")
        assertEquals(emptyList(), profile.skipped)
        assertTrue(profile.skipsFolder(".git"))
        assertFalse(profile.skipsFolder("build"))
    }

    @Test
    fun `invalid skipped folders are rejected`() {
        listOf("*", "a*b*", "dir/sub", "a?").forEach { invalid("patterns=*.aux\nskip=$it") }
    }
}
