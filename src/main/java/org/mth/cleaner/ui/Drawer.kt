package org.mth.cleaner.ui

import net.miginfocom.swing.MigLayout
import org.mth.cleaner.ApplicationContext.i18nString
import org.mth.cleaner.Settings
import org.mth.execute
import java.awt.BorderLayout
import java.awt.Dimension
import javax.swing.Icon
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.SwingConstants
import javax.swing.SwingUtilities
import javax.swing.UIManager
import javax.swing.border.EmptyBorder

class Drawer(val scenePanel: JPanel) : JPanel() {

    abstract class Scene : JPanel() {
        abstract fun onShow()

        open fun onHide() {}

        /** Shows the state saved in [settings] */
        open fun applySettings(settings: Settings) {}

        /** Saves the state of the scene into [settings] */
        open fun storeSettings(settings: Settings) {}
    }

    private data class SceneInfo(val title: String, val icon: Icon, val scene: Scene)

    private val scenes = ArrayList<SceneInfo>(3)

    private val buttonPanel = JPanel(MigLayout("insets 0 0 0 0", "[fill, grow]")).apply {
        // NON-NLS
        isOpaque = false
    }

    private val footer = JPanel(BorderLayout()).apply { isOpaque = false }

    fun getScenes(): Collection<Scene> = scenes.map { it.scene }

    /**
     * A component shown at the bottom of the drawer, above the version
     */
    fun setFooter(component: JComponent) {
        footer.removeAll()
        footer.add(component, BorderLayout.CENTER)
    }

    fun addScene(title: String, icon: Icon, scene: Scene) {
        scene.isOpaque = false
        scene.background = UIManager.getColor("sceneBackground")
        scenes.add(SceneInfo(title, icon, scene))

        if (scenes.size == 1) {
            buttonPanel.add(createSceneButton(SceneInfo(title, icon, scene)), "wrap, growx, gapy 25") // NON-NLS
        } else {
            buttonPanel.add(createSceneButton(SceneInfo(title, icon, scene)), "wrap, growx") // NON-NLS
        }

        if (scenes.size == 1) {
            applyScene(scenes[0])
        }
    }

    private fun applyScene(info: SceneInfo) = execute {
        scenePanel.removeAll()
        scenePanel.add(info.scene, BorderLayout.CENTER)

        buttonPanel.components.filterIsInstance<JButton>().forEach {
            val sceneInfo = it.getClientProperty("info") as SceneInfo

            if (info == sceneInfo) {
                it.background = UIManager.getColor("lightPrimaryColor")
            } else {
                it.background = UIManager.getColor("Drawer.background")
            }
        }

        SwingUtilities.updateComponentTreeUI(info.scene)
        info.scene.onShow()
    }

    private fun createSceneButton(info: SceneInfo) = JButton(info.title).apply {
        border = EmptyBorder(0, 0, 0, 15)
        foreground = UIManager.getColor("primaryForeground")
        background = UIManager.getColor("Drawer.background")
        font = UIManager.getFont("large.font")
        minimumSize = Dimension(100, 50)
        iconTextGap = 9
        icon = info.icon
        putClientProperty("info", info)
        addActionListener {
            if (info.scene !in scenePanel.components) {
                applyScene(info)
            }
        }
    }

    init {
        layout = BorderLayout()
        isOpaque = true
        background = UIManager.getColor("Drawer.background")
        minimumSize = Dimension(160, 200)
        preferredSize = minimumSize

        val appIconLabel = JLabel().apply {
            icon = Icons.logo(46)
            horizontalAlignment = SwingConstants.CENTER
        }

        val appNameLabel = JLabel().apply {
            text = i18nString("app.name")
            horizontalAlignment = SwingConstants.CENTER
            font = UIManager.getFont("h1.regular.font")
        }

        val versionLabel = JLabel().apply {
            text = i18nString("app.versionLabel").format(i18nString("app.version"))
            font = UIManager.getFont("medium.font")
            horizontalAlignment = SwingConstants.CENTER
            border = EmptyBorder(0, 0, 15, 0)
        }

        buttonPanel.add(appIconLabel, "gapy 20, wrap") // NON-NLS
        buttonPanel.add(appNameLabel, "wrap") // NON-NLS

        add(buttonPanel, BorderLayout.CENTER)
        add(
            JPanel(BorderLayout()).apply {
                isOpaque = false
                add(footer, BorderLayout.NORTH)
                add(versionLabel, BorderLayout.CENTER)
            },
            BorderLayout.SOUTH,
        )
    }
}
