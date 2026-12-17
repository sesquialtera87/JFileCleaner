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

import com.formdev.flatlaf.FlatClientProperties
import net.miginfocom.swing.MigLayout
import org.mth.cleaner.ApplicationContext.frame
import org.mth.cleaner.ApplicationContext.i18nString
import org.mth.getFormattedSize
import org.mth.history.DeletionRecord
import org.mth.history.HistoryStore
import org.tinylog.Logger
import java.awt.CardLayout
import java.awt.Color
import java.awt.Component
import java.awt.GridLayout
import java.io.IOException
import java.nio.file.Path
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.swing.DefaultComboBoxModel
import javax.swing.DefaultListCellRenderer
import javax.swing.JButton
import javax.swing.JComboBox
import javax.swing.JLabel
import javax.swing.JList
import javax.swing.JOptionPane
import javax.swing.JPanel
import javax.swing.JTable
import javax.swing.ListSelectionModel
import javax.swing.RowSorter
import javax.swing.SortOrder
import javax.swing.SwingConstants
import javax.swing.UIManager
import javax.swing.border.EmptyBorder
import javax.swing.border.MatteBorder
import javax.swing.table.AbstractTableModel
import javax.swing.table.DefaultTableCellRenderer
import javax.swing.table.TableRowSorter
import kotlin.io.path.Path
import kotlin.io.path.name

/**
 * The history of the cleanings: one row for each cleaning, its files in the panel on the right.
 */
class HistoryPanel : Drawer.Scene() {

    /**
     * The files removed by one cleaning: all the records of a job share the same timestamp
     */
    private class Session(val timestamp: Long, val records: List<DeletionRecord>) {
        val paths: List<Path> = records.map { Path(it.path) }
        val folder: Path? = commonFolder(paths)
        val size = records.sumOf { it.size }
        val trashed = records.all { it.trashed }
        val month: YearMonth = YearMonth.from(Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()))

        /** Extensions, the most frequent first */
        val types: List<String> = records.groupingBy { it.extension.lowercase() }.eachCount()
            .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key }

        fun relative(path: Path): String = folder?.let { runCatching { it.relativize(path).toString() }.getOrNull() } ?: path.toString()

        companion object {
            fun commonFolder(paths: List<Path>): Path? = paths.mapNotNull { it.parent }.reduceOrNull { a, b ->
                var common: Path? = a
                while (common != null && !b.startsWith(common)) common = common.parent
                common ?: return null
            }
        }
    }

    private var sessions: List<Session> = emptyList()

    private inner class SessionTableModel : AbstractTableModel() {
        var data: List<Session> = emptyList()
            set(value) {
                field = value
                fireTableDataChanged()
            }

        private val columns = i18nString("history.columnNames").split(',').map { it.trim() }

        private val dateFormat = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)

        override fun getRowCount() = data.size

        override fun getColumnCount() = 6

        override fun getColumnName(column: Int): String = columns[column].uppercase()

        override fun getColumnClass(columnIndex: Int): Class<*> = when (columnIndex) {
            0 -> java.lang.Long::class.java
            3 -> java.lang.Integer::class.java
            4 -> java.lang.Long::class.java
            5 -> java.lang.Boolean::class.java
            else -> String::class.java
        }

        override fun getValueAt(rowIndex: Int, columnIndex: Int): Any {
            val s = data[rowIndex]
            return when (columnIndex) {
                0 -> s.timestamp
                1 -> s.folder?.name ?: s.folder?.toString() ?: ""
                2 -> s.types.take(3).joinToString("  ") { ".$it" } + if (s.types.size > 3) "  +${s.types.size - 3}" else ""
                3 -> s.records.size
                4 -> s.size
                else -> s.trashed
            }
        }

        fun formatDate(timestamp: Long): String = dateFormat.format(Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()))
    }

    private inner class FileTableModel : AbstractTableModel() {
        var session: Session? = null
            set(value) {
                field = value
                fireTableDataChanged()
            }

        private val columns = i18nString("preview.columnNames").split(',').map { it.trim() }.drop(1)

        override fun getRowCount() = session?.records?.size ?: 0

        override fun getColumnCount() = 2

        override fun getColumnName(column: Int): String = columns[column].uppercase()

        override fun getColumnClass(columnIndex: Int): Class<*> = if (columnIndex == 0) String::class.java else java.lang.Long::class.java

        override fun getValueAt(rowIndex: Int, columnIndex: Int): Any {
            val s = session!!
            return if (columnIndex == 0) s.relative(s.paths[rowIndex]) else s.records[rowIndex].size
        }

        fun fullPath(rowIndex: Int): String = session?.records?.get(rowIndex)?.path ?: ""
    }

    private val sessionModel = SessionTableModel()

    private val fileModel = FileTableModel()

    private val sessionsTile =
        Tile(Icons.get("history", 26, Color.WHITE), "0", i18nString("history.tile.sessions"), UIManager.getColor("primaryColor"))
    private val filesTile =
        Tile(Icons.get("files", 26, Color.WHITE), "0", i18nString("history.tile.files"), UIManager.getColor("tile.purple"))
    private val sizeTile =
        Tile(Icons.get("database", 26, Color.WHITE), "0 bytes", i18nString("history.tile.fileSize"), UIManager.getColor("tile.orange"))

    /** null means all the history */
    private val periodBox = JComboBox<YearMonth?>().apply {
        renderer = object : DefaultListCellRenderer() {
            val format: DateTimeFormatter = DateTimeFormatter.ofPattern("LLLL yyyy") // NON-NLS

            override fun getListCellRendererComponent(
                list: JList<*>?,
                value: Any?,
                index: Int,
                isSelected: Boolean,
                cellHasFocus: Boolean,
            ): Component = super.getListCellRendererComponent(
                list,
                (value as? YearMonth)?.let { format.format(it).replaceFirstChar(Char::titlecase) } ?: i18nString("history.period.all"),
                index,
                isSelected,
                cellHasFocus,
            )
        }
        font = uiFont("semibold.font")
        putClientProperty("JComponent.roundRect", true)
        addActionListener { if (!updatingPeriods) showSessions() }
    }

    private var updatingPeriods = false

    private val clearButton = JButton(i18nString("history.clearButton.text")).apply {
        font = uiFont("h4.font")
        putClientProperty("JComponent.roundRect", true)
        addActionListener { clearPeriod() }
    }

    private val sessionTable: JTable = JTable(sessionModel).apply {
        rowSorter = TableRowSorter(sessionModel).apply {
            sortKeys = listOf(RowSorter.SortKey(0, SortOrder.DESCENDING))
        }
        selectionModel.selectionMode = ListSelectionModel.SINGLE_SELECTION
        selectionModel.addListSelectionListener { if (!it.valueIsAdjusting) showDetail() }
        styleTable(this, setOf(3, 4))

        columnModel.getColumn(0).apply {
            preferredWidth = 150
            cellRenderer = object : DefaultTableCellRenderer() {
                override fun setValue(value: Any?) {
                    text = (value as? Long)?.let(sessionModel::formatDate) ?: ""
                }
            }
        }
        columnModel.getColumn(1).apply {
            preferredWidth = 120
            cellRenderer = object : DefaultTableCellRenderer() {
                override fun getTableCellRendererComponent(
                    table: JTable,
                    value: Any?,
                    isSelected: Boolean,
                    hasFocus: Boolean,
                    row: Int,
                    column: Int,
                ): Component {
                    super.getTableCellRendererComponent(table, value, isSelected, false, row, column)
                    val session = sessionModel.data[table.convertRowIndexToModel(row)]
                    toolTipText = session.folder?.toString()
                    font = uiFont("semibold.font")
                    if (!isSelected) foreground = uiColor("grayForeground")
                    return this
                }
            }
        }
        columnModel.getColumn(2).preferredWidth = 130
        columnModel.getColumn(3).apply {
            cellRenderer = NumberRenderer(false)
            preferredWidth = 60
        }
        columnModel.getColumn(4).apply {
            cellRenderer = NumberRenderer(true)
            preferredWidth = 110
        }
        columnModel.getColumn(5).apply {
            cellRenderer = ModeRenderer()
            maxWidth = 60
            minWidth = 60
        }
    }

    private class ModeRenderer : DefaultTableCellRenderer() {
        private val trashIcon = Icons.get("trash", 18, "tile.orange")
        private val deleteIcon = Icons.get("circle-x", 18, "dangerColor")

        init {
            horizontalAlignment = CENTER
        }

        override fun getTableCellRendererComponent(
            table: JTable,
            value: Any?,
            isSelected: Boolean,
            hasFocus: Boolean,
            row: Int,
            column: Int,
        ): Component {
            super.getTableCellRendererComponent(table, null, isSelected, false, row, column)
            val trashed = value as Boolean
            icon = if (trashed) trashIcon else deleteIcon
            toolTipText = i18nString(if (trashed) "history.mode.trash" else "history.mode.deleted")
            return this
        }
    }

    private val fileTable: JTable = JTable(fileModel).apply {
        rowHeight = 28
        styleTable(this, setOf(1))
        columnModel.getColumn(0).cellRenderer = object : DefaultTableCellRenderer() {
            override fun getTableCellRendererComponent(
                table: JTable,
                value: Any?,
                isSelected: Boolean,
                hasFocus: Boolean,
                row: Int,
                column: Int,
            ): Component {
                super.getTableCellRendererComponent(table, value, isSelected, false, row, column)
                toolTipText = fileModel.fullPath(table.convertRowIndexToModel(row))
                return this
            }
        }
        columnModel.getColumn(1).apply {
            cellRenderer = NumberRenderer(true)
            preferredWidth = 100
            maxWidth = 110
        }
    }

    private val detailTitle = JLabel().apply {
        font = uiFont("h4.font")
        foreground = uiColor("grayForeground")
    }

    private val detailSubtitle = JLabel().apply {
        font = uiFont("small.font")
    }

    private val forgetButton = iconButton("eraser", i18nString("history.forget")) { forgetSelected() }

    private val detailPanel = JPanel(MigLayout("insets 0 14 0 4, fill", "[grow, fill][]", "[][]6[grow, fill]")).apply {
        // NON-NLS
        isOpaque = false
        border = MatteBorder(0, 1, 0, 0, UIManager.getColor("Card.borderColor"))
        add(detailTitle)
        add(forgetButton, "wrap") // NON-NLS
        add(detailSubtitle, "span, wrap") // NON-NLS
        add(cardScrollPane(fileTable), "span") // NON-NLS
    }

    private val emptyLabel = JLabel(i18nString("history.empty")).apply {
        horizontalAlignment = SwingConstants.CENTER
        horizontalTextPosition = SwingConstants.CENTER
        verticalTextPosition = SwingConstants.BOTTOM
        iconTextGap = 12
        font = uiFont("large.font")
        icon = Icons.get("history", 44, "Bar.trackColor")
    }

    private val body = JPanel(CardLayout()).apply {
        isOpaque = false
        JPanel(MigLayout("insets 0, fill", "[grow, fill]10[320!, fill]", "[grow, fill]")).apply {
            // NON-NLS
            isOpaque = false
            add(cardScrollPane(sessionTable))
            add(detailPanel)
        }.let { add(it, "table") } // NON-NLS
        add(emptyLabel, "empty") // NON-NLS
    }

    init {
        layout = MigLayout("insets 18 20 18 20, fill", "[grow, fill]", "[]14[grow, fill]") // NON-NLS

        JPanel(GridLayout(1, 3, 10, 0)).apply {
            isOpaque = false
            add(sessionsTile)
            add(filesTile)
            add(sizeTile)
        }.let { add(it, "wrap") } // NON-NLS

        Card(MigLayout("insets 12 4 4 4, fill", "[grow, fill]", "[][grow, fill]")).apply {
            // NON-NLS
            JPanel(MigLayout("insets 0 12 0 12, fill", "[]10[][grow][]", "[center]")).apply {
                // NON-NLS
                isOpaque = false
                add(
                    JLabel(i18nString("history.periodLabel")).apply {
                        font = uiFont("h3.font")
                        foreground = uiColor("grayForeground")
                    },
                )
                add(periodBox)
                add(JLabel(), "growx") // NON-NLS
                add(clearButton)
            }.let { add(it, "growx, wrap") } // NON-NLS
            add(body, "grow, gapy 8") // NON-NLS
        }.let { add(it) }
    }

    override fun onShow() {
        val records = try {
            HistoryStore.readAll()
        } catch (e: IOException) {
            Logger.error(e, "Cannot read the deletion history") // NON-NLS
            emptyList()
        }

        sessions = records.groupBy { it.timestamp }.map { (ts, recs) -> Session(ts, recs) }.sortedByDescending { it.timestamp }
        updatePeriods()
        showSessions()
    }

    override fun onHide() {
        sessions = emptyList()
        sessionModel.data = emptyList()
        fileModel.session = null
    }

    /**
     * Fills the period box with "all" and the months having a cleaning, keeping the selection when possible
     */
    private fun updatePeriods() {
        val selected = periodBox.selectedItem as? YearMonth

        updatingPeriods = true
        try {
            val months = sessions.map { it.month }.distinct().sortedDescending()
            periodBox.model = DefaultComboBoxModel<YearMonth?>((listOf<YearMonth?>(null) + months).toTypedArray())
            periodBox.selectedItem = if (selected in months) selected else null
        } finally {
            updatingPeriods = false
        }
    }

    private fun shownSessions(): List<Session> {
        val period = periodBox.selectedItem as? YearMonth
        return if (period == null) sessions else sessions.filter { it.month == period }
    }

    private fun showSessions() {
        val shown = shownSessions()
        sessionModel.data = shown

        sessionsTile.setText("%,d".format(shown.size))
        filesTile.setText("%,d".format(shown.sumOf { it.records.size }))
        sizeTile.setText(shown.sumOf { it.size }.getFormattedSize())
        clearButton.isEnabled = shown.isNotEmpty()

        (body.layout as CardLayout).show(body, if (shown.isEmpty()) "empty" else "table") // NON-NLS
        if (sessionTable.rowCount > 0) sessionTable.setRowSelectionInterval(0, 0) else showDetail()
    }

    private fun selectedSession(): Session? {
        val view = sessionTable.selectedRow
        if (view < 0 || view >= sessionTable.rowCount) return null
        val model = runCatching { sessionTable.convertRowIndexToModel(view) }.getOrNull() ?: return null
        return sessionModel.data.getOrNull(model)
    }

    private fun showDetail() {
        val session = selectedSession()
        fileModel.session = session
        forgetButton.isEnabled = session != null

        if (session == null) {
            detailTitle.text = i18nString("preview.title")
            detailSubtitle.text = null
        } else {
            detailTitle.text = session.folder?.name ?: i18nString("preview.title")
            detailTitle.toolTipText = session.folder?.toString()
            detailSubtitle.text = i18nCount(if (session.trashed) "history.detail.trash" else "history.detail.deleted", session.records.size)
                .format(session.records.size, sessionModel.formatDate(session.timestamp))
        }
    }

    private fun clearPeriod() {
        val shown = shownSessions()
        if (shown.isEmpty()) return

        val period = periodBox.selectedItem as? YearMonth
        val message = if (period == null) {
            i18nString("history.confirmClear.all")
        } else {
            i18nString("history.confirmClear.period").format(
                periodBox.renderer.let {
                    (it.getListCellRendererComponent(JList(), period, -1, false, false) as JLabel).text
                },
            )
        }

        if (JOptionPane.showConfirmDialog(frame, message, i18nString("app.name"), JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) {
            return
        }

        forget(shown.map { it.timestamp }.toSet())
    }

    private fun forgetSelected() {
        selectedSession()?.let { forget(setOf(it.timestamp)) }
    }

    /**
     * Removes the given cleanings from the history file (the files themselves are not touched)
     */
    private fun forget(timestamps: Set<Long>) {
        try {
            val removed = HistoryStore.removeIf { it.timestamp in timestamps }
            Logger.debug { "Removed history records: $removed" } // NON-NLS
        } catch (e: IOException) {
            Logger.error(e, "Cannot update the deletion history") // NON-NLS
        }
        onShow()
    }
}
