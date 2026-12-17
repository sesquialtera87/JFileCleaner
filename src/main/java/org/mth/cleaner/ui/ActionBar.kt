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
import net.miginfocom.swing.MigLayout
import org.mth.cleaner.ApplicationContext.i18nString
import org.mth.swing.ToggleButton
import org.mth.swing.ToggleListener
import java.awt.CardLayout
import java.awt.Color
import java.awt.Desktop
import java.awt.Dimension
import javax.swing.BoxLayout
import javax.swing.JButton
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JProgressBar
import javax.swing.Timer
import javax.swing.UIManager
import javax.swing.border.EmptyBorder

/**
 * The bar at the bottom of the cleaner: the trash option and the clean button, replaced by the progress while a clean runs.
 *
 * @param onClean the clean button was pressed
 * @param onTrashChanged the trash option was changed by the user
 * @param onStop the stop button was pressed during a clean
 */
internal class ActionBar(private val onClean: () -> Unit, private val onTrashChanged: () -> Unit, private val onStop: () -> Unit) :
    Card(CardLayout()) {

    val trashSupported = Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.MOVE_TO_TRASH)

    private val trashToggleButton = ToggleButton().apply {
        foreground = UIManager.getColor("primaryColor")
        preferredSize = Dimension(46, 26)
        minimumSize = preferredSize
        isEnabled = trashSupported
        addEventToggleSelected(object : ToggleListener {
            override fun onSelected(selected: Boolean) = onTrashChanged()
            override fun onAnimated(animated: Float) {}
        })
    }

    private val trashHintLabel = JLabel().apply {
        font = uiFont("small.font")
    }

    private val cleanButton = JButton().apply {
        font = uiFont("h4.font")
        setMnemonic('C')
        iconTextGap = 10
        putClientProperty("JComponent.roundRect", true)
        addActionListener { onClean() }
    }

    private val resultLabel = JLabel().apply {
        iconTextGap = 8
    }

    /** Hides the result of the last clean after a few seconds */
    private val resultTimer = Timer(8000) { clearResult() }.apply { isRepeats = false }

    private val progressLabel = JLabel().apply {
        font = uiFont("semibold.font")
        foreground = uiColor("grayForeground")
    }

    private val progressFileLabel = JLabel().apply {
        font = uiFont("small.font")
    }

    private val progressBar = JProgressBar().apply {
        putClientProperty(FlatClientProperties.STYLE, "arc: 999; foreground: \$primaryColor; background: \$Bar.trackColor")
    }

    private val stopButton = JButton(i18nString("progress.stop")).apply {
        font = uiFont("h4.font")
        putClientProperty("JComponent.roundRect", true)
        addActionListener {
            isEnabled = false
            onStop()
        }
    }

    /** Whether files go to the system trash instead of being deleted */
    var toTrash: Boolean
        get() = trashToggleButton.isSelected
        set(value) {
            trashToggleButton.isSelected = trashSupported && value
        }

    init {
        border = EmptyBorder(0, 0, 0, 0)

        val idlePanel = JPanel(MigLayout("insets 10 16 10 10, fill", "[][][grow, right][]", "[center]")).apply {
            // NON-NLS
            isOpaque = false
            add(trashToggleButton)
            JPanel().apply {
                isOpaque = false
                layout = BoxLayout(this, BoxLayout.Y_AXIS)
                add(
                    JLabel(i18nString("trashOption.text")).apply {
                        font = uiFont("semibold.font")
                        foreground = uiColor("grayForeground")
                    },
                )
                add(trashHintLabel)
            }.let { add(it, "gapx 10") } // NON-NLS
            add(resultLabel, "gapx 16 16") // NON-NLS
            add(cleanButton, "h 40!") // NON-NLS
        }

        val runningPanel = JPanel(MigLayout("insets 10 20 10 10, fill", "[grow, fill]24[]", "[]6[]4[]")).apply {
            // NON-NLS
            isOpaque = false
            add(progressLabel)
            add(stopButton, "span 1 3, h 40!, wrap") // NON-NLS
            add(progressBar, "h 8!, wrap") // NON-NLS
            add(progressFileLabel)
        }

        add(idlePanel, IDLE)
        add(runningPanel, RUNNING)
    }

    /** Updates the clean button and the trash hint for [count] selected files of [size] */
    fun update(count: Int, size: String) {
        trashHintLabel.text = i18nString(
            when {
                !trashSupported -> "trashOption.hint.unsupported"
                toTrash -> "trashOption.hint.on"
                else -> "trashOption.hint.off"
            },
        )

        cleanButton.isEnabled = count > 0
        cleanButton.text = when {
            count == 0 -> i18nString("clean.none")
            toTrash -> i18nCount("clean.trash", count).format("%,d".format(count), size)
            else -> i18nCount("clean.delete", count).format("%,d".format(count), size)
        }
        cleanButton.icon = Icons.get(if (toTrash) "trash-filled" else "circle-x-filled", 17, Color.WHITE)
        cleanButton.putClientProperty(FlatClientProperties.STYLE, if (toTrash) null else DANGER_STYLE)
    }

    /** Shows the progress of a clean of [total] files */
    fun startProgress(total: Int) {
        resultTimer.stop()
        clearResult()
        progressBar.maximum = total
        progressBar.value = 0
        progressLabel.text = i18nString("progress.title").format(0, total)
        progressFileLabel.text = " "
        stopButton.isEnabled = true
        (layout as CardLayout).show(this, RUNNING)
    }

    /** [done] files of [total] processed, [file] being the last one */
    fun progress(done: Int, total: Int, file: String) {
        progressBar.value = done
        progressLabel.text = i18nString("progress.title").format(done, total)
        progressFileLabel.text = file
    }

    /** Back to the clean button, showing for a while how the clean ended */
    fun finish(result: DeletionJob.Result) {
        (layout as CardLayout).show(this, IDLE)

        val parts = mutableListOf(
            i18nCount(if (result.toTrash) "result.trash" else "result.deleted", result.removed).format(result.removed),
        )
        if (result.failed > 0) parts += i18nCount("result.failed", result.failed).format(result.failed)
        if (result.stopped) parts += i18nString("result.stopped")

        val ok = result.failed == 0 && !result.stopped
        resultLabel.text = parts.joinToString(" \u00b7 ")
        resultLabel.foreground = uiColor(if (ok) "tile.green" else "tile.orange")
        resultLabel.icon = Icons.get(if (ok) "circle-check" else "alert-triangle", 17, if (ok) "tile.green" else "tile.orange")
        resultTimer.restart()
    }

    private fun clearResult() {
        resultLabel.text = null
        resultLabel.icon = null
    }

    private companion object {
        const val IDLE = "idle" // NON-NLS
        const val RUNNING = "running" // NON-NLS

        /** The clean button in red, when files are deleted for good */
        const val DANGER_STYLE = "background: \$dangerColor; focusedBackground: \$dangerColor; " +
            "hoverBackground: darken(\$dangerColor, 6%); pressedBackground: darken(\$dangerColor, 12%)" // NON-NLS
    }
}
