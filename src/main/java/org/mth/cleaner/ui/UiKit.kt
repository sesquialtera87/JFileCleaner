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
import com.formdev.flatlaf.ui.FlatUIUtils
import com.formdev.flatlaf.util.FontUtils
import org.mth.getFormattedSize
import java.awt.Color
import java.awt.Component
import java.awt.Font
import javax.swing.BorderFactory
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JScrollPane
import javax.swing.JTable
import javax.swing.SwingConstants
import javax.swing.UIManager
import javax.swing.border.EmptyBorder
import javax.swing.border.MatteBorder
import javax.swing.table.DefaultTableCellRenderer
import javax.swing.table.TableCellRenderer

/*
 * Small building blocks shared by the scenes of the application.
 */

/**
 * Font from the look and feel, as a non-UIResource value: it survives [SwingUtilities.updateComponentTreeUI].
 */
fun uiFont(key: String): Font = FlatUIUtils.nonUIResource(UIManager.getFont(key))

/**
 * Colour from the look and feel, as a non-UIResource value: it survives [SwingUtilities.updateComponentTreeUI].
 */
fun uiColor(key: String): Color = FlatUIUtils.nonUIResource(UIManager.getColor(key))

/**
 * A text that depends on a count: the `<key>.one` variant when [count] is 1, if the bundle has it
 */
fun i18nCount(key: String, count: Int): String = org.mth.cleaner.ApplicationContext.i18nString(
    if (count == 1 &&
        org.mth.cleaner.ApplicationContext.getBundle().containsKey("$key.one")
    ) {
        "$key.one"
    } else {
        key
    },
)

/**
 * A flat toolbar button showing only an icon
 */
fun iconButton(icon: String, tooltip: String, action: () -> Unit) = JButton().apply {
    this.icon = Icons.get(icon, 16, "primaryForeground")
    toolTipText = tooltip
    putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_TOOLBAR_BUTTON)
    addActionListener { action() }
}

/**
 * Flat header: no column separators, one bottom line, numeric columns ([numeric], model indexes) aligned to the right
 */
fun styleHeader(table: JTable, numeric: Set<Int>) {
    val defaultHeaderRenderer = table.tableHeader.defaultRenderer
    table.tableHeader.defaultRenderer = TableCellRenderer { t, value, isSelected, hasFocus, row, column ->
        defaultHeaderRenderer.getTableCellRendererComponent(t, value, isSelected, hasFocus, row, column).apply {
            if (this is JLabel) {
                val isNumeric = t.convertColumnIndexToModel(column) in numeric
                horizontalAlignment = if (isNumeric) SwingConstants.RIGHT else SwingConstants.LEFT
                horizontalTextPosition = SwingConstants.LEADING
                border = BorderFactory.createCompoundBorder(
                    MatteBorder(0, 0, 1, 0, UIManager.getColor("Card.borderColor")),
                    EmptyBorder(0, if (isNumeric) 0 else 4, 0, if (isNumeric) 12 else 0),
                )
            }
        }
    }
    table.tableHeader.putClientProperty(
        FlatClientProperties.STYLE,
        "separatorColor: \$Card.background; bottomSeparatorColor: \$Card.background; background: \$Card.background",
    )
}

/**
 * The common look of the tables in the cards
 */
fun styleTable(table: JTable, numeric: Set<Int>) {
    table.fillsViewportHeight = true
    table.showVerticalLines = false
    table.intercellSpacing = java.awt.Dimension(0, 1)
    styleHeader(table, numeric)
}

/**
 * A borderless scroll pane with the background of the cards
 */
fun cardScrollPane(view: JComponent) = JScrollPane(view).apply {
    border = BorderFactory.createEmptyBorder()
    viewport.background = UIManager.getColor("Card.background")
}

/**
 * Right aligned numbers; sizes are formatted
 */
class NumberRenderer(private val isSize: Boolean) : DefaultTableCellRenderer() {
    init {
        horizontalAlignment = RIGHT
    }

    override fun getTableCellRendererComponent(
        table: JTable,
        value: Any?,
        isSelected: Boolean,
        hasFocus: Boolean,
        row: Int,
        column: Int,
    ): Component {
        super.getTableCellRendererComponent(table, value, isSelected, false, row, column)
        border = EmptyBorder(0, 0, 0, 12)
        text = if (isSize) (value as Long).getFormattedSize() else "%,d".format(value as Int)
        return this
    }
}

/** Registers the Outfit fonts bundled with the application */
fun installFonts() {
    listOf("Regular", "Bold", "SemiBold", "Light", "Medium").forEach {
        FontUtils.installFont(object {}.javaClass.classLoader.getResource("org/mth/font/Outfit-$it.ttf")) // NON-NLS
    }
}
