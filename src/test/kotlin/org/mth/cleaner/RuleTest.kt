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

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RuleTest {

    @Test
    fun `a suffix needs at least one character before it`() {
        val rule = Rule(".aux")
        assertTrue(rule.matches("main.aux"))
        assertFalse(rule.matches(".aux"))
        assertFalse(rule.matches("main.aux.pdf"))
    }

    @Test
    fun `a prefix needs at least one character after it`() {
        val rule = Rule("", prefix = "~$")
        assertTrue(rule.matches("~\$report.docx"))
        assertFalse(rule.matches("~$"))
        assertFalse(rule.matches("report~\$.docx"))
    }

    @Test
    fun `prefix and suffix need at least one character between them`() {
        val rule = Rule("#", prefix = ".~lock.")
        assertTrue(rule.matches(".~lock.notes.odt#"))
        assertFalse(rule.matches(".~lock.#"))
        assertFalse(rule.matches(".~lock.notes.odt"))
    }

    @Test
    fun `an exact rule matches only the whole name`() {
        val rule = Rule("thumbs.db", exact = true)
        assertTrue(rule.matches("thumbs.db"))
        assertFalse(rule.matches("old-thumbs.db"))
    }

    @Test
    fun `the label defaults to the suffix`() {
        assertEquals(".aux", Rule(".aux").label)
    }

    @Test
    fun `the pattern is written as in a profile`() {
        assertEquals("*.aux", Rule(".aux").pattern)
        assertEquals("~$*", Rule("", label = "~$*", prefix = "~$").pattern)
        assertEquals("Thumbs.db", Rule("thumbs.db", exact = true, label = "Thumbs.db").pattern)
    }
}
