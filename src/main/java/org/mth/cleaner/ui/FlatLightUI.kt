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
import org.kordamp.ikonli.fontawesome5.FontAwesomeSolid
import org.kordamp.ikonli.swing.FontIcon
import org.mth.cleaner.ApplicationContext
import org.mth.cleaner.ApplicationContext.*
import org.mth.cleaner.ui.FlatLightUI.Companion.installFont
import org.mth.getFormattedSize
import org.mth.swing.ToggleButton
import org.mth.swing.ToggleListener
import org.tinylog.Logger
import java.awt.*
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.beans.PropertyChangeEvent
import java.beans.PropertyChangeListener
import java.io.File
import java.io.IOException
import java.nio.file.*
import java.nio.file.attribute.BasicFileAttributes
import java.util.*
import java.util.function.Consumer
import javax.swing.*
import javax.swing.border.EmptyBorder
import javax.swing.border.MatteBorder
import javax.swing.filechooser.FileSystemView
import javax.swing.table.AbstractTableModel
import javax.swing.table.DefaultTableCellRenderer
import javax.swing.table.TableCellRenderer
import javax.swing.table.TableRowSorter
import kotlin.io.path.absolutePathString
import kotlin.io.path.extension

/**
 * Font and colour from the look and feel, as non-UIResource values: they survive [SwingUtilities.updateComponentTreeUI].
 */
private fun uiFont(key: String): Font = FlatUIUtils.nonUIResource(UIManager.getFont(key))

private fun uiColor(key: String): Color = FlatUIUtils.nonUIResource(UIManager.getColor(key))

@Suppress("JavaIoSerializableObjectMustHaveReadResolve")
class FlatLightUI : JFrame(), PropertyChangeListener {

    private data class ExtensionInfo(
        val extension: String,
        val fileCount: Int,
        val size: Long,
        var selected: Boolean = false,
    )

    /**
     * The result of a folder scan: the statistics per extension and one sample file per extension (for the icon).
     */
    private class ScanResult(val extensions: List<ExtensionInfo>, val samples: Map<String, File>)

    private object ExtensionModel : AbstractTableModel() {
        private val data = mutableListOf<ExtensionInfo>()

        private val columns = i18nString("cleaner.columnNames").split(',').map { it.trim() }

        var totalSize = 0L
            private set

        fun selectAll(selected: Boolean) {
            data.forEach { it.selected = selected }
            fireTableDataChanged()
        }

        fun setData(data: Collection<ExtensionInfo>) {
            this.data.clear()
            this.data.addAll(data)
            totalSize = data.sumOf { it.size }
            fireTableDataChanged()
        }

        fun totalFileCount(): Int = data.sumOf { it.fileCount }

        fun selectionCount(): Int = data.count { it.selected }

        fun selectedFileCount(): Int = data.filter { it.selected }.sumOf { it.fileCount }

        fun selectedTotalFileSize(): Long = data.filter { it.selected }.sumOf { it.size }

        fun getSelectedExtensions(): Set<String> = data.filter { it.selected }
            .map { it.extension.lowercase() }
            .toSet()

        override fun isCellEditable(rowIndex: Int, columnIndex: Int) = columnIndex == 0

        override fun setValueAt(value: Any?, rowIndex: Int, columnIndex: Int) {
            if (columnIndex == 0 && value is Boolean) {
                data[rowIndex].selected = value
                fireTableCellUpdated(rowIndex, columnIndex)
            }
        }

        override fun getRowCount(): Int = data.size

        override fun getColumnName(column: Int): String = columns[column].uppercase()

        override fun getColumnCount(): Int = 5

        override fun getColumnClass(columnIndex: Int): Class<*> = when (columnIndex) {
            0 -> java.lang.Boolean::class.java
            1 -> String::class.java
            2 -> java.lang.Integer::class.java
            else -> java.lang.Long::class.java
        }

        override fun getValueAt(rowIndex: Int, columnIndex: Int): Any = when (columnIndex) {
            0 -> data[rowIndex].selected
            1 -> data[rowIndex].extension
            2 -> data[rowIndex].fileCount
            else -> data[rowIndex].size // the size, and its share of the total
        }
    }

    /**
     * Tri-state checkbox in the header of the selection column
     */
    private object CheckBoxHeaderRenderer : TableCellRenderer {
        val checkBox = FlatTriStateCheckBox().apply {
            horizontalAlignment = SwingConstants.CENTER
            isOpaque = true
            background = UIManager.getColor("Card.background")
            border = MatteBorder(0, 0, 1, 0, UIManager.getColor("Card.borderColor"))
        }

        override fun getTableCellRendererComponent(
            table: JTable, value: Any?, isSelected: Boolean, hasFocus: Boolean, row: Int, column: Int,
        ): Component = checkBox

        fun syncWithSelection(table: JTable) {
            val selected = ExtensionModel.selectionCount()
            checkBox.state = when {
                selected == 0 -> FlatTriStateCheckBox.State.UNSELECTED
                selected == ExtensionModel.rowCount -> FlatTriStateCheckBox.State.SELECTED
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
            table: JTable, value: Any?, isSelected: Boolean, hasFocus: Boolean, row: Int, column: Int,
        ): Component {
            super.getTableCellRendererComponent(table, value, isSelected, false, row, column)
            border = EmptyBorder(0, 4, 0, 0)
            iconTextGap = 10
            icon = iconCache[value]
            text = ".${value.toString().lowercase()}"
            font = uiFont("semibold.font")
            if (!isSelected) foreground = uiColor("grayForeground")
            return this
        }
    }

    /**
     * Right aligned numbers; sizes are formatted
     */
    private class NumberRenderer(private val isSize: Boolean) : DefaultTableCellRenderer() {
        init {
            horizontalAlignment = RIGHT
        }

        override fun getTableCellRendererComponent(
            table: JTable, value: Any?, isSelected: Boolean, hasFocus: Boolean, row: Int, column: Int,
        ): Component {
            super.getTableCellRendererComponent(table, value, isSelected, false, row, column)
            border = EmptyBorder(0, 0, 0, 12)
            text = if (isSize) (value as Long).getFormattedSize() else "%,d".format(value as Int)
            return this
        }
    }

    /**
     * A bar showing how much of the total size belongs to the extension
     */
    private class ShareRenderer : JComponent(), TableCellRenderer {
        private var fraction = 0.0
        private var selected = false

        init {
            border = EmptyBorder(0, 8, 0, 16)
        }

        override fun getTableCellRendererComponent(
            table: JTable, value: Any?, isSelected: Boolean, hasFocus: Boolean, row: Int, column: Int,
        ): Component {
            val total = ExtensionModel.totalSize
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
     * Scans a folder in background, collecting count and size of the files for each extension.
     * Files without extension and symbolic links are ignored, as the deletion does.
     */
    private inner class ScanWorker(private val directory: File, private val recursive: Boolean, private val generation: Int) :
        SwingWorker<ScanResult, Unit>() {

        override fun doInBackground(): ScanResult {
            val stats = TreeMap<String, LongArray>() // extension -> [count, size]
            val samples = HashMap<String, File>()

            fun visit(file: Path, attrs: BasicFileAttributes) {
                if (!attrs.isRegularFile) return
                val ext = file.extension.uppercase()
                if (ext.isEmpty()) return

                stats.getOrPut(ext) { LongArray(2) }.let { it[0]++; it[1] += attrs.size() }
                samples.putIfAbsent(ext, file.toFile())
            }

            val root = directory.toPath()

            if (recursive) {
                Files.walkFileTree(root, object : SimpleFileVisitor<Path>() {
                    override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                        visit(file, attrs)
                        return if (isCancelled) FileVisitResult.TERMINATE else FileVisitResult.CONTINUE
                    }

                    override fun visitFileFailed(file: Path, exc: IOException) = FileVisitResult.CONTINUE
                })
            } else {
                Files.newDirectoryStream(root).use { stream ->
                    for (file in stream) {
                        try {
                            visit(file, Files.readAttributes(file, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS))
                        } catch (e: IOException) {
                            Logger.warn { "Cannot read $file" } // NON-NLS
                        }
                    }
                }
            }

            return ScanResult(stats.map { (ext, s) -> ExtensionInfo(ext, s[0].toInt(), s[1]) }, samples)
        }

        override fun done() {
            if (generation != scanGeneration || isCancelled) return

            val result = try {
                get()
            } catch (e: Exception) {
                Logger.error(e)
                ScanResult(emptyList(), emptyMap())
            }

            result.samples.forEach { (ext, file) ->
                if (ext !in iconCache)
                    FileSystemView.getFileSystemView().getSystemIcon(file, 18, 18)?.let { iconCache[ext] = it }
            }

            ExtensionModel.setData(result.extensions)
            showTableOrMessage(if (result.extensions.isEmpty()) i18nString("scan.empty") else null)
        }
    }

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
        icon = FontIcon.of(FontAwesomeSolid.FOLDER_OPEN, 14, Color.WHITE)
        iconTextGap = 8
        setMnemonic('F')
        addActionListener { browseDirectory() }
        putClientProperty("JComponent.roundRect", true)
    }

    private val directoryField = FlatTextField().apply {
        leadingIcon = FontIcon.of(FontAwesomeSolid.FOLDER, 16, UIManager.getColor("primaryColor"))
        putClientProperty(FlatClientProperties.STYLE, "arc: 999; margin: 6,10,6,10; borderColor: \$Card.borderColor")
        addActionListener {
            chronologyPopup.dispose()

            val path = File(text)
            if (path.isDirectory && path != currentDirectory)
                updateDirectory(path)
            else
                UIManager.getLookAndFeel().provideErrorFeedback(this)
        }
        transferHandler = FieldTransferHandler { path ->
            if (path.isDirectory && path != currentDirectory)
                updateDirectory(path)
            else
                UIManager.getLookAndFeel().provideErrorFeedback(this)
        }
    }

    private val filesTile = Tile(getSvgIcon("file-set.svg", 26, 26), "0", i18nString("tile.files"), UIManager.getColor("tile.purple"))
    private val extensionsTile = Tile(getSvgIcon("file-extension.svg", 26, 26), "0", i18nString("tile.extensions"), UIManager.getColor("tile.green"))
    private val selectedTile = Tile(getSvgIcon("check.svg", 24, 24), "0", i18nString("tile.selected"), UIManager.getColor("primaryColor"))
    private val sizeTile = Tile(getSvgIcon("file-size.svg", 26, 26), "0 bytes", i18nString("tile.toFree"), UIManager.getColor("tile.orange"))

    private val table: JTable = JTable(ExtensionModel).apply {
        rowSorter = TableRowSorter(ExtensionModel).apply {
            setSortable(0, false)
            setSortable(4, false)
        }
        fillsViewportHeight = true
        showVerticalLines = false
        intercellSpacing = Dimension(0, 1)
        putClientProperty(FlatClientProperties.STYLE, "selectionBackground: \$Table.selectionBackground")

        columnModel.getColumn(0).apply {
            maxWidth = 44
            minWidth = 44
            headerRenderer = CheckBoxHeaderRenderer
        }
        columnModel.getColumn(1).cellRenderer = ExtensionRenderer()
        columnModel.getColumn(2).apply { cellRenderer = NumberRenderer(false); preferredWidth = 70 }
        columnModel.getColumn(3).apply { cellRenderer = NumberRenderer(true); preferredWidth = 90 }
        columnModel.getColumn(4).apply { cellRenderer = ShareRenderer(); preferredWidth = 180 }

        val defaultHeaderRenderer = tableHeader.defaultRenderer
        tableHeader.defaultRenderer = TableCellRenderer { t, value, isSelected, hasFocus, row, column ->
            defaultHeaderRenderer.getTableCellRendererComponent(t, value, isSelected, hasFocus, row, column).apply {
                if (this is JLabel) {
                    val numeric = t.convertColumnIndexToModel(column) in 2..3
                    horizontalAlignment = if (numeric) SwingConstants.RIGHT else SwingConstants.LEFT
                    horizontalTextPosition = SwingConstants.LEADING
                    border = BorderFactory.createCompoundBorder(
                        MatteBorder(0, 0, 1, 0, UIManager.getColor("Card.borderColor")),
                        EmptyBorder(0, if (numeric) 0 else 4, 0, if (numeric) 12 else 0)
                    )
                }
            }
        }
        tableHeader.putClientProperty(
            FlatClientProperties.STYLE,
            "separatorColor: \$Card.background; bottomSeparatorColor: \$Card.background; background: \$Card.background"
        )
        tableHeader.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (SwingUtilities.isLeftMouseButton(e) && table.convertColumnIndexToModel(tableHeader.columnAtPoint(e.point)) == 0) {
                    ExtensionModel.selectAll(ExtensionModel.selectionCount() < ExtensionModel.rowCount)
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
        icon = FontIcon.of(FontAwesomeSolid.BROOM, 40, UIManager.getColor("Bar.trackColor"))
    }

    private val tableBody = JPanel(CardLayout()).apply {
        isOpaque = false
        add(JScrollPane(table).apply {
            border = BorderFactory.createEmptyBorder()
            viewport.background = UIManager.getColor("Card.background")
        }, "table") // NON-NLS
        add(messageLabel, "message") // NON-NLS
    }

    private val tableCard = Card(MigLayout("insets 12 4 4 4, fill", "[grow][][]", "[][grow, fill]")).apply { // NON-NLS
        add(JLabel(i18nString("cleaner.tableTitle")).apply {
            font = uiFont("h3.font")
            foreground = uiColor("grayForeground")
        }, "gapx 12") // NON-NLS
        add(JLabel(i18nString("recursionOption.text")))
        add(recursionToggleButton, "gapx 6 12, wrap") // NON-NLS
        add(tableBody, "span, grow, gapy 6") // NON-NLS
    }

    private val actionCard = Card(MigLayout("insets 10 16 10 10, fill", "[][grow][]", "[center]")).apply { // NON-NLS
        add(trashToggleButton)

        JPanel().apply {
            isOpaque = false
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            add(JLabel(i18nString("trashOption.text")).apply {
                font = uiFont("semibold.font")
                foreground = uiColor("grayForeground")
            })
            add(trashHintLabel)
        }.let { add(it, "gapx 10") } // NON-NLS

        add(cleanButton, "h 40!") // NON-NLS
    }

    private val mainScene = object : Drawer.Scene() {
        init {
            layout = MigLayout("insets 18 20 18 20, fill", "[grow, sg tile][grow, sg tile][grow, sg tile][grow, sg tile][]", "[]14[]14[grow, fill]14[]") // NON-NLS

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
        override fun getPreferences(): Properties {
            return Properties().apply {
                setProperty("last-folder", currentDirectory.toPath().normalize().absolutePathString())
                setProperty("use-trash", trashToggleButton.isSelected.toString())
                setProperty("recursive", recursionToggleButton.isSelected.toString())
            }
        }

        @Suppress("HardCodedStringLiteral")
        override fun injectPreferences(properties: Properties) {
            org.mth.execute {
                trashToggleButton.isSelected = trashSupported && properties.getProperty("use-trash", "true").toBoolean()
                recursionToggleButton.isSelected = properties.getProperty("recursive", "false").toBoolean()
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

    private val drawer = Drawer(scenePanel).apply {
        addScene(i18nString("scene.clean.title"), getSvgIcon("delete.svg", 22, 22), mainScene)
        addScene(i18nString("scene.history.title"), getSvgIcon("history.svg", 22, 22, Color.WHITE, UIManager.getColor("primaryForeground")), HistoryPanel())
    }

    init {
        addPropertyChangeListener(this)
        ExtensionModel.addTableModelListener { refreshSummary() }

        add(scenePanel, BorderLayout.CENTER)
        add(drawer, BorderLayout.WEST)

        title = i18nString("app.name")
        defaultCloseOperation = EXIT_ON_CLOSE
        preferredSize = Dimension(980, 660)
        minimumSize = Dimension(860, 560)

        refreshSummary()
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
        val selectedFiles = ExtensionModel.selectedFileCount()
        val selectedSize = ExtensionModel.selectedTotalFileSize().getFormattedSize()
        val toTrash = trashToggleButton.isSelected

        filesTile.setText("%,d".format(ExtensionModel.totalFileCount()))
        extensionsTile.setText(ExtensionModel.rowCount.toString())
        selectedTile.setText("%,d".format(selectedFiles))
        sizeTile.setText(ExtensionModel.selectedTotalFileSize().getFormattedSize())
        CheckBoxHeaderRenderer.syncWithSelection(table)

        trashHintLabel.text = i18nString(
            when {
                !trashSupported -> "trashOption.hint.unsupported"
                toTrash -> "trashOption.hint.on"
                else -> "trashOption.hint.off"
            }
        )

        cleanButton.isEnabled = selectedFiles > 0
        cleanButton.text = when {
            selectedFiles == 0 -> i18nString("clean.none")
            toTrash -> i18nString("clean.trash").format("%,d".format(selectedFiles), selectedSize)
            else -> i18nString("clean.delete").format("%,d".format(selectedFiles), selectedSize)
        }
        cleanButton.icon = FontIcon.of(if (toTrash) FontAwesomeSolid.TRASH_ALT else FontAwesomeSolid.TIMES_CIRCLE, 15, Color.WHITE)
        cleanButton.putClientProperty(
            FlatClientProperties.STYLE,
            if (toTrash) null else "background: \$dangerColor; focusedBackground: \$dangerColor; hoverBackground: darken(\$dangerColor, 6%); pressedBackground: darken(\$dangerColor, 12%)"
        )
    }

    private fun showTableOrMessage(message: String?) {
        if (message != null) messageLabel.text = message
        (tableBody.layout as CardLayout).show(tableBody, if (message == null) "table" else "message") // NON-NLS
    }

    private fun clean() {
        val count = ExtensionModel.selectedFileCount()
        if (count == 0) return

        val toTrash = trashToggleButton.isSelected
        val size = ExtensionModel.selectedTotalFileSize().getFormattedSize()

        val choice = JOptionPane.showConfirmDialog(
            this,
            i18nString(if (toTrash) "confirm.trash" else "confirm.delete").format("%,d".format(count), size),
            i18nString("app.name"),
            JOptionPane.YES_NO_OPTION,
            if (toTrash) JOptionPane.QUESTION_MESSAGE else JOptionPane.WARNING_MESSAGE
        )

        if (choice != JOptionPane.YES_OPTION)
            return

        val dialog = ProgressPopup()
        val job = DeletionJob(currentDirectory, ExtensionModel.getSelectedExtensions(), toTrash, recursionToggleButton.isSelected, dialog)

        SwingUtilities.invokeLater {
            dialog.addJob(job)
            dialog.setLocationRelativeTo(this)
            dialog.isVisible = true
        }
    }

    private fun browseDirectory() {
        fileChooser.currentDirectory = currentDirectory
        val result = fileChooser.showOpenDialog(this)

        if (result == JFileChooser.APPROVE_OPTION) {
            if (fileChooser.selectedFile != currentDirectory) {
                if (!(fileChooser.selectedFile.isDirectory))
                    UIManager.getLookAndFeel().provideErrorFeedback(directoryField)
                else
                    updateDirectory(fileChooser.selectedFile)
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
        ExtensionModel.setData(emptyList())
        showTableOrMessage(i18nString("scan.running"))

        ScanWorker(currentDirectory, recursionToggleButton.isSelected, ++scanGeneration).also {
            currentScan = it
            it.execute()
        }
    }

    override fun propertyChange(evt: PropertyChangeEvent) {
        if (evt.propertyName == "job-done") {
            scan()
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