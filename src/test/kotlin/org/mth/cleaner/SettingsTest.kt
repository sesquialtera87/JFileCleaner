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
import java.io.File
import java.nio.file.Path
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SettingsTest {

    @TempDir
    lateinit var dir: Path

    private val file: Path get() = dir.resolve("preferences.properties")

    /** Paths in the form of the system, e.g. `\\a` on Windows for `/a` */
    private fun paths(vararg names: String) = names.map { Path.of(it) }

    @Test
    fun `saved settings are read back`() {
        val saved = Settings().apply {
            lastFolder = dir.toFile()
            useTrash = false
            recursive = true
            profileId = "latex"
            theme = ThemeChoice.DARK
            windowWidth = 1300
            windowHeight = 820
            recentFolders.add(Path.of("/a"), 100)
            recentFolders.add(Path.of("/b"), 300)
            recentFolders.add(Path.of("/c"), 200)
        }
        saved.save(file)

        val read = Settings.load(file)
        assertEquals(dir.toFile().absoluteFile, read.lastFolder?.absoluteFile)
        assertEquals(false, read.useTrash)
        assertEquals(true, read.recursive)
        assertEquals("latex", read.profileId)
        assertEquals(ThemeChoice.DARK, read.theme)
        assertEquals(1300, read.windowWidth)
        assertEquals(820, read.windowHeight)
        assertEquals(paths("/b", "/c", "/a"), read.recentFolders.entries.map { it.path })
        assertEquals(listOf(300L, 200L, 100L), read.recentFolders.entries.map { it.timestamp })
    }

    @Test
    fun `a missing file gives the defaults`() {
        val settings = Settings.load(file)
        assertNull(settings.lastFolder)
        assertEquals(true, settings.useTrash)
        assertEquals(false, settings.recursive)
        assertNull(settings.profileId)
        assertEquals(ThemeChoice.SYSTEM, settings.theme)
        assertEquals(1140, settings.windowWidth)
        assertEquals(700, settings.windowHeight)
        assertEquals(emptyList(), settings.recentFolders.entries)
    }

    @Test
    fun `invalid values keep their default`() {
        file.writeText(
            """
            theme=purple
            frame.width=wide
            chronology.count=3
            chronology.0.path=/a
            chronology.0.timestamp=never
            chronology.2.path=/c
            chronology.2.timestamp=5
            """.trimIndent(),
        )
        val settings = Settings.load(file)
        assertEquals(ThemeChoice.SYSTEM, settings.theme)
        assertEquals(1140, settings.windowWidth)
        // the missing entry is skipped, a bad timestamp counts as the oldest
        assertEquals(paths("/c", "/a"), settings.recentFolders.entries.map { it.path })
    }

    @Test
    fun `opening a folder again moves it to the top`() {
        val history = FolderHistory()
        history.add(Path.of("/a"), 1)
        history.add(Path.of("/b"), 2)
        history.add(Path.of("/a"), 3)
        assertEquals(paths("/a", "/b"), history.entries.map { it.path })
    }

    @Test
    fun `the last folder is saved as an absolute path`() {
        Settings().apply { lastFolder = File("relative") }.save(file)
        assertEquals(File("relative").absoluteFile.normalize(), Settings.load(file).lastFolder)
    }
}
