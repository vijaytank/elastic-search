package app.elastic.esplugin.ui

import app.elastic.esplugin.core.ConnectionProfile
import app.elastic.esplugin.core.ConnectionService
import app.elastic.esplugin.core.HistoryEntry
import app.elastic.esplugin.core.QueryHistoryService
import app.elastic.esplugin.core.RequestExecutor
import app.elastic.esplugin.core.RequestGuard
import app.elastic.esplugin.core.RequestGuardResult
import app.elastic.esplugin.editor.LastResponseHolder
import app.elastic.esplugin.editor.ParsedRequest
import app.elastic.esplugin.editor.ResponseViewerToolWindowFactory
import com.intellij.notification.Notification
import com.intellij.notification.NotificationType
import com.intellij.notification.Notifications
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.ui.JBSplitter
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.components.JBTextField
import com.intellij.ui.table.JBTable
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.FlowLayout
import java.awt.Font
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.swing.JButton
import javax.swing.JComboBox
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.table.AbstractTableModel

/**
 * Panel for viewing, searching, previewing, and re-running query history entries.
 */
@Suppress("MagicNumber")
class QueryHistoryPanel(
    private val project: Project,
    private val profile: ConnectionProfile
) : JPanel() {

    private val historyService: QueryHistoryService
        get() = QueryHistoryService.getInstance()
    private val requestExecutor = RequestExecutor()
    private val requestGuard = RequestGuard()

    private val table: JBTable
    private val tableModel: HistoryTableModel
    private val searchField: JBTextField
    private val profileFilter: JComboBox<String>
    private val previewArea: JBTextArea
    private val rerunButton: JButton
    private val clearButton: JButton
    private val copyButton: JButton
    private val countLabel: JLabel

    private val timeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        .withZone(ZoneId.systemDefault())

    init {
        layout = BorderLayout(4, 4)
        border = JBUI.Borders.empty(4)

        // Top toolbar
        val toolbar = JPanel(BorderLayout(6, 0))
        val searchBox = JPanel(BorderLayout(4, 0))
        searchField = JBTextField().apply {
            emptyText.text = "Filter by method, path, or body..."
            addKeyListener(object : KeyAdapter() {
                override fun keyReleased(e: KeyEvent) = refreshTable()
            })
        }
        searchBox.add(JLabel("Search:"), BorderLayout.WEST)
        searchBox.add(searchField, BorderLayout.CENTER)

        val rightControls = JPanel(FlowLayout(FlowLayout.RIGHT, 4, 0))
        profileFilter = JComboBox(arrayOf("All Profiles")).apply {
            addActionListener { refreshTable() }
        }
        val refreshBtn = JButton("Refresh").apply {
            addActionListener {
                loadProfiles()
                refreshTable()
            }
        }
        rightControls.add(JLabel("Profile:"))
        rightControls.add(profileFilter)
        rightControls.add(refreshBtn)

        toolbar.add(searchBox, BorderLayout.CENTER)
        toolbar.add(rightControls, BorderLayout.EAST)
        add(toolbar, BorderLayout.NORTH)

        // Table + Preview splitter
        tableModel = HistoryTableModel()
        table = JBTable(tableModel).apply {
            rowHeight = 24
            emptyText.text = "No query history yet. Run a query or search documents."
        }
        previewArea = JBTextArea().apply {
            isEditable = false
            font = Font(Font.MONOSPACED, Font.PLAIN, 12)
            emptyText.text = "Select a history entry to inspect request and response"
        }

        val splitter = JBSplitter(true, 0.55f).apply {
            setAndLoadSplitterProportionKey("Elasticsearch.QueryHistory.Splitter")
            firstComponent = JBScrollPane(table)
            secondComponent = JBScrollPane(previewArea)
        }
        add(splitter, BorderLayout.CENTER)

        // Bottom panel: buttons + count
        val bottomPanel = JPanel(BorderLayout(4, 4))
        val buttonPanel = JPanel(FlowLayout(FlowLayout.LEFT, 4, 2))

        rerunButton = JButton("Rerun").apply {
            isEnabled = false
            addActionListener { rerunSelected() }
        }
        copyButton = JButton("Copy Request").apply {
            isEnabled = false
            addActionListener { copySelected() }
        }
        clearButton = JButton("Clear Selected").apply {
            isEnabled = false
            addActionListener { clearSelected() }
        }
        val clearAllButton = JButton("Clear All").apply {
            addActionListener { clearAll() }
        }
        buttonPanel.add(rerunButton)
        buttonPanel.add(copyButton)
        buttonPanel.add(clearButton)
        buttonPanel.add(clearAllButton)

        countLabel = JLabel("0 entries")
        bottomPanel.add(buttonPanel, BorderLayout.WEST)
        bottomPanel.add(countLabel, BorderLayout.EAST)
        add(bottomPanel, BorderLayout.SOUTH)

        table.selectionModel.addListSelectionListener { e ->
            if (e.valueIsAdjusting) return@addListSelectionListener
            val entry = getSelectedEntry()
            val hasSelection = entry != null
            rerunButton.isEnabled = hasSelection
            copyButton.isEnabled = hasSelection
            clearButton.isEnabled = hasSelection
            updatePreview(entry)
        }

        loadProfiles()
        refreshTable()
    }

    private fun updatePreview(entry: HistoryEntry?) {
        if (entry == null) {
            previewArea.text = ""
            return
        }
        val sb = StringBuilder()
        sb.append("${entry.method} ${entry.path}\n")
        if (!entry.body.isNullOrBlank()) {
            sb.append(entry.body).append("\n")
        }
        sb.append("\n--- Response (HTTP ${entry.statusCode}${if (entry.blocked) " BLOCKED" else ""}) ---\n")
        sb.append(entry.responseBody ?: "(empty)")
        previewArea.text = sb.toString()
        previewArea.caretPosition = 0
    }

    private fun loadProfiles() {
        val selected = profileFilter.selectedItem as? String
        profileFilter.removeAllItems()
        profileFilter.addItem("All Profiles")

        ConnectionService.getInstance().profiles.forEach { profileFilter.addItem(it.name) }

        if (selected != null) {
            for (i in 0 until profileFilter.itemCount) {
                if (profileFilter.getItemAt(i) == selected) {
                    profileFilter.selectedIndex = i
                    break
                }
            }
        }
    }

    private fun refreshTable() {
        val query = searchField.text.trim()
        val profileFilterText = profileFilter.selectedItem as? String ?: "All Profiles"

        val entries: List<HistoryEntry> = if (profileFilterText == "All Profiles") {
            if (query.isEmpty()) historyService.getAllHistory() else historyService.searchHistory(query)
        } else {
            val targetProfile = ConnectionService.getInstance().profiles.firstOrNull { it.name == profileFilterText }
            val profileId = targetProfile?.id ?: ""
            if (query.isEmpty()) historyService.getHistoryForProfile(profileId)
            else historyService.searchHistory(query, profileId)
        }

        tableModel.setEntries(entries)
        countLabel.text = "${entries.size} entr${if (entries.size == 1) "y" else "ies"}"
    }

    private fun getSelectedEntry(): HistoryEntry? {
        val row = table.selectedRow
        return if (row < 0) null else tableModel.entries.getOrNull(row)
    }

    private fun rerunSelected() {
        val entry = getSelectedEntry() ?: return
        val request = ParsedRequest(
            method = entry.method,
            path = entry.path,
            rawBody = entry.body ?: ""
        )

        val guardResult = requestGuard.check(profile, request)
        if (guardResult != RequestGuardResult.ALLOWED) {
            Notifications.Bus.notify(
                Notification(
                    "Elasticsearch Client",
                    "Rerun blocked",
                    requestGuard.getBlockReason(guardResult),
                    NotificationType.WARNING
                ),
                project
            )
            return
        }

        ProgressManager.getInstance().run(
            object : Task.Backgroundable(project, "Rerunning request", true) {
                override fun run(indicator: ProgressIndicator) {
                    try {
                        val result = requestExecutor.execute(profile, request, indicator = indicator)
                        ApplicationManager.getApplication().invokeLater {
                            refreshTable()
                            if (result.isSuccess) {
                                LastResponseHolder.set(
                                    result.body,
                                    "${entry.method} ${entry.path}",
                                    result.statusCode.toString(),
                                    result.durationMs
                                )
                                ResponseViewerToolWindowFactory.show(project)
                            } else {
                                Messages.showErrorDialog(
                                    project,
                                    "Rerun failed: ${result.error ?: "HTTP ${result.statusCode}"}",
                                    "Rerun Failed"
                                )
                            }
                        }
                    } catch (ex: Exception) {
                        ApplicationManager.getApplication().invokeLater {
                            Messages.showErrorDialog(project, ex.message ?: "Rerun failed", "Rerun Failed")
                        }
                    }
                }
            }
        )
    }

    private fun copySelected() {
        val entry = getSelectedEntry() ?: return
        val text = buildString {
            append("${entry.method} ${entry.path}")
            if (!entry.body.isNullOrEmpty()) {
                append("\n")
                append(entry.body)
            }
        }
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
    }

    private fun clearSelected() {
        val entry = getSelectedEntry() ?: return
        val confirm = Messages.showYesNoDialog(
            project,
            "Delete selected history entry (${entry.method} ${entry.path})?",
            "Clear Entry",
            Messages.getQuestionIcon()
        )
        if (confirm == Messages.YES) {
            historyService.clearHistoryForProfile(entry.profileId)
            refreshTable()
        }
    }

    private fun clearAll() {
        val confirm = Messages.showYesNoDialog(
            project,
            "Clear all query history?",
            "Clear All History",
            Messages.getWarningIcon()
        )
        if (confirm == Messages.YES) {
            historyService.clearAllHistory()
            refreshTable()
        }
    }

    private inner class HistoryTableModel : AbstractTableModel() {
        val entries: MutableList<HistoryEntry> = mutableListOf()
        private val columns = arrayOf("Time", "Method", "Path", "Status")

        override fun getRowCount(): Int = entries.size
        override fun getColumnCount(): Int = columns.size
        override fun getColumnName(column: Int): String = columns[column]

        override fun getValueAt(row: Int, column: Int): Any? {
            val entry = entries[row]
            return when (column) {
                0 -> timeFormatter.format(Instant.ofEpochMilli(entry.timestamp))
                1 -> entry.method
                2 -> entry.path
                3 -> when {
                    entry.blocked -> "BLOCKED"
                    entry.statusCode == 0 -> "ERROR"
                    else -> entry.statusCode.toString()
                }
                else -> null
            }
        }

        fun setEntries(newEntries: List<HistoryEntry>) {
            entries.clear()
            entries.addAll(newEntries)
            fireTableDataChanged()
        }
    }
}
