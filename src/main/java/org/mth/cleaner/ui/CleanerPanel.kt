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
import com.formdev.flatlaf.extras.components.FlatTextField
import net.miginfocom.swing.MigLayout
import org.mth.cleaner.ApplicationContext.i18nString
import org.mth.cleaner.FolderHistory
import org.mth.cleaner.Profile
import org.mth.cleaner.ProfileStore
import org.mth.cleaner.Rule
import org.mth.cleaner.RuleMatch
import org.mth.cleaner.Settings
import org.mth.cleaner.VERSION_CONTROL_FOLDERS
import org.mth.cleaner.scanFolder
import org.mth.getFormattedSize
import org.mth.swing.ToggleButton
import org.mth.swing.ToggleListener
import org.tinylog.Logger
import java.awt.CardLayout
import java.awt.Color
import java.awt.Component
import java.awt.Desktop
import java.awt.Dimension
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.io.File
import java.util.function.Consumer
import javax.swing.BorderFactory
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
import javax.swing.JScrollPane
import javax.swing.JTable
import javax.swing.ListSelectionModel
import javax.swing.SwingConstants
import javax.swing.SwingUtilities
import javax.swing.SwingWorker
import javax.swing.UIManager
import javax.swing.filechooser.FileSystemView
import javax.swing.table.TableRowSorter
import kotlin.io.path.absolutePathString

/**
 * The cleaner scene: folder, profile, the rules matching some file with their preview, and the clean action
 *
 * @param owner the window, owner of the folder history popup
 * @param recentFolders the folders opened recently, updated when a folder is opened
 */
@Suppress("JavaIoSerializableObjectMustHaveReadResolve")
class CleanerPanel(owner: JFrame, private val recentFolders: FolderHistory) : Drawer.Scene() {

    /** Called when a clean starts and ends, so that the window can disable what would interfere */
    var onBusyChanged: (Boolean) -> Unit = {}

    private val ruleModel = RuleTableModel()

    private val headerCheckBox = HeaderCheckBoxRenderer(ruleModel)

    /** System icon of each rule, taken from its first file */
    private val iconCache = mutableMapOf<Rule, Icon>()

    private var currentDirectory = File(System.getProperty("user.home"))

    private var scanGeneration = 0

    private var currentScan: ScanWorker? = null

    private var currentJob: DeletionJob? = null

    private val fileChooser = JFileChooser().apply {
        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        isMultiSelectionEnabled = false
    }

    private val actionBar = ActionBar(
        onClean = { clean() },
        onTrashChanged = { refreshSummary() },
        onStop = { currentJob?.stop() },
    )

    private val recursionLabel = JLabel(i18nString("recursionOption.text"))

    private val recursionToggleButton = ToggleButton().apply {
        foreground = UIManager.getColor("primaryColor")
        preferredSize = Dimension(46, 26)
        minimumSize = preferredSize
        addEventToggleSelected(object : ToggleListener {
            override fun onSelected(selected: Boolean) = scan()
            override fun onAnimated(animated: Float) {}
        })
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
            openDirectory(File(text))
        }
        transferHandler = FieldTransferHandler { openDirectory(it) }
    }

    private val chronologyPopup: ChronologyPopup = ChronologyPopup(owner, directoryField, recentFolders).apply {
        onItemClick = Consumer {
            updateDirectory(it.toFile())
            dispose()
        }
    }

    private val filesTile = Tile(Icons.get("files", 26, Color.WHITE), "0", i18nString("tile.files"), UIManager.getColor("tile.purple"))
    private val extensionsTile =
        Tile(Icons.get("category", 26, Color.WHITE), "0", i18nString("tile.extensions"), UIManager.getColor("tile.green"))
    private val selectedTile =
        Tile(Icons.get("list-check", 26, Color.WHITE), "0", i18nString("tile.selected"), UIManager.getColor("primaryColor"))
    private val sizeTile =
        Tile(Icons.get("database", 26, Color.WHITE), "0 bytes", i18nString("tile.toFree"), UIManager.getColor("tile.orange"))

    /** True while the profile list is being replaced, to avoid a scan for each change of the combo */
    private var reloadingProfiles = false

    private val profileBox = JComboBox(ProfileStore.profiles.toTypedArray()).apply {
        renderer = object : DefaultListCellRenderer() {
            override fun getListCellRendererComponent(
                list: JList<*>?,
                value: Any?,
                index: Int,
                isSelected: Boolean,
                cellHasFocus: Boolean,
            ): Component = super.getListCellRendererComponent(list, (value as? Profile)?.name, index, isSelected, cellHasFocus)
        }
        font = uiFont("semibold.font")
        putClientProperty("JComponent.roundRect", true)
        addActionListener { if (!reloadingProfiles) scan() }
    }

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

    private val previewPanel = PreviewPanel(ruleModel)

    private val table: JTable = JTable(ruleModel).apply {
        rowSorter = TableRowSorter(ruleModel).apply {
            setSortable(0, false)
            setSortable(4, false)
            setComparator(1, compareBy<Rule> { it.label.lowercase() })
        }
        selectionModel.selectionMode = ListSelectionModel.SINGLE_SELECTION
        selectionModel.addListSelectionListener { if (!it.valueIsAdjusting) previewPanel.show(selectedRuleRow()) }
        fillsViewportHeight = true
        showVerticalLines = false
        intercellSpacing = Dimension(0, 1)
        putClientProperty(FlatClientProperties.STYLE, "selectionBackground: \$Table.selectionBackground")

        columnModel.getColumn(0).apply {
            maxWidth = 44
            minWidth = 44
            headerRenderer = headerCheckBox
        }
        columnModel.getColumn(1).cellRenderer = ExtensionRenderer(iconCache)
        columnModel.getColumn(2).apply {
            cellRenderer = NumberRenderer(false)
            preferredWidth = 70
        }
        columnModel.getColumn(3).apply {
            cellRenderer = NumberRenderer(true)
            preferredWidth = 90
        }
        columnModel.getColumn(4).apply {
            cellRenderer = ShareRenderer(ruleModel)
            preferredWidth = 140
        }

        styleHeader(this, setOf(2, 3))
        tableHeader.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (SwingUtilities.isLeftMouseButton(e) && convertColumnIndexToModel(tableHeader.columnAtPoint(e.point)) == 0) {
                    ruleModel.selectAll(ruleModel.selectionCount() < ruleModel.rowCount)
                }
            }
        })
    }

    /** Shown in place of the table while scanning or when there is nothing to show */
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
        }.let { add(it, TABLE) }
        add(messageLabel, MESSAGE)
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
            add(recursionLabel)
            add(recursionToggleButton)
        }.let { add(it, "growx, wrap") } // NON-NLS
        add(tableBody, "grow, gapy 8") // NON-NLS
    }

    init {
        layout = MigLayout(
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
        add(actionBar, "span, growx") // NON-NLS

        ruleModel.addTableModelListener { refreshSummary() }
        refreshSummary()
        updateProfileWarning()
    }

    override fun storeSettings(settings: Settings) {
        settings.lastFolder = currentDirectory
        settings.useTrash = actionBar.toTrash
        settings.recursive = recursionToggleButton.isSelected
        settings.profileId = (profileBox.selectedItem as Profile).id
    }

    override fun applySettings(settings: Settings) {
        org.mth.execute {
            actionBar.toTrash = settings.useTrash
            recursionToggleButton.isSelected = settings.recursive
            profileBox.selectedItem = ProfileStore.byId(settings.profileId)
            val lastFolder = settings.lastFolder?.takeIf { it.isDirectory }
            updateDirectory(lastFolder ?: File(System.getProperty("user.home")))
        }
    }

    override fun onShow() {
        updateDirectory(currentDirectory)
    }

    /** Updates tiles, header checkbox, preview header and the action bar after any change of data or selection */
    private fun refreshSummary() {
        val selected = ruleModel.selectedFiles()
        val selectedSize = selected.sumOf { it.size }.getFormattedSize()

        filesTile.setText("%,d".format(ruleModel.totalFileCount()))
        extensionsTile.setText(ruleModel.rowCount.toString())
        selectedTile.setText("%,d".format(selected.size))
        sizeTile.setText(selectedSize)
        headerCheckBox.syncWithSelection(table)
        previewPanel.refreshHeader(selectedRuleRow())
        actionBar.update(selected.size, selectedSize)
    }

    /** Reads the profile files again, keeping the selected profile when it still exists */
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

    private fun showTableOrMessage(message: String?) {
        if (message != null) messageLabel.text = message
        (tableBody.layout as CardLayout).show(tableBody, if (message == null) TABLE else MESSAGE)
    }

    private fun clean() {
        val files = ruleModel.selectedFiles()
        val count = files.size
        if (count == 0) return

        val toTrash = actionBar.toTrash
        val size = files.sumOf { it.size }.getFormattedSize()

        val choice = JOptionPane.showConfirmDialog(
            this,
            i18nCount(if (toTrash) "confirm.trash" else "confirm.delete", count).format("%,d".format(count), size),
            i18nString("app.name"),
            JOptionPane.YES_NO_OPTION,
            if (toTrash) JOptionPane.QUESTION_MESSAGE else JOptionPane.WARNING_MESSAGE,
        )
        if (choice != JOptionPane.YES_OPTION) return

        val root = currentDirectory.toPath()
        actionBar.startProgress(count)
        setBusy(true)

        currentJob = DeletionJob(
            files.map { it.path.toFile() },
            toTrash,
            onProgress = { done, total, current ->
                actionBar.progress(done, total, runCatching { root.relativize(current.toPath()).toString() }.getOrDefault(current.name))
            },
            onFinished = { result ->
                currentJob = null
                setBusy(false)
                actionBar.finish(result)
                scan()
            },
        ).also { it.execute() }
    }

    /** While a clean runs, the controls that would change what is being removed are disabled */
    private fun setBusy(busy: Boolean) {
        listOf<JComponent>(
            directoryField,
            browseButton,
            profileBox,
            openProfilesButton,
            reloadProfilesButton,
            recursionToggleButton,
            table,
            previewPanel.table,
        ).forEach { it.isEnabled = !busy }
        onBusyChanged(busy)
    }

    private fun browseDirectory() {
        fileChooser.currentDirectory = currentDirectory

        if (fileChooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION && fileChooser.selectedFile != currentDirectory) {
            if (fileChooser.selectedFile.isDirectory) {
                updateDirectory(fileChooser.selectedFile)
            } else {
                UIManager.getLookAndFeel().provideErrorFeedback(directoryField)
            }
        }
    }

    /** Opens a folder typed or dropped in the folder field */
    private fun openDirectory(path: File) {
        if (path.isDirectory && path != currentDirectory) {
            updateDirectory(path)
        } else {
            UIManager.getLookAndFeel().provideErrorFeedback(directoryField)
        }
    }

    private fun updateDirectory(directory: File) {
        recentFolders.add(directory.toPath())

        currentDirectory = directory
        directoryField.text = currentDirectory.toPath().normalize().absolutePathString()

        scan()
    }

    /** Lists in the tooltip of the subfolder option the folders that [profile] does not enter */
    private fun updateSkippedFolders(profile: Profile) {
        val folders = (VERSION_CONTROL_FOLDERS + profile.skipped.map { it.pattern }).joinToString(", ")
        val tooltip = i18nString("recursionOption.skipped").format(folders)
        recursionLabel.toolTipText = tooltip
        recursionToggleButton.toolTipText = tooltip
    }

    /** Scans [currentDirectory] in background; a newer scan discards the results of the older ones */
    private fun scan() {
        currentScan?.cancel(true)
        ruleModel.setData(emptyList(), false)
        showTableOrMessage(i18nString("scan.running"))
        updateSkippedFolders(profileBox.selectedItem as Profile)

        ScanWorker(currentDirectory, recursionToggleButton.isSelected, profileBox.selectedItem as Profile, ++scanGeneration).also {
            currentScan = it
            it.execute()
        }
    }

    private fun showScanResult(directory: File, profile: Profile, result: List<RuleMatch>) {
        result.forEach { match ->
            if (match.rule !in iconCache) {
                match.files.firstOrNull()?.let { entry ->
                    FileSystemView.getFileSystemView().getSystemIcon(entry.path.toFile(), 18, 18)?.let { iconCache[match.rule] = it }
                }
            }
        }

        previewPanel.root = directory.toPath()
        ruleModel.setData(result, profile.preselect)
        showTableOrMessage(if (result.isEmpty()) i18nString("scan.empty") else null)

        if (table.rowCount > 0) table.setRowSelectionInterval(0, 0) else previewPanel.show(selectedRuleRow())
    }

    /** Scans a folder in background with the selected profile */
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
            showScanResult(directory, profile, result)
        }
    }

    private companion object {
        const val TABLE = "table" // NON-NLS
        const val MESSAGE = "message" // NON-NLS
    }
}
