/*
 * Copyright (c) 2025 Mattia Marelli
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

import com.formdev.flatlaf.ui.FlatUIUtils
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Dimension
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.Icon
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.UIManager
import javax.swing.border.EmptyBorder

/**
 * A dashboard tile: a coloured icon badge, a big value and a short caption.
 */
class Tile(
    private val icon: Icon,
    mainText: String,
    description: String,
    private val iconColor: Color = Color.orange,
    width: Int = 200,
) : Card(BorderLayout()) {

    private val mainLabel = JLabel(mainText).apply {
        font = FlatUIUtils.nonUIResource(UIManager.getFont("h2.font"))
        foreground = UIManager.getColor("grayForeground")
    }

    /**
     * Bottom label, displaying text in smaller font
     */
    private val descriptionLabel = JLabel(description).apply {
        font = FlatUIUtils.nonUIResource(UIManager.getFont("medium.font"))
    }

    fun setText(text: String) {
        mainLabel.text = text
    }

    init {
        preferredSize = Dimension(width, 80)
        minimumSize = Dimension(120, 80)
        border = EmptyBorder(14, 14, 14, 14)

        val badge = object : JComponent() {
            val size = 44

            init {
                preferredSize = Dimension(size, size)
                minimumSize = preferredSize
            }

            override fun paintComponent(g: Graphics) {
                val g2 = g.create() as Graphics2D
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                    val y = (height - size) / 2
                    g2.color = iconColor
                    g2.fillRoundRect(0, y, size, size, 12, 12)
                    icon.paintIcon(this, g2, (size - icon.iconWidth) / 2, y + (size - icon.iconHeight) / 2)
                } finally {
                    g2.dispose()
                }
            }
        }

        val labelPanel = JPanel().apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            isOpaque = false
            border = EmptyBorder(0, 12, 0, 0)

            add(Box.createVerticalGlue())
            add(mainLabel)
            add(descriptionLabel)
            add(Box.createVerticalGlue())
        }

        add(badge, BorderLayout.WEST)
        add(labelPanel, BorderLayout.CENTER)
    }
}
