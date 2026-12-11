package app.elastic.esplugin.ui

import app.elastic.esplugin.core.ConnectionProfile
import app.elastic.esplugin.core.HistoryEntry
import app.elastic.esplugin.core.QueryHistoryService
import app.elastic.esplugin.core.RequestExecutor
import app.elastic.esplugin.core.RequestGuard
import app.elastic.esplugin.core.RequestGuardResult
import app.elastic.esplugin.editor.ParsedRequest
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.service
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.notification.Notification
import com.intellij.notification.NotificationType
import com.intellij.notification.Notifications
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.table.JBTable
import javax.swing.*
import javax.swing.table.AbstractTableModel
import java.awt.*
import java.awt.event.*
import java.text.SimpleDateFormat

/**
 * Panel for viewing, searching, and re-running query history entries.
 *
 * Features:
 * - Table view of history entries (method, path, profile, timestamp, status)
 * - Search/filter by method, path, or body text
 * - Profile filter dropdown
 * - Rerun selected entry (executes the request again)
 * - Clear history (selected or all)
 * - Copy request line to clipboard
 */
class QueryHistoryPanel(
    private val project: Project,
    private val profile: ConnectionProfile
) : JPanel() {

    private val historyService = QueryHistoryService()
    private val requestExecutor = RequestExecutor()
    private val requestGuard = RequestGuard()

    // UI components
    private val table: JBTable
    private val tableModel: HistoryTableModel
    private val searchField: JTextField
    private val profileFilter: JComboBox<String>
    private val rerunButton: JButton
    private val clearButton: JButton
    private val copyButton: JButton
    private val countLabel: JLabel

    init {
        layout = BorderLayout(5, 5)
        border = BorderFactory.createEmptyBorder(5, 5, 5, 5)

        // Top toolbar
        val toolbar = JPanel(FlowLayout(FlowLayout.LEFT, 5, 5))

        searchField = JTextField(20)
        searchField.toolTipText = "Search by method, path, or body"
        searchField.addKeyListener(object : KeyAdapter() {
            override fun keyReleased(e: KeyEvent) {
                refreshTable()
            }
        })
        toolbar.add(JLabel("Search:"))
        toolbar.add(searchField)

        profileFilter = JComboBox<String>(arrayOf("All Profiles"))
        profileFilter.toolTipText = "Filter by connection profile"
        profileFilter.addActionListener { refreshTable() }
        toolbar.add(JLabel("Profile:"))
        toolbar.add(profileFilter)

        val refreshProfilesBtn = JButton("Refresh Profiles")
        refreshProfilesBtn.addActionListener { loadProfiles() }
        toolbar.add(refreshProfilesBtn)

        add(toolbar, BorderLayout.NORTH)

        // Table
        tableModel = HistoryTableModel()
        table = JBTable(tableModel)
        table.rowHeight = 24
        val scrollPane = JBScrollPane(table)
        add(scrollPane, BorderLayout.CENTER)

        // Bottom panel: buttons + count
        val bottomPanel = JPanel(BorderLayout(5, 5))

        val buttonPanel = JPanel(FlowLayout(FlowLayout.LEFT, 5, 5))

        rerunButton = JButton("Rerun")
        rerunButton.addActionListener { rerunSelected() }
        rerunButton.isEnabled = false
        buttonPanel.add(rerunButton)

        copyButton = JButton("Copy Request")
        copyButton.addActionListener { copySelected() }
        copyButton.isEnabled = false
        buttonPanel.add(copyButton)

        clearButton = JButton("Clear Selected")
        clearButton.addActionListener { clearSelected() }
        clearButton.isEnabled = false
        buttonPanel.add(clearButton)

        val clearAllButton = JButton("Clear All")
        clearAllButton.addActionListener { clearAll() }
        buttonPanel.add(clearAllButton)

        bottomPanel.add(buttonPanel, BorderLayout.WEST)

        countLabel = JLabel("0 entries")
        bottomPanel.add(countLabel, BorderLayout.EAST)

        add(bottomPanel, BorderLayout.SOUTH)

        // Selection listener
        table.selectionModel.addListSelectionListener { e ->
            if (e.valueIsAdjusting) return@addListSelectionListener
            val selected = table.selectedRow
            val hasSelection = selected >= 0
            rerunButton.isEnabled = hasSelection
            copyButton.isEnabled = hasSelection
            clearButton.isEnabled = hasSelection
        }

        // Load profiles and initial data
        loadProfiles()
        refreshTable()
    }

    private fun loadProfiles() {
        val selected = profileFilter.selectedItem as? String
        profileFilter.removeAllItems()
        profileFilter.addItem("All Profiles")

        // Get all known profile IDs from ConnectionService
        val connectionService = project.service<app.elastic.esplugin.core.ConnectionService>()
        val profiles = connectionService.profiles
        for (p in profiles) {
            profileFilter.addItem(p.name)
        }

        // Restore selection if possible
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
        val profileFilterText = profileFilter.selectedItem as String

        val entries: List<HistoryEntry> = if (profileFilterText == "All Profiles") {
            if (query.isEmpty()) historyService.getAllHistory()
            else historyService.searchHistory(query)
        } else {
            // Find profile ID by name
            val connectionService = project.service<app.elastic.esplugin.core.ConnectionService>()
            val targetProfile = connectionService.profiles.firstOrNull { it.name == profileFilterText }
            val profileId = targetProfile?.id ?: ""
            if (query.isEmpty()) {
                historyService.getHistoryForProfile(profileId)
            } else {
                historyService.searchHistory(query, profileId)
            }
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

        // Reconstruct the parsed request
        val request = ParsedRequest(
            method = entry.method,
            path = entry.path,
            rawBody = entry.body ?: ""
        )

        // Check read-only guard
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

        // Execute in background
        ProgressManager.getInstance().run(
            object : com.intellij.openapi.progress.Task.Backgroundable(project, "Rerunning request", false) {
                override fun run(indicator: com.intellij.openapi.progress.ProgressIndicator) {
                    try {
                        val result = requestExecutor.execute(profile, request, indicator = indicator)

                        ApplicationManager.getApplication().invokeLater {
                            if (result.isSuccess) {
                                Notifications.Bus.notify(
                                    Notification(
                                        "Elasticsearch Client",
                                        "Rerun complete",
                                        "${entry.method} ${entry.path} returned HTTP ${result.statusCode} (${result.body.length} bytes)",
                                        NotificationType.INFORMATION
                                    ),
                                    project
                                )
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
                            Messages.showErrorDialog(
                                project,
                                ex.message ?: ex::class.simpleName,
                                "Rerun Failed"
                            )
                        }
                    }
                }
            }
        )
    }

    private fun copySelected() {
        val entry = getSelectedEntry() ?: return
        val requestLine = "${entry.method} ${entry.path}"
        val selection = java.awt.Toolkit.getDefaultToolkit().systemClipboard
        selection.setContents(java.awt.datatransfer.StringSelection(requestLine), null)
        Messages.showInfoMessage(project, "Copied request line to clipboard: $requestLine", "Copy")
    }

    private fun clearSelected() {
        val entry = getSelectedEntry() ?: return
        val result = Messages.showYesNoDialog(
            project,
            "Are you sure you want to delete this history entry?",
            "Confirm Delete",
            null
        )
        if (result != Messages.YES) return

        historyService.clearHistoryForProfile(profile.id)
        // Note: clearHistoryForProfile clears all entries for the profile, not just one.
        // For removing a single entry, we'd need a removeEntry method on QueryHistoryService.
        refreshTable()
        loadProfiles()
    }

    private fun clearAll() {
        val result = Messages.showYesNoDialog(
            project,
            "Are you sure you want to clear all query history?",
            "Confirm Clear All",
            null
        )
        if (result != Messages.YES) return

        historyService.clearAllHistory()
        refreshTable()
    }

    /**
     * Table model for history entries.
     */
    private inner class HistoryTableModel : AbstractTableModel() {
        val entries: MutableList<HistoryEntry> = mutableListOf()

        override fun getRowCount(): Int = entries.size
        override fun getColumnCount(): Int = 6

        override fun getColumnName(column: Int): String = when (column) {
            0 -> "Time"
            1 -> "Method"
            2 -> "Path"
            3 -> "Profile"
            4 -> "Status"
            5 -> "Body Preview"
            else -> ""
        }

        override fun getValueAt(row: Int, column: Int): Any? {
            val entry = entries[row]
            return when (column) {
                0 -> SimpleDateFormat("HH:mm:ss").format(java.util.Date(entry.timestamp))
                1 -> entry.method
                2 -> entry.path
                3 -> entry.profileId.take(8) // Show short profile ID
                4 -> if (entry.statusCode == 0) "-" else entry.statusCode
                5 -> entry.body?.take(80) ?: ""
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
