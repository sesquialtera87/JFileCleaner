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

import org.mth.cleaner.ApplicationContext.i18nString
import org.mth.cleaner.FileEntry
import org.mth.cleaner.Rule
import org.mth.cleaner.RuleMatch
import java.nio.file.Path
import javax.swing.table.AbstractTableModel

/**
 * A row of the cleaner table: a rule with the files it matches, and whether it is selected for deletion
 */
internal class RuleRow(val rule: Rule, val files: List<FileEntry>, var selected: Boolean)

/**
 * Rows of the cleaner table, one for each rule matching at least a file.
 * The files excluded in the preview are left out of counts, sizes and deletion.
 */
internal class RuleTableModel : AbstractTableModel() {
    private val rows = mutableListOf<RuleRow>()

    private val excluded = HashSet<Path>()

    private val columns = i18nString("cleaner.columnNames").split(',').map { it.trim() }

    /** Size of the included files of all the rows */
    var totalSize = 0L
        private set

    fun row(index: Int): RuleRow = rows[index]

    fun included(row: RuleRow): List<FileEntry> = if (excluded.isEmpty()) row.files else row.files.filter { it.path !in excluded }

    fun isExcluded(path: Path) = path in excluded

    fun setExcluded(path: Path, exclude: Boolean) {
        if (exclude) excluded.add(path) else excluded.remove(path)
        totalSize = rows.sumOf { r -> included(r).sumOf { it.size } }
        // all rows: the share of each one depends on the total
        if (rows.isNotEmpty()) fireTableRowsUpdated(0, rows.size - 1)
    }

    fun selectAll(selected: Boolean) {
        rows.forEach { it.selected = selected }
        if (rows.isNotEmpty()) fireTableRowsUpdated(0, rows.size - 1)
    }

    fun setData(matches: List<RuleMatch>, preselect: Boolean) {
        rows.clear()
        excluded.clear()
        rows.addAll(matches.map { RuleRow(it.rule, it.files, preselect) })
        totalSize = rows.sumOf { r -> r.files.sumOf { it.size } }
        fireTableDataChanged()
    }

    fun totalFileCount(): Int = rows.sumOf { it.files.size }

    fun selectionCount(): Int = rows.count { it.selected }

    /** The files that a clean would remove */
    fun selectedFiles(): List<FileEntry> = rows.filter { it.selected }.flatMap { included(it) }

    override fun isCellEditable(rowIndex: Int, columnIndex: Int) = columnIndex == 0

    override fun setValueAt(value: Any?, rowIndex: Int, columnIndex: Int) {
        if (columnIndex == 0 && value is Boolean) {
            rows[rowIndex].selected = value
            fireTableCellUpdated(rowIndex, columnIndex)
        }
    }

    override fun getRowCount(): Int = rows.size

    override fun getColumnName(column: Int): String = columns[column].uppercase()

    override fun getColumnCount(): Int = 5

    override fun getColumnClass(columnIndex: Int): Class<*> = when (columnIndex) {
        0 -> java.lang.Boolean::class.java
        1 -> Rule::class.java
        2 -> java.lang.Integer::class.java
        else -> java.lang.Long::class.java
    }

    override fun getValueAt(rowIndex: Int, columnIndex: Int): Any = when (columnIndex) {
        0 -> rows[rowIndex].selected
        1 -> rows[rowIndex].rule
        2 -> included(rows[rowIndex]).size
        else -> included(rows[rowIndex]).sumOf { it.size } // the size, and its share of the total
    }
}

/**
 * The files of one rule of [rules]; unchecking a file excludes it from the deletion
 */
internal class PreviewTableModel(private val rules: RuleTableModel) : AbstractTableModel() {
    /** Folder the file paths are shown relative to */
    var root: Path? = null

    private var files: List<FileEntry> = emptyList()

    private val columns = i18nString("preview.columnNames").split(',').map { it.trim() }

    fun show(row: RuleRow?) {
        files = row?.files ?: emptyList()
        fireTableDataChanged()
    }

    fun path(rowIndex: Int): Path = files[rowIndex].path

    override fun getRowCount() = files.size

    override fun getColumnCount() = 3

    override fun getColumnName(column: Int): String = columns[column].uppercase()

    override fun getColumnClass(columnIndex: Int): Class<*> = when (columnIndex) {
        0 -> java.lang.Boolean::class.java
        1 -> String::class.java
        else -> java.lang.Long::class.java
    }

    override fun isCellEditable(rowIndex: Int, columnIndex: Int) = columnIndex == 0

    override fun setValueAt(value: Any?, rowIndex: Int, columnIndex: Int) {
        if (columnIndex == 0 && value is Boolean) {
            rules.setExcluded(files[rowIndex].path, !value)
            fireTableRowsUpdated(rowIndex, rowIndex)
        }
    }

    override fun getValueAt(rowIndex: Int, columnIndex: Int): Any = when (columnIndex) {
        0 -> !rules.isExcluded(files[rowIndex].path)
        1 -> root?.relativize(files[rowIndex].path)?.toString() ?: files[rowIndex].path.toString()
        else -> files[rowIndex].size
    }
}
