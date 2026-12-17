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

import com.formdev.flatlaf.FlatLaf
import org.mth.cleaner.ui.Icons
import org.mth.cleaner.ui.MainWindow
import org.mth.cleaner.ui.PathChronologyItem
import org.mth.cleaner.ui.installFonts
import org.tinylog.Logger
import java.awt.Dimension
import java.awt.Rectangle
import java.awt.Taskbar
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties
import java.util.ResourceBundle
import javax.swing.JFrame

/**
 * Entry point and application-wide state: user folder, preferences, recent folders and the main window
 */
object ApplicationContext {

    /** Folder of the user data: preferences, history and profiles */
    @JvmField
    val APP_FOLDER: Path = Path.of(System.getProperty("user.home"), ".mthApp", "JFC").also { it.toFile().mkdirs() } // NON-NLS

    private val PREFERENCES_FILE: Path = APP_FOLDER.resolve("preferences.properties") // NON-NLS

    /** The main window, set when it opens */
    @JvmStatic
    lateinit var frame: JFrame
        private set

    /** Recently used folders, most recent first */
    private val pathChronology = mutableListOf<PathChronologyItem>()

    fun addToChronology(path: Path) {
        val now = System.currentTimeMillis()
        val item = pathChronology.firstOrNull { it.path == path }

        if (item == null) {
            pathChronology += PathChronologyItem(path, now)
        } else {
            item.timestamp = now
        }

        pathChronology.sortByDescending { it.timestamp }
    }

    fun getChronology(maxElementCount: Int): List<PathChronologyItem> = pathChronology.take(maxElementCount)

    fun getBundle(): ResourceBundle = ResourceBundle.getBundle("org.mth.cleaner.application") // NON-NLS

    fun i18nString(key: String): String = getBundle().getString(key)

    private fun loadPreferences() = Properties().apply {
        if (Files.notExists(PREFERENCES_FILE)) return@apply // first run
        try {
            Files.newInputStream(PREFERENCES_FILE).use { load(it) }
        } catch (e: IOException) {
            Logger.error(e, "Cannot load application preferences") // NON-NLS
        }
    }

    /**
     * All the preferences: the ones of the window plus the folder chronology and the theme
     */
    @Suppress("HardCodedStringLiteral")
    private fun collectPreferences(frame: MainWindow) = Properties().apply {
        putAll(frame.getPreferences())
        setProperty("theme", Themes.choice.id)
        setProperty("chronology.count", pathChronology.size.toString())

        pathChronology.forEachIndexed { i, item ->
            setProperty("chronology.$i.path", item.path.normalize().toString())
            setProperty("chronology.$i.timestamp", item.timestamp.toString())
        }
    }

    private fun storePreferences(props: Properties) {
        try {
            Files.newOutputStream(PREFERENCES_FILE).use { props.store(it, null) }
        } catch (e: IOException) {
            Logger.error(e)
        }
    }

    /**
     * Creates the main window, placed at [bounds] or centred when null, and applies [preferences] once it is open
     */
    @Suppress("HardCodedStringLiteral")
    private fun openFrame(preferences: Properties, bounds: Rectangle?) {
        val window = MainWindow()

        if (bounds != null) {
            window.bounds = bounds
        } else {
            val width = preferences.getProperty("frame.width", "1140").toInt()
            val height = preferences.getProperty("frame.height", "700").toInt()
            window.preferredSize = Dimension(width, height)
            window.pack()
            window.setLocationRelativeTo(null)
        }

        window.addWindowListener(object : WindowAdapter() {
            override fun windowOpened(e: WindowEvent) = window.injectPreferences(preferences)

            override fun windowClosing(e: WindowEvent) = storePreferences(collectPreferences(window))
        })

        val icons = Icons.windowImages()
        window.iconImages = icons
        if (Taskbar.isTaskbarSupported() && Taskbar.getTaskbar().isSupported(Taskbar.Feature.ICON_IMAGE)) {
            Taskbar.getTaskbar().iconImage = icons.last() // macOS dock
        }

        frame = window
        window.isVisible = true
    }

    /**
     * Applies a new theme: the window is built again with the current state, at the same place
     */
    fun switchTheme(choice: ThemeChoice) {
        val old = frame as MainWindow
        val preferences = collectPreferences(old)

        Themes.install(choice)
        preferences.setProperty("theme", choice.id) // NON-NLS
        storePreferences(preferences)

        val bounds = old.bounds
        old.dispose()
        openFrame(preferences, bounds)
    }

    @Suppress("HardCodedStringLiteral")
    private fun restoreChronology(properties: Properties) {
        pathChronology.clear()

        val count = properties.getProperty("chronology.count", "0").toInt()
        for (i in 0 until count) {
            pathChronology += PathChronologyItem(
                Path.of(properties.getProperty("chronology.$i.path")),
                properties.getProperty("chronology.$i.timestamp").toLong(),
            )
        }

        // recent folders first
        pathChronology.sortByDescending { it.timestamp }
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val preferences = loadPreferences()

        installFonts()
        FlatLaf.registerCustomDefaultsSource("org.mth.cleaner") // NON-NLS
        Themes.install(ThemeChoice.of(preferences.getProperty("theme"))) // NON-NLS

        ProfileStore.reload()
        restoreChronology(preferences)

        openFrame(preferences, null)
    }
}
