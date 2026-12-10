package app.elastic.esplugin.ui

import app.elastic.esplugin.core.ConnectionProfile
import app.elastic.esplugin.core.ConnectionService
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.content.Content
import com.intellij.ui.content.ContentFactory
import com.intellij.ui.components.JBList
import com.intellij.ui.components.labels.LinkLabel
import com.intellij.ui.components.panels.VerticalLayout
import com.intellij.util.ui.JBUI
import javax.swing.*
import javax.swing.event.ListSelectionEvent
import java.awt.Component

/**
 * Tool window showing the list of Elasticsearch connections.
 *
 * Allows adding, editing, and deleting connections.
 * Read-only connections show a lock badge.
 */
class ConnectionsToolWindowFactory : ToolWindowFactory {

    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val panel = JPanel(VerticalLayout(5))
        panel.border = JBUI.Borders.empty(10)

        // Header
        val titleLabel = JLabel("Elasticsearch Connections")
        titleLabel.font = titleLabel.font.deriveFont(16f)
        panel.add(titleLabel)

        // Connections list
        val listModel = DefaultListModel<ConnectionProfile>()
        val connectionList = JBList<ConnectionProfile>(listModel)
        connectionList.cellRenderer = ConnectionCellRenderer()
        connectionList.selectionModel.addListSelectionListener { e ->
            if (!e.valueIsAdjusting) {
                val selected = connectionList.selectedValue
                if (selected != null) {
                    // Could show details or enable test button
                }
            }
        }

        refreshList(listModel)

        panel.add(JScrollPane(connectionList))

        // Button panel
        val buttonPanel = JPanel()
        val addButton = JButton("Add Connection")
        val editButton = JButton("Edit")
        val deleteButton = JButton("Delete")
        val testButton = JButton("Test Connection")
        val refreshButton = JButton("Refresh")

        addButton.addActionListener {
            val dialog = ConnectionDialog(project)
            if (dialog.showAndGet()) {
                refreshList(listModel)
            }
        }

        editButton.addActionListener {
            val selected = connectionList.selectedValue
            if (selected != null) {
                val dialog = ConnectionDialog(project, selected)
                if (dialog.showAndGet()) {
                    refreshList(listModel)
                }
            }
        }

        deleteButton.addActionListener {
            val selected = connectionList.selectedValue
            if (selected != null) {
                val confirm = JOptionPane.showConfirmDialog(
                    panel,
                    "Delete connection '${selected.name}'?",
                    "Confirm Delete",
                    JOptionPane.YES_NO_OPTION
                )
                if (confirm == JOptionPane.YES_OPTION) {
                    ConnectionService.getInstance().removeProfile(selected.id)
                    refreshList(listModel)
                }
            }
        }

        testButton.addActionListener {
            val selected = connectionList.selectedValue
            if (selected != null) {
                val project1 = project
                val profile1 = selected
                com.intellij.openapi.progress.ProgressManager.getInstance().run(
                    object : com.intellij.openapi.progress.Task.Backgroundable(
                        project1,
                        "Testing connection '${profile1.name}'",
                        true
                    ) {
                        override fun run(indicator: com.intellij.openapi.progress.ProgressIndicator) {
                            try {
                                val info = app.elastic.esplugin.core.ClientFactory.identifyCluster(profile1)
                                com.intellij.openapi.application.ApplicationManager.getApplication()
                                    .invokeLater {
                                        val notification = com.intellij.notification.Notification(
                                            "Elasticsearch.Connection",
                                            "Connection successful",
                                            "Cluster: ${info.clusterName}\nVersion: ${info.version}\nUUID: ${info.clusterUuid}",
                                            com.intellij.notification.NotificationType.INFORMATION
                                        )
                                        com.intellij.notification.Notifications.Bus.notify(notification, project1)
                                    }
                            } catch (ex: Exception) {
                                com.intellij.openapi.application.ApplicationManager.getApplication()
                                    .invokeLater {
                                        val kind = app.elastic.esplugin.core.EsErrorKind.fromException(ex)
                                        val notification = com.intellij.notification.Notification(
                                            "Elasticsearch.Connection",
                                            "Connection failed: ${profile1.name}",
                                            "${kind.message}\n${ex.message}",
                                            kind.notificationType
                                        )
                                        com.intellij.notification.Notifications.Bus.notify(notification, project1)
                                    }
                            }
                        }
                    }
                )
            }
        }

        refreshButton.addActionListener {
            refreshList(listModel)
        }

        buttonPanel.add(addButton)
        buttonPanel.add(editButton)
        buttonPanel.add(deleteButton)
        buttonPanel.add(testButton)
        buttonPanel.add(refreshButton)

        panel.add(buttonPanel)

        // Enable/disable buttons based on selection
        connectionList.selectionModel.addListSelectionListener { e ->
            if (!e.valueIsAdjusting) {
                val hasSelection = connectionList.selectedValue != null
                editButton.isEnabled = hasSelection
                deleteButton.isEnabled = hasSelection
                testButton.isEnabled = hasSelection
            }
        }
        editButton.isEnabled = false
        deleteButton.isEnabled = false
        testButton.isEnabled = false

        val content = ContentFactory.SERVICE.getInstance().createContent(panel, "Connections", false)
        toolWindow.contentManager.addContent(content)
    }

    private fun refreshList(model: DefaultListModel<ConnectionProfile>) {
        model.clear()
        ConnectionService.getInstance().profiles.forEach { model.addElement(it) }
    }
}

/**
 * Custom cell renderer for connection profiles.
 * Shows a lock icon for read-only connections.
 */
class ConnectionCellRenderer : DefaultListCellRenderer() {

    override fun getListCellRendererComponent(
        list: JList<*>,
        value: Any?,
        index: Int,
        isSelected: Boolean,
        cellHasFocus: Boolean
    ): Component {
        val component = super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus)
        if (value is ConnectionProfile) {
            val label = component as JLabel
            val text = if (value.readOnly) "🔒 ${value.name}" else value.name
            label.text = text
            label.toolTipText = "${value.name}\nURLs: ${value.urls.joinToString(", ")}\nAuth: ${value.authType}\nEnv: ${value.environmentTag}\nRead-only: ${value.readOnly}"
        }
        return component
    }
}
