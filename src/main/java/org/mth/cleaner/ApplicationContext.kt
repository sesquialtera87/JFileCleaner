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
import org.mth.cleaner.ui.installFonts
import java.awt.Dimension
import java.awt.Rectangle
import java.awt.Taskbar
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.nio.file.Path
import java.util.ResourceBundle
import javax.swing.JFrame
import javax.swing.SwingUtilities

/**
 * Entry point and application-wide state: user folder, settings and the main window
 */
object ApplicationContext {

    /** Folder of the user data: settings, history and profiles */
    @JvmField
    val APP_FOLDER: Path = Path.of(System.getProperty("user.home"), ".mthApp", "JFC").also { it.toFile().mkdirs() } // NON-NLS

    private val SETTINGS_FILE: Path = APP_FOLDER.resolve("preferences.properties") // NON-NLS

    /** The main window, set when it opens */
    @JvmStatic
    lateinit var frame: JFrame
        private set

    private lateinit var settings: Settings

    fun getBundle(): ResourceBundle = ResourceBundle.getBundle("org.mth.cleaner.application") // NON-NLS

    fun i18nString(key: String): String = getBundle().getString(key)

    /**
     * Creates the main window, placed at [bounds] or centred when null, and applies the settings once it is open
     */
    private fun openFrame(bounds: Rectangle?) {
        val window = MainWindow(settings.recentFolders)

        if (bounds != null) {
            window.bounds = bounds
        } else {
            window.preferredSize = Dimension(settings.windowWidth, settings.windowHeight)
            window.pack()
            window.setLocationRelativeTo(null)
        }

        window.addWindowListener(object : WindowAdapter() {
            override fun windowOpened(e: WindowEvent) = window.applySettings(settings)

            override fun windowClosing(e: WindowEvent) {
                window.storeSettings(settings)
                settings.save(SETTINGS_FILE)
            }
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
        old.storeSettings(settings)

        Themes.install(choice)
        settings.theme = choice
        settings.save(SETTINGS_FILE)

        val bounds = old.bounds
        old.dispose()
        openFrame(bounds)
    }

    @JvmStatic
    fun main(args: Array<String>) {
        settings = Settings.load(SETTINGS_FILE)
        installFonts()
        ProfileStore.reload()

        // Swing only on the event dispatch thread: on Windows FlatLaf updates the components there
        // while the first window opens, and a window built on the main thread can be caught half updated
        SwingUtilities.invokeLater {
            FlatLaf.registerCustomDefaultsSource("org.mth.cleaner") // NON-NLS
            Themes.install(settings.theme)
            openFrame(null)
        }
    }
}
