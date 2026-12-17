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

package org.mth.cleaner.ui

import com.formdev.flatlaf.FlatClientProperties
import org.mth.cleaner.ApplicationContext
import org.mth.cleaner.ApplicationContext.i18nString
import org.mth.cleaner.FolderHistory
import org.mth.cleaner.Settings
import org.mth.cleaner.ThemeChoice
import org.mth.cleaner.Themes
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Dimension
import java.awt.FlowLayout
import javax.swing.ButtonGroup
import javax.swing.JFrame
import javax.swing.JPanel
import javax.swing.JToggleButton
import javax.swing.SwingUtilities
import javax.swing.UIManager
import javax.swing.border.EmptyBorder

/**
 * The application window: the drawer on the left, with the theme buttons, and the selected scene
 *
 * @param recentFolders the folders opened recently, offered by the folder field
 */
@Suppress("JavaIoSerializableObjectMustHaveReadResolve")
class MainWindow(recentFolders: FolderHistory) : JFrame() {

    private val scenePanel = JPanel(BorderLayout()).apply {
        isOpaque = true
        background = UIManager.getColor("sceneBackground")
    }

    /** Follow the system, light, dark: a change rebuilds the window */
    private val themeButtons: List<JToggleButton> = ButtonGroup().let { group ->
        listOf(
            ThemeChoice.SYSTEM to "device-desktop",
            ThemeChoice.LIGHT to "sun",
            ThemeChoice.DARK to "moon",
        ).map { (choice, icon) ->
            JToggleButton(Icons.get(icon, 16, "primaryForeground")).apply {
                selectedIcon = Icons.get(icon, 16, Color.WHITE)
                toolTipText = i18nString("theme.${choice.id}")
                isSelected = Themes.choice == choice
                putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_TOOLBAR_BUTTON)
                addActionListener {
                    if (Themes.choice != choice) SwingUtilities.invokeLater { ApplicationContext.switchTheme(choice) }
                }
                group.add(this)
            }
        }
    }

    private val cleanerPanel = CleanerPanel(this, recentFolders).apply {
        // the theme cannot change while a clean runs, since the window would be rebuilt
        onBusyChanged = { busy -> themeButtons.forEach { it.isEnabled = !busy } }
    }

    private val drawer = Drawer(scenePanel).apply {
        setFooter(
            JPanel(FlowLayout(FlowLayout.CENTER, 2, 0)).apply {
                isOpaque = false
                border = EmptyBorder(0, 0, 14, 0)
                themeButtons.forEach { add(it) }
            },
        )
        addScene(i18nString("scene.clean.title"), Icons.get("trash", 22, "primaryForeground"), cleanerPanel)
        addScene(i18nString("scene.history.title"), Icons.get("history", 22, "primaryForeground"), HistoryPanel())
    }

    init {
        add(scenePanel, BorderLayout.CENTER)
        add(drawer, BorderLayout.WEST)

        title = i18nString("app.name")
        defaultCloseOperation = EXIT_ON_CLOSE
        preferredSize = Dimension(1140, 700)
        minimumSize = Dimension(1020, 600)
    }

    fun applySettings(settings: Settings) {
        drawer.getScenes().forEach { it.applySettings(settings) }
    }

    fun storeSettings(settings: Settings) {
        drawer.getScenes().forEach { it.storeSettings(settings) }
        settings.windowWidth = width
        settings.windowHeight = height
    }
}
