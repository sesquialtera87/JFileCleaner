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

import com.formdev.flatlaf.extras.components.FlatTriStateCheckBox
import org.mth.cleaner.ApplicationContext.i18nString
import org.mth.cleaner.Rule
import java.awt.Component
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import javax.swing.Icon
import javax.swing.JComponent
import javax.swing.JTable
import javax.swing.SwingConstants
import javax.swing.UIManager
import javax.swing.border.EmptyBorder
import javax.swing.border.MatteBorder
import javax.swing.table.DefaultTableCellRenderer
import javax.swing.table.TableCellRenderer

/**
 * Tri-state checkbox in the header of the selection column of [model]
 */
internal class HeaderCheckBoxRenderer(private val model: RuleTableModel) : TableCellRenderer {
    private val checkBox = FlatTriStateCheckBox().apply {
        horizontalAlignment = SwingConstants.CENTER
        isOpaque = true
        background = UIManager.getColor("Card.background")
        border = MatteBorder(0, 0, 1, 0, UIManager.getColor("Card.borderColor"))
    }

    override fun getTableCellRendererComponent(
        table: JTable,
        value: Any?,
        isSelected: Boolean,
        hasFocus: Boolean,
        row: Int,
        column: Int,
    ): Component = checkBox

    fun syncWithSelection(table: JTable) {
        val selected = model.selectionCount()
        checkBox.state = when {
            selected == 0 -> FlatTriStateCheckBox.State.UNSELECTED
            selected == model.rowCount -> FlatTriStateCheckBox.State.SELECTED
            else -> FlatTriStateCheckBox.State.INDETERMINATE
        }
        table.tableHeader?.repaint()
    }
}

/**
 * The pattern of a rule, with the system icon of its file type taken from [icons] (by suffix)
 */
internal class ExtensionRenderer(private val icons: Map<String, Icon>) : DefaultTableCellRenderer() {
    override fun getTableCellRendererComponent(
        table: JTable,
        value: Any?,
        isSelected: Boolean,
        hasFocus: Boolean,
        row: Int,
        column: Int,
    ): Component {
        val rule = value as Rule
        super.getTableCellRendererComponent(table, rule.label, isSelected, false, row, column)
        border = EmptyBorder(0, 4, 0, 0)
        iconTextGap = 10
        icon = icons[rule.suffix]
        toolTipText = rule.source?.let { i18nString("rule.requiresSource").format(it) }
        font = uiFont("semibold.font")
        if (!isSelected) foreground = uiColor("grayForeground")
        return this
    }
}

/**
 * A bar showing how much of the total size of [model] belongs to a rule
 */
internal class ShareRenderer(private val model: RuleTableModel) :
    JComponent(),
    TableCellRenderer {
    private var fraction = 0.0

    init {
        border = EmptyBorder(0, 8, 0, 16)
    }

    override fun getTableCellRendererComponent(
        table: JTable,
        value: Any?,
        isSelected: Boolean,
        hasFocus: Boolean,
        row: Int,
        column: Int,
    ): Component {
        val total = model.totalSize
        fraction = if (total > 0) (value as Long).toDouble() / total else 0.0
        background = if (isSelected) table.selectionBackground else table.background
        font = uiFont("small.font")
        return this
    }

    override fun paintComponent(g: Graphics) {
        val g2 = g.create() as Graphics2D
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g2.color = background
            g2.fillRect(0, 0, width, height)

            val insets = insets
            val textWidth = 40
            val barWidth = width - insets.left - insets.right - textWidth
            val barHeight = 6
            val y = (height - barHeight) / 2

            g2.color = UIManager.getColor("Bar.trackColor")
            g2.fillRoundRect(insets.left, y, barWidth, barHeight, barHeight, barHeight)
            g2.color = UIManager.getColor("primaryColor")
            g2.fillRoundRect(insets.left, y, maxOf(barHeight, (barWidth * fraction).toInt()), barHeight, barHeight, barHeight)

            val text = if (fraction > 0 && fraction < 0.01) "<1%" else "%.0f%%".format(fraction * 100)
            g2.font = font
            g2.color = UIManager.getColor("primaryForeground")
            val fm = g2.fontMetrics
            g2.drawString(text, width - insets.right - fm.stringWidth(text), (height + fm.ascent - fm.descent) / 2)
        } finally {
            g2.dispose()
        }
    }
}
