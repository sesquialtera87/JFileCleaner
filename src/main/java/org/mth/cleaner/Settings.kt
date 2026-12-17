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
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties

/**
 * The user preferences, read from and written to a properties file
 */
class Settings {

    /** Folder shown when the application starts; null for the home folder */
    var lastFolder: File? = null

    /** Whether files go to the system trash instead of being deleted */
    var useTrash = true

    /** Whether subfolders are scanned too */
    var recursive = false

    /** Id of the selected profile; null for the default one */
    var profileId: String? = null

    var theme = ThemeChoice.SYSTEM

    var windowWidth = 1140

    var windowHeight = 700

    val recentFolders = FolderHistory()

    /** Writes the settings to [file]; a failure is only logged */
    @Suppress("HardCodedStringLiteral")
    fun save(file: Path) {
        val properties = Properties().apply {
            lastFolder?.let { setProperty("last-folder", it.toPath().normalize().toAbsolutePath().toString()) }
            setProperty("use-trash", useTrash.toString())
            setProperty("recursive", recursive.toString())
            profileId?.let { setProperty("profile", it) }
            setProperty("theme", theme.id)
            setProperty("frame.width", windowWidth.toString())
            setProperty("frame.height", windowHeight.toString())

            val folders = recentFolders.entries
            setProperty("chronology.count", folders.size.toString())
            folders.forEachIndexed { i, entry ->
                setProperty("chronology.$i.path", entry.path.normalize().toString())
                setProperty("chronology.$i.timestamp", entry.timestamp.toString())
            }
        }

        try {
            Files.newOutputStream(file).use { properties.store(it, null) }
        } catch (e: IOException) {
            Logger.error(e, "Cannot save the settings to $file") // NON-NLS
        }
    }

    companion object {

        /** Reads the settings from [file]; missing or invalid values keep their default */
        @Suppress("HardCodedStringLiteral")
        fun load(file: Path): Settings {
            val properties = Properties()
            if (Files.exists(file)) {
                try {
                    Files.newInputStream(file).use { properties.load(it) }
                } catch (e: IOException) {
                    Logger.error(e, "Cannot load the settings from $file") // NON-NLS
                }
            }

            return Settings().apply {
                lastFolder = properties.getProperty("last-folder")?.let { File(it) }
                useTrash = properties.getProperty("use-trash")?.toBoolean() ?: useTrash
                recursive = properties.getProperty("recursive")?.toBoolean() ?: recursive
                profileId = properties.getProperty("profile")
                theme = ThemeChoice.of(properties.getProperty("theme"))
                windowWidth = properties.getProperty("frame.width")?.toIntOrNull() ?: windowWidth
                windowHeight = properties.getProperty("frame.height")?.toIntOrNull() ?: windowHeight

                val count = properties.getProperty("chronology.count")?.toIntOrNull() ?: 0
                for (i in 0 until count) {
                    val path = properties.getProperty("chronology.$i.path") ?: continue
                    val timestamp = properties.getProperty("chronology.$i.timestamp")?.toLongOrNull() ?: 0
                    recentFolders.add(Path.of(path), timestamp)
                }
            }
        }
    }
}
