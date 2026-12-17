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
import com.formdev.flatlaf.FlatLaf
import com.formdev.flatlaf.FlatLightLaf
import com.formdev.flatlaf.extras.components.FlatTextField
import com.formdev.flatlaf.extras.components.FlatTriStateCheckBox
import com.formdev.flatlaf.ui.FlatUIUtils
import com.formdev.flatlaf.util.FontUtils
import net.miginfocom.swing.MigLayout
import org.mth.cleaner.ApplicationContext
import org.mth.cleaner.ApplicationContext.addToChronology
import org.mth.cleaner.ApplicationContext.i18nString
import org.mth.cleaner.FileEntry
import org.mth.cleaner.Profile
import org.mth.cleaner.ProfileStore
import org.mth.cleaner.Rule
import org.mth.cleaner.RuleMatch
import org.mth.cleaner.ThemeChoice
import org.mth.cleaner.Themes
import org.mth.cleaner.scanFolder
import org.mth.cleaner.ui.FlatLightUI.Companion.installFont
import org.mth.getFormattedSize
import org.mth.swing.ToggleButton
import org.mth.swing.ToggleListener
import org.tinylog.Logger
import java.awt.BorderLayout
import java.awt.CardLayout
import java.awt.Color
import java.awt.Component
import java.awt.Desktop
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.GraphicsEnvironment
import java.awt.RenderingHints
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.io.File
import java.io.IOException
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.util.Properties
import java.util.function.Consumer
import javax.swing.BorderFactory
import javax.swing.BoxLayout
import javax.swing.ButtonGroup
import javax.swing.DefaultComboBoxModel
import javax.swing.DefaultListCellRenderer
import javax.swing.Icon
import javax.swing.JButton
import javax.swing.JComboBox
import javax.swing.JComponent
import javax.swing.JFileChooser
import javax.swing.JFrame
import javax.swing.JLabel
import javax.swing.JList
import javax.swing.JOptionPane
import javax.swing.JPanel
import javax.swing.JProgressBar
import javax.swing.JScrollPane
import javax.swing.JTable
import javax.swing.JToggleButton
import javax.swing.ListSelectionModel
import javax.swing.SwingConstants
import javax.swing.SwingUtilities
import javax.swing.SwingWorker
import javax.swing.UIManager
import javax.swing.border.EmptyBorder
import javax.swing.border.MatteBorder
import javax.swing.filechooser.FileSystemView
import javax.swing.table.AbstractTableModel
import javax.swing.table.DefaultTableCellRenderer
import javax.swing.table.TableCellRenderer
import javax.swing.table.TableRowSorter
import kotlin.io.path.absolutePathString
import kotlin.io.path.extension

@Suppress("JavaIoSerializableObjectMustHaveReadResolve")
class FlatLightUI : JFrame() {

    private class RuleRow(val rule: Rule, val files: List<FileEntry>, var selected: Boolean)

    /**
     * Rows of the main table, one for each rule matching at least a file.
     * The files excluded in the preview are left out of counts, sizes and deletion.
     */
    private class RuleTableModel : AbstractTableModel() {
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
     * The files of the rule selected in the main table; unchecking a file excludes it from the deletion
     */
    private inner class PreviewTableModel : AbstractTableModel() {
        var root: Path? = null

        private var files: List<FileEntry> = emptyList()

        private val columns = i18nString("preview.columnNames").split(',').map { it.trim() }

        fun show(row: RuleRow?) {
            files = row?.files ?: emptyList()
            fireTableDataChanged()
        }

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
                ruleModel.setExcluded(files[rowIndex].path, !value)
                fireTableRowsUpdated(rowIndex, rowIndex)
            }
        }

        fun path(rowIndex: Int): Path = files[rowIndex].path

        override fun getValueAt(rowIndex: Int, columnIndex: Int): Any = when (columnIndex) {
            0 -> !ruleModel.isExcluded(files[rowIndex].path)
            1 -> root?.let { files[rowIndex].path.let(it::relativize).toString() } ?: files[rowIndex].path.toString()
            else -> files[rowIndex].size
        }
    }

    /**
     * Tri-state checkbox in the header of the selection column
     */
    private inner class HeaderCheckBoxRenderer : TableCellRenderer {
        val checkBox = FlatTriStateCheckBox().apply {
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
            val selected = ruleModel.selectionCount()
            checkBox.state = when {
                selected == 0 -> FlatTriStateCheckBox.State.UNSELECTED
                selected == ruleModel.rowCount -> FlatTriStateCheckBox.State.SELECTED
                else -> FlatTriStateCheckBox.State.INDETERMINATE
            }
            table.tableHeader?.repaint()
        }
    }

    /**
     * Extension name, with the system icon of its file type
     */
    private inner class ExtensionRenderer : DefaultTableCellRenderer() {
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
            icon = iconCache[rule.suffix]
            toolTipText = rule.source?.let { i18nString("rule.requiresSource").format(it) }
            font = uiFont("semibold.font")
            if (!isSelected) foreground = uiColor("grayForeground")
            return this
        }
    }

    /**
     * A bar showing how much of the total size belongs to the extension
     */
    private inner class ShareRenderer :
        JComponent(),
        TableCellRenderer {
        private var fraction = 0.0
        private var selected = false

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
            val total = ruleModel.totalSize
            fraction = if (total > 0) (value as Long).toDouble() / total else 0.0
            selected = isSelected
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

    /**
     * Scans a folder in background with the selected profile
     */
    private inner class ScanWorker(
        private val directory: File,
        private val recursive: Boolean,
        private val profile: Profile,
        private val generation: Int,
    ) : SwingWorker<List<RuleMatch>, Unit>() {

        override fun doInBackground(): List<RuleMatch> = scanFolder(directory.toPath(), recursive, profile) { isCancelled }

        override fun done() {
            if (generation != scanGeneration || isCancelled) return

            val result = try {
                get()
            } catch (e: Exception) {
                Logger.error(e)
                emptyList()
            }

            result.forEach { match ->
                if (match.rule.suffix !in iconCache) {
                    match.files.firstOrNull()?.let { entry ->
                        FileSystemView.getFileSystemView().getSystemIcon(entry.path.toFile(), 18, 18)?.let {
                            iconCache[match.rule.suffix] =
                                it
                        }
                    }
                }
            }

            previewModel.root = directory.toPath()
            ruleModel.setData(result, profile.preselect)
            showTableOrMessage(if (result.isEmpty()) i18nString("scan.empty") else null)

            if (table.rowCount > 0) table.setRowSelectionInterval(0, 0) else updatePreview()
        }
    }

    private val ruleModel = RuleTableModel()

    private val previewModel = PreviewTableModel()

    private val headerCheckBox = HeaderCheckBoxRenderer()

    private val iconCache = mutableMapOf<String, Icon>()

    private var currentDirectory = File(System.getProperty("user.home"))

    private var scanGeneration = 0

    private var currentScan: ScanWorker? = null

    private val fileChooser = JFileChooser().apply {
        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        isMultiSelectionEnabled = false
    }

    private val trashSupported = Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.MOVE_TO_TRASH)

    private val trashToggleButton = ToggleButton().apply {
        foreground = UIManager.getColor("primaryColor")
        preferredSize = Dimension(46, 26)
        minimumSize = preferredSize
        isEnabled = trashSupported
        addEventToggleSelected(object : ToggleListener {
            override fun onSelected(selected: Boolean) = refreshSummary()
            override fun onAnimated(animated: Float) {}
        })
    }

    private val recursionToggleButton = ToggleButton().apply {
        foreground = UIManager.getColor("primaryColor")
        preferredSize = Dimension(46, 26)
        minimumSize = preferredSize
        addEventToggleSelected(object : ToggleListener {
            override fun onSelected(selected: Boolean) = scan()
            override fun onAnimated(animated: Float) {}
        })
    }

    private val cleanButton = JButton().apply {
        font = uiFont("h4.font")
        setMnemonic('C')
        iconTextGap = 10
        putClientProperty("JComponent.roundRect", true)
        addActionListener { clean() }
    }

    private val trashHintLabel = JLabel().apply {
        font = uiFont("small.font")
    }

    private val browseButton = JButton(i18nString("browseButton.text")).apply {
        font = uiFont("h4.font")
        icon = Icons.get("folder-open-filled", 16, Color.WHITE)
        iconTextGap = 8
        setMnemonic('F')
        addActionListener { browseDirectory() }
        putClientProperty("JComponent.roundRect", true)
    }

    private val directoryField = FlatTextField().apply {
        leadingIcon = Icons.get("folder", 18, "primaryColor")
        putClientProperty(FlatClientProperties.STYLE, "arc: 999; margin: 6,10,6,10; borderColor: \$Card.borderColor")
        addActionListener {
            chronologyPopup.dispose()

            val path = File(text)
            if (path.isDirectory && path != currentDirectory) {
                updateDirectory(path)
            } else {
                UIManager.getLookAndFeel().provideErrorFeedback(this)
            }
        }
        transferHandler = FieldTransferHandler { path ->
            if (path.isDirectory && path != currentDirectory) {
                updateDirectory(path)
            } else {
                UIManager.getLookAndFeel().provideErrorFeedback(this)
            }
        }
    }

    private val filesTile = Tile(Icons.get("files", 26, Color.WHITE), "0", i18nString("tile.files"), UIManager.getColor("tile.purple"))
    private val extensionsTile =
        Tile(Icons.get("category", 26, Color.WHITE), "0", i18nString("tile.extensions"), UIManager.getColor("tile.green"))
    private val selectedTile =
        Tile(Icons.get("list-check", 26, Color.WHITE), "0", i18nString("tile.selected"), UIManager.getColor("primaryColor"))
    private val sizeTile =
        Tile(Icons.get("database", 26, Color.WHITE), "0 bytes", i18nString("tile.toFree"), UIManager.getColor("tile.orange"))

    private val profileBox = JComboBox(ProfileStore.profiles.toTypedArray()).apply {
        renderer = object : DefaultListCellRenderer() {
            override fun getListCellRendererComponent(
                list: JList<*>?,
                value: Any?,
                index: Int,
                isSelected: Boolean,
                cellHasFocus: Boolean,
            ): Component = super.getListCellRendererComponent(
                list,
                (value as? Profile)?.name,
                index,
                isSelected,
                cellHasFocus,
            )
        }
        font = uiFont("semibold.font")
        putClientProperty("JComponent.roundRect", true)
        addActionListener { if (!reloadingProfiles) scan() }
    }

    /** True while the profile list is being replaced, to avoid a scan for each change of the combo */
    private var reloadingProfiles = false

    private val profileWarning = JLabel(Icons.get("alert-triangle", 17, "tile.orange"))

    private val openProfilesButton = iconButton("folder-open", i18nString("profiles.open")) {
        try {
            Desktop.getDesktop().open(ProfileStore.folder.toFile())
        } catch (e: Exception) {
            Logger.error(e, "Cannot open ${ProfileStore.folder}") // NON-NLS
            UIManager.getLookAndFeel().provideErrorFeedback(this)
        }
    }.apply {
        isEnabled = Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)
    }

    private val reloadProfilesButton = iconButton("refresh", i18nString("profiles.reload")) { reloadProfiles() }

    private val previewTitle = JLabel().apply {
        font = uiFont("h4.font")
        foreground = uiColor("grayForeground")
    }

    private val previewSubtitle = JLabel().apply {
        font = uiFont("small.font")
    }

    private val previewTable: JTable = JTable(previewModel).apply {
        fillsViewportHeight = true
        showVerticalLines = false
        intercellSpacing = Dimension(0, 1)
        rowHeight = 28
        styleHeader(this, setOf(2))
        columnModel.getColumn(0).apply {
            maxWidth = 36
            minWidth = 36
        }
        columnModel.getColumn(1).cellRenderer = object : DefaultTableCellRenderer() {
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
                toolTipText = previewModel.path(modelRow).toString()
                if (!isSelected) {
                    foreground =
                        if (previewModel.getValueAt(
                                modelRow,
                                0,
                            ) as Boolean
                        ) {
                            uiColor("grayForeground")
                        } else {
                            uiColor("Label.disabledForeground")
                        }
                }
                return this
            }
        }
        columnModel.getColumn(2).apply {
            cellRenderer = NumberRenderer(true)
            preferredWidth = 100
            maxWidth = 110
        }
    }

    private val previewPanel = JPanel(MigLayout("insets 0 14 0 4, fill", "[grow, fill]", "[][]6[grow, fill]")).apply {
        // NON-NLS
        isOpaque = false
        border = MatteBorder(0, 1, 0, 0, UIManager.getColor("Card.borderColor"))
        add(previewTitle, "wrap") // NON-NLS
        add(previewSubtitle, "wrap") // NON-NLS
        add(
            JScrollPane(previewTable).apply {
                border = BorderFactory.createEmptyBorder()
                viewport.background = UIManager.getColor("Card.background")
            },
        )
    }

    private val table: JTable = JTable(ruleModel).apply {
        rowSorter = TableRowSorter(ruleModel).apply {
            setSortable(0, false)
            setSortable(4, false)
            setComparator(1, compareBy<Rule> { it.label.lowercase() })
        }
        selectionModel.selectionMode = ListSelectionModel.SINGLE_SELECTION
        selectionModel.addListSelectionListener { if (!it.valueIsAdjusting) updatePreview() }
        fillsViewportHeight = true
        showVerticalLines = false
        intercellSpacing = Dimension(0, 1)
        putClientProperty(FlatClientProperties.STYLE, "selectionBackground: \$Table.selectionBackground")

        columnModel.getColumn(0).apply {
            maxWidth = 44
            minWidth = 44
            headerRenderer = headerCheckBox
        }
        columnModel.getColumn(1).cellRenderer = ExtensionRenderer()
        columnModel.getColumn(2).apply {
            cellRenderer = NumberRenderer(false)
            preferredWidth = 70
        }
        columnModel.getColumn(3).apply {
            cellRenderer = NumberRenderer(true)
            preferredWidth = 90
        }
        columnModel.getColumn(4).apply {
            cellRenderer = ShareRenderer()
            preferredWidth = 140
        }

        styleHeader(this, setOf(2, 3))
        tableHeader.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (SwingUtilities.isLeftMouseButton(e) && table.convertColumnIndexToModel(tableHeader.columnAtPoint(e.point)) == 0) {
                    ruleModel.selectAll(ruleModel.selectionCount() < ruleModel.rowCount)
                }
            }
        })
    }

    private val chronologyPopup: ChronologyPopup = ChronologyPopup(this, directoryField).apply {
        onItemClick = Consumer {
            updateDirectory(it.toFile())
            chronologyPopup.dispose()
        }
    }

    /**
     * Shown in place of the table while scanning or when there is nothing to show
     */
    private val messageLabel = JLabel().apply {
        horizontalAlignment = SwingConstants.CENTER
        horizontalTextPosition = SwingConstants.CENTER
        verticalTextPosition = SwingConstants.BOTTOM
        iconTextGap = 12
        font = uiFont("large.font")
        icon = Icons.get("sparkles", 44, "Bar.trackColor")
    }

    private val tableBody = JPanel(CardLayout()).apply {
        isOpaque = false
        JPanel(MigLayout("insets 0, fill", "[grow, fill]10[320!, fill]", "[grow, fill]")).apply {
            // NON-NLS
            isOpaque = false
            add(
                JScrollPane(table).apply {
                    border = BorderFactory.createEmptyBorder()
                    viewport.background = UIManager.getColor("Card.background")
                },
            )
            add(previewPanel)
        }.let { add(it, "table") } // NON-NLS
        add(messageLabel, "message") // NON-NLS
    }

    private val tableCard = Card(MigLayout("insets 12 4 4 4, fill", "[grow, fill]", "[][grow, fill]")).apply {
        // NON-NLS
        JPanel(MigLayout("insets 0 12 0 12, fill", "[]10[]4[]0[]4[][grow][]6[]", "[center]")).apply {
            // NON-NLS
            isOpaque = false
            add(
                JLabel(i18nString("cleaner.profileLabel")).apply {
                    font = uiFont("h3.font")
                    foreground = uiColor("grayForeground")
                },
            )
            add(profileBox)
            add(openProfilesButton)
            add(reloadProfilesButton)
            add(profileWarning, "hidemode 2") // NON-NLS
            add(JLabel(), "growx") // NON-NLS
            add(JLabel(i18nString("recursionOption.text")))
            add(recursionToggleButton)
        }.let { add(it, "growx, wrap") } // NON-NLS
        add(tableBody, "grow, gapy 8") // NON-NLS
    }

    private val resultLabel = JLabel().apply {
        iconTextGap = 8
    }

    /** Hides the result of the last clean after a few seconds */
    private val resultTimer = javax.swing.Timer(8000) {
        resultLabel.text = null
        resultLabel.icon = null
    }.apply { isRepeats = false }

    private val idlePanel = JPanel(MigLayout("insets 10 16 10 10, fill", "[][][grow, right][]", "[center]")).apply {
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
            currentJob?.stop()
            isEnabled = false
        }
    }

    private var currentJob: DeletionJob? = null

    private val runningPanel = JPanel(MigLayout("insets 10 20 10 10, fill", "[grow, fill]24[]", "[]6[]4[]")).apply {
        // NON-NLS
        isOpaque = false
        add(progressLabel)
        add(stopButton, "span 1 3, h 40!, wrap") // NON-NLS
        add(progressBar, "h 8!, wrap") // NON-NLS
        add(progressFileLabel)
    }

    private val actionCard = Card(CardLayout()).apply {
        border = EmptyBorder(0, 0, 0, 0)
        add(idlePanel, "idle") // NON-NLS
        add(runningPanel, "running") // NON-NLS
    }

    private val mainScene = object : Drawer.Scene() {
        init {
            layout =
                MigLayout(
                    "insets 18 20 18 20, fill",
                    "[grow, sg tile][grow, sg tile][grow, sg tile][grow, sg tile][]",
                    "[]14[]14[grow, fill]14[]",
                ) // NON-NLS

            add(directoryField, "span 4, growx, h 36!") // NON-NLS
            add(browseButton, "h 36!, wrap") // NON-NLS

            add(filesTile, "growx") // NON-NLS
            add(extensionsTile, "growx") // NON-NLS
            add(selectedTile, "growx") // NON-NLS
            add(sizeTile, "growx, span 2, wrap") // NON-NLS

            add(tableCard, "span, grow, wrap") // NON-NLS
            add(actionCard, "span, growx") // NON-NLS
        }

        @Suppress("HardCodedStringLiteral")
        override fun getPreferences(): Properties = Properties().apply {
            setProperty("last-folder", currentDirectory.toPath().normalize().absolutePathString())
            setProperty("use-trash", trashToggleButton.isSelected.toString())
            setProperty("recursive", recursionToggleButton.isSelected.toString())
            setProperty("profile", (profileBox.selectedItem as Profile).id)
        }

        @Suppress("HardCodedStringLiteral")
        override fun injectPreferences(properties: Properties) {
            org.mth.execute {
                trashToggleButton.isSelected = trashSupported && properties.getProperty("use-trash", "true").toBoolean()
                recursionToggleButton.isSelected = properties.getProperty("recursive", "false").toBoolean()
                profileBox.selectedItem = ProfileStore.byId(properties.getProperty("profile"))
                val lastFolder = File(properties.getProperty("last-folder", System.getProperty("user.home")))
                updateDirectory(if (lastFolder.isDirectory) lastFolder else File(System.getProperty("user.home")))
            }
        }

        override fun onShow() {
            updateDirectory(currentDirectory)
        }
    }

    private val scenePanel = JPanel(BorderLayout()).apply {
        isOpaque = true
        background = UIManager.getColor("sceneBackground")
    }

    /**
     * Follow the system, light, dark: a change rebuilds the window
     */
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

    private val drawer = Drawer(scenePanel).apply {
        setFooter(
            JPanel(FlowLayout(FlowLayout.CENTER, 2, 0)).apply {
                isOpaque = false
                border = EmptyBorder(0, 0, 14, 0)
                themeButtons.forEach { add(it) }
            },
        )
        addScene(i18nString("scene.clean.title"), Icons.get("trash", 22, "primaryForeground"), mainScene)
        addScene(i18nString("scene.history.title"), Icons.get("history", 22, "primaryForeground"), HistoryPanel())
    }

    init {
        ruleModel.addTableModelListener { refreshSummary() }

        add(scenePanel, BorderLayout.CENTER)
        add(drawer, BorderLayout.WEST)

        title = i18nString("app.name")
        defaultCloseOperation = EXIT_ON_CLOSE
        preferredSize = Dimension(1140, 700)
        minimumSize = Dimension(1020, 600)

        refreshSummary()
        updateProfileWarning()
    }

    fun injectPreferences(properties: Properties) {
        drawer.getScenes().forEach { it.injectPreferences(properties) }
    }

    fun getPreferences() = Properties().apply {
        drawer.getScenes().forEach { putAll(it.getPreferences()) }

        setProperty("frame.width", this@FlatLightUI.width.toString())
        setProperty("frame.height", this@FlatLightUI.height.toString())
    }

    /**
     * Updates tiles, header checkbox and the clean button after any change of data or selection
     */
    private fun refreshSummary() {
        val selected = ruleModel.selectedFiles()
        val selectedFiles = selected.size
        val selectedSize = selected.sumOf { it.size }.getFormattedSize()
        val toTrash = trashToggleButton.isSelected

        filesTile.setText("%,d".format(ruleModel.totalFileCount()))
        extensionsTile.setText(ruleModel.rowCount.toString())
        selectedTile.setText("%,d".format(selectedFiles))
        sizeTile.setText(selectedSize)
        headerCheckBox.syncWithSelection(table)
        updatePreviewHeader()

        trashHintLabel.text = i18nString(
            when {
                !trashSupported -> "trashOption.hint.unsupported"
                toTrash -> "trashOption.hint.on"
                else -> "trashOption.hint.off"
            },
        )

        cleanButton.isEnabled = selectedFiles > 0
        cleanButton.text = when {
            selectedFiles == 0 -> i18nString("clean.none")
            toTrash -> i18nCount("clean.trash", selectedFiles).format("%,d".format(selectedFiles), selectedSize)
            else -> i18nCount("clean.delete", selectedFiles).format("%,d".format(selectedFiles), selectedSize)
        }
        cleanButton.icon = Icons.get(if (toTrash) "trash-filled" else "circle-x-filled", 17, Color.WHITE)
        cleanButton.putClientProperty(
            FlatClientProperties.STYLE,
            if (toTrash) {
                null
            } else {
                "background: \$dangerColor; focusedBackground: \$dangerColor; " +
                    "hoverBackground: darken(\$dangerColor, 6%); pressedBackground: darken(\$dangerColor, 12%)"
            },
        )
    }

    /**
     * Reads the profile files again, keeping the selected profile when it still exists
     */
    private fun reloadProfiles() {
        val selectedId = (profileBox.selectedItem as Profile).id
        ProfileStore.reload()

        reloadingProfiles = true
        try {
            profileBox.model = DefaultComboBoxModel(ProfileStore.profiles.toTypedArray())
            profileBox.selectedItem = ProfileStore.byId(selectedId)
        } finally {
            reloadingProfiles = false
        }

        updateProfileWarning()
        scan()
    }

    private fun updateProfileWarning() {
        val errors = ProfileStore.errors
        profileWarning.isVisible = errors.isNotEmpty()
        profileWarning.toolTipText = if (errors.isEmpty()) {
            null
        } else {
            "<html><b>${i18nString("profiles.errors")}</b><br>" + errors.joinToString("<br>") { it.escapeHtml() } + "</html>" // NON-NLS
        }
    }

    private fun String.escapeHtml() = replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;") // NON-NLS

    /**
     * Shows in the preview the files of the rule selected in the main table
     */
    private fun updatePreview() {
        previewModel.show(selectedRuleRow())
        updatePreviewHeader()
    }

    /**
     * The row selected in the main table. Model listeners may run before the table has updated its selection
     * and sorter, so an index can be out of date: in that case there is no selection yet.
     */
    private fun selectedRuleRow(): RuleRow? {
        val view = table.selectedRow
        if (view < 0 || view >= table.rowCount) return null

        val model = try {
            table.convertRowIndexToModel(view)
        } catch (e: IndexOutOfBoundsException) {
            return null
        }
        return if (model in 0 until ruleModel.rowCount) ruleModel.row(model) else null
    }

    private fun updatePreviewHeader() {
        val row = selectedRuleRow()

        if (row == null) {
            previewTitle.text = i18nString("preview.title")
            previewSubtitle.text = i18nString("preview.empty")
        } else {
            previewTitle.text = row.rule.label
            val count = i18nCount("preview.count", ruleModel.included(row).size).format(ruleModel.included(row).size, row.files.size)
            val condition = row.rule.source?.let { i18nString("rule.requiresSource").format(it) }
            previewSubtitle.text = if (condition == null) count else "<html>$count<br>$condition</html>" // NON-NLS
        }
    }

    private fun showTableOrMessage(message: String?) {
        if (message != null) messageLabel.text = message
        (tableBody.layout as CardLayout).show(tableBody, if (message == null) "table" else "message") // NON-NLS
    }

    private fun clean() {
        val files = ruleModel.selectedFiles()
        val count = files.size
        if (count == 0) return

        val toTrash = trashToggleButton.isSelected
        val size = files.sumOf { it.size }.getFormattedSize()

        val choice = JOptionPane.showConfirmDialog(
            this,
            i18nCount(if (toTrash) "confirm.trash" else "confirm.delete", count).format("%,d".format(count), size),
            i18nString("app.name"),
            JOptionPane.YES_NO_OPTION,
            if (toTrash) JOptionPane.QUESTION_MESSAGE else JOptionPane.WARNING_MESSAGE,
        )

        if (choice != JOptionPane.YES_OPTION) {
            return
        }

        val root = currentDirectory.toPath()

        resultTimer.stop()
        resultLabel.text = null
        resultLabel.icon = null
        progressBar.maximum = count
        progressBar.value = 0
        progressLabel.text = i18nString("progress.title").format(0, count)
        progressFileLabel.text = " "
        stopButton.isEnabled = true
        setBusy(true)

        currentJob = DeletionJob(
            files.map { it.path.toFile() },
            toTrash,
            onProgress = { done, total, current ->
                progressBar.value = done
                progressLabel.text = i18nString("progress.title").format(done, total)
                progressFileLabel.text = runCatching { root.relativize(current.toPath()).toString() }.getOrDefault(current.name)
            },
            onFinished = { result ->
                currentJob = null
                setBusy(false)
                showResult(result)
                scan()
            },
        ).also { it.execute() }
    }

    /**
     * While a clean runs, the controls that would change what is being removed are disabled
     */
    private fun setBusy(busy: Boolean) {
        (actionCard.layout as CardLayout).show(actionCard, if (busy) "running" else "idle") // NON-NLS
        listOf<JComponent>(
            directoryField,
            browseButton,
            profileBox,
            openProfilesButton,
            reloadProfilesButton,
            recursionToggleButton,
            table,
            previewTable,
        ).plus(themeButtons).forEach { it.isEnabled = !busy }
    }

    private fun showResult(result: DeletionJob.Result) {
        val parts =
            mutableListOf(i18nCount(if (result.toTrash) "result.trash" else "result.deleted", result.removed).format(result.removed))
        if (result.failed > 0) parts += i18nCount("result.failed", result.failed).format(result.failed)
        if (result.stopped) parts += i18nString("result.stopped")

        val ok = result.failed == 0 && !result.stopped
        resultLabel.text = parts.joinToString(" \u00b7 ")
        resultLabel.foreground = uiColor(if (ok) "tile.green" else "tile.orange")
        resultLabel.icon = Icons.get(if (ok) "circle-check" else "alert-triangle", 17, if (ok) "tile.green" else "tile.orange")
        resultTimer.restart()
    }

    private fun browseDirectory() {
        fileChooser.currentDirectory = currentDirectory
        val result = fileChooser.showOpenDialog(this)

        if (result == JFileChooser.APPROVE_OPTION) {
            if (fileChooser.selectedFile != currentDirectory) {
                if (!(fileChooser.selectedFile.isDirectory)) {
                    UIManager.getLookAndFeel().provideErrorFeedback(directoryField)
                } else {
                    updateDirectory(fileChooser.selectedFile)
                }
            }
        }
    }

    private fun updateDirectory(directory: File) {
        addToChronology(directory.toPath())

        currentDirectory = directory
        directoryField.text = currentDirectory.toPath().normalize().absolutePathString()

        scan()
    }

    /**
     * Scans [currentDirectory] in background; a newer scan discards the results of the older ones
     */
    private fun scan() {
        currentScan?.cancel(true)
        ruleModel.setData(emptyList(), false)
        showTableOrMessage(i18nString("scan.running"))

        ScanWorker(currentDirectory, recursionToggleButton.isSelected, profileBox.selectedItem as Profile, ++scanGeneration).also {
            currentScan = it
            it.execute()
        }
    }

    companion object {

        @Suppress("HardCodedStringLiteral")
        @JvmStatic
        fun installFont() {
            GraphicsEnvironment.getLocalGraphicsEnvironment().run {
                arrayOf(
                    "Outfit-Regular",
                    "Outfit-Bold",
                    "Outfit-SemiBold",
                    "Outfit-Light",
                    "Outfit-Medium",
                ).forEach {
                    val url = ApplicationContext::class.java.classLoader.getResource("org/mth/font/$it.ttf")
                    FontUtils.installFont(url)
                }
            }
        }
    }
}

fun main() {
    installFont()

    FlatLaf.registerCustomDefaultsSource("org.mth.cleaner")
    FlatLightLaf.setup()

    FlatLightUI().run {
        pack()
        isVisible = true
        setLocationRelativeTo(null)
    }
}
