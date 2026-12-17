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

import net.miginfocom.swing.MigLayout
import org.mth.cleaner.ApplicationContext.i18nString
import java.awt.Component
import java.awt.Dimension
import java.nio.file.Path
import javax.swing.BorderFactory
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JScrollPane
import javax.swing.JTable
import javax.swing.UIManager
import javax.swing.border.MatteBorder
import javax.swing.table.DefaultTableCellRenderer

/**
 * The files of the rule selected in the cleaner table, each with a checkbox to exclude it from the deletion
 */
internal class PreviewPanel(private val rules: RuleTableModel) :
    JPanel(MigLayout("insets 0 14 0 4, fill", "[grow, fill]", "[][]6[grow, fill]")) { // NON-NLS

    private val model = PreviewTableModel(rules)

    private val title = JLabel().apply {
        font = uiFont("h4.font")
        foreground = uiColor("grayForeground")
    }

    private val subtitle = JLabel().apply {
        font = uiFont("small.font")
    }

    val table: JTable = JTable(model).apply {
        fillsViewportHeight = true
        showVerticalLines = false
        intercellSpacing = Dimension(0, 1)
        rowHeight = 28
        styleHeader(this, setOf(2))
        columnModel.getColumn(0).apply {
            maxWidth = 36
            minWidth = 36
        }
        columnModel.getColumn(1).cellRenderer = PathRenderer()
        columnModel.getColumn(2).apply {
            cellRenderer = NumberRenderer(true)
            preferredWidth = 100
            maxWidth = 110
        }
    }

    /** Folder the file paths are shown relative to */
    var root: Path?
        get() = model.root
        set(value) {
            model.root = value
        }

    init {
        isOpaque = false
        border = MatteBorder(0, 1, 0, 0, UIManager.getColor("Card.borderColor"))
        add(title, "wrap") // NON-NLS
        add(subtitle, "wrap") // NON-NLS
        add(
            JScrollPane(table).apply {
                border = BorderFactory.createEmptyBorder()
                viewport.background = UIManager.getColor("Card.background")
            },
        )
    }

    /** Shows the files of [row], or an empty preview when null */
    fun show(row: RuleRow?) {
        model.show(row)
        refreshHeader(row)
    }

    /** Updates title and counts of [row], which change when files are excluded */
    fun refreshHeader(row: RuleRow?) {
        if (row == null) {
            title.text = i18nString("preview.title")
            subtitle.text = i18nString("preview.empty")
        } else {
            title.text = row.rule.label
            val included = rules.included(row).size
            val count = i18nCount("preview.count", included).format(included, row.files.size)
            val condition = row.rule.source?.let { i18nString("rule.requiresSource").format(it) }
            subtitle.text = if (condition == null) count else "<html>$count<br>$condition</html>" // NON-NLS
        }
    }

    /** The relative path, with the full one as tooltip; excluded files are greyed out */
    private inner class PathRenderer : DefaultTableCellRenderer() {
        override fun getTableCellRendererComponent(
            table: JTable,
            value: Any?,
            isSelected: Boolean,
            hasFocus: Boolean,
            row: Int,
            column: Int,
        ): Component {
            super.getTableCellRendererComponent(table, value, isSelected, false, row, column)
            val modelRow = table.convertRowIndexToModel(row)
            toolTipText = model.path(modelRow).toString()
            if (!isSelected) {
                val included = model.getValueAt(modelRow, 0) as Boolean
                foreground = uiColor(if (included) "grayForeground" else "Label.disabledForeground")
            }
            return this
        }
    }
}
