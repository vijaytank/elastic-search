package app.elastic.esplugin.ui

import app.elastic.esplugin.core.ClientFactory
import app.elastic.esplugin.core.ConnectionProfile
import app.elastic.esplugin.core.ConnectionService
import app.elastic.esplugin.core.EsErrorKind
import app.elastic.esplugin.core.IndexInfo
import app.elastic.esplugin.service.ClusterData
import app.elastic.esplugin.service.ExplorerService
import com.intellij.notification.Notification
import com.intellij.notification.NotificationType
import com.intellij.notification.Notifications
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.content.Content
import com.intellij.ui.content.ContentFactory
import com.intellij.ui.components.JBList
import com.intellij.util.ui.JBUI
import javax.swing.*
import javax.swing.event.ListSelectionEvent
import javax.swing.tree.DefaultTreeModel
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Component
import java.awt.Dimension

/**
 * Tool window showing the list of Elasticsearch connections and an explorer tree
 * for the selected connection.
 *
 * Allows adding, editing, and deleting connections.
 * The explorer tree shows Cluster > Indices > Aliases > Data streams > Templates.
 */
class ConnectionsToolWindowFactory : ToolWindowFactory {

    private lateinit var connectionCombo: JComboBox<ConnectionProfile>
    private lateinit var explorerTree: JTree
    private lateinit var treeModel: DefaultTreeModel
    private lateinit var clusterRoot: ExplorerTreeNode
    private lateinit var indicesGroup: ExplorerTreeNode
    private lateinit var aliasesGroup: ExplorerTreeNode
    private lateinit var dataStreamsGroup: ExplorerTreeNode
    private lateinit var templatesGroup: ExplorerTreeNode
    private lateinit var healthLabel: JLabel

    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val panel = JPanel(BorderLayout())
        panel.border = JBUI.Borders.empty(5)

        // Top panel: connection selector + buttons
        val topPanel = JPanel()
        topPanel.border = JBUI.Borders.empty(5)

        val selectLabel = JLabel("Connection:")
        connectionCombo = JComboBox<ConnectionProfile>()
        connectionCombo.preferredSize = Dimension(250, 25)

        val addButton = JButton("Add")
        val editButton = JButton("Edit")
        val deleteButton = JButton("Delete")
        val testButton = JButton("Test")
        val refreshButton = JButton("Refresh")

        topPanel.add(selectLabel)
        topPanel.add(connectionCombo)
        topPanel.add(addButton)
        topPanel.add(editButton)
        topPanel.add(deleteButton)
        topPanel.add(testButton)
        topPanel.add(refreshButton)

        panel.add(topPanel, BorderLayout.NORTH)

        // Center panel: explorer tree
        val treePanel = JPanel(BorderLayout())
        treePanel.border = JBUI.Borders.empty(5)

        val treeLabel = JLabel("Explorer")
        treeLabel.font = treeLabel.font.deriveFont(14f)
        treePanel.add(treeLabel, BorderLayout.NORTH)

        // Initialize tree structure
        clusterRoot = ExplorerTreeNode.createClusterRoot("Select a connection", null)
        indicesGroup = ExplorerTreeNode.createIndicesGroup()
        aliasesGroup = ExplorerTreeNode.createAliasesGroup()
        dataStreamsGroup = ExplorerTreeNode.createDataStreamsGroup()
        templatesGroup = ExplorerTreeNode.createTemplatesGroup()

        clusterRoot.add(indicesGroup)
        clusterRoot.add(aliasesGroup)
        clusterRoot.add(dataStreamsGroup)
        clusterRoot.add(templatesGroup)

        treeModel = DefaultTreeModel(clusterRoot)
        explorerTree = JTree(treeModel)
        explorerTree.cellRenderer = ExplorerCellRenderer()
        explorerTree.showsRootHandles = true

        val treeScroll = JScrollPane(explorerTree)
        treeScroll.preferredSize = Dimension(300, 400)
        treePanel.add(treeScroll, BorderLayout.CENTER)

        panel.add(treePanel, BorderLayout.CENTER)

        // Bottom panel: cluster health info
        val healthPanel = JPanel(BorderLayout())
        healthPanel.border = JBUI.Borders.empty(5)

        healthLabel = JLabel("Cluster health: --")
        healthLabel.font = healthLabel.font.deriveFont(12f)
        healthPanel.add(healthLabel, BorderLayout.WEST)

        panel.add(healthPanel, BorderLayout.SOUTH)

        // Initialize connection list (combo)
        refreshCombo()

        // Connection combo selection
        connectionCombo.addActionListener {
            val selected = connectionCombo.selectedItem as? ConnectionProfile
            if (selected != null) {
                loadClusterData(project, selected)
            }
        }

        // Button actions
        addButton.addActionListener {
            val dialog = ConnectionDialog(project)
            if (dialog.showAndGet()) {
                refreshCombo()
            }
        }

        editButton.addActionListener {
            val selected = connectionCombo.selectedItem as? ConnectionProfile
            if (selected != null) {
                val dialog = ConnectionDialog(project, selected)
                if (dialog.showAndGet()) {
                    refreshCombo()
                }
            }
        }

        deleteButton.addActionListener {
            val selected = connectionCombo.selectedItem as? ConnectionProfile
            if (selected != null) {
                val confirm = JOptionPane.showConfirmDialog(
                    panel,
                    "Delete connection '${selected.name}'?",
                    "Confirm Delete",
                    JOptionPane.YES_NO_OPTION
                )
                if (confirm == JOptionPane.YES_OPTION) {
                    ConnectionService.getInstance().removeProfile(selected.id)
                    refreshCombo()
                }
            }
        }

        testButton.addActionListener {
            val selected = connectionCombo.selectedItem as? ConnectionProfile
            if (selected != null) {
                testConnection(project, selected)
            }
        }

        refreshButton.addActionListener {
            val selected = connectionCombo.selectedItem as? ConnectionProfile
            if (selected != null) {
                loadClusterData(project, selected)
            }
        }

        // Enable/disable buttons based on selection
        connectionCombo.addActionListener {
            val hasSelection = connectionCombo.selectedItem != null
            editButton.isEnabled = hasSelection
            deleteButton.isEnabled = hasSelection
            testButton.isEnabled = hasSelection
            refreshButton.isEnabled = hasSelection
        }
        editButton.isEnabled = false
        deleteButton.isEnabled = false
        testButton.isEnabled = false
        refreshButton.isEnabled = false

        val content = ContentFactory.SERVICE.getInstance().createContent(panel, "Connections", false)
        toolWindow.contentManager.addContent(content)
    }

    private fun refreshCombo() {
        val selected = connectionCombo.selectedItem as? ConnectionProfile
        connectionCombo.removeAllItems()
        ConnectionService.getInstance().profiles.forEach { connectionCombo.addItem(it) }
        if (selected != null) {
            for (i in 0 until connectionCombo.itemCount) {
                if (connectionCombo.getItemAt(i).id == selected.id) {
                    connectionCombo.selectedIndex = i
                    break
                }
            }
        }
    }

    private fun loadClusterData(project: Project, profile: ConnectionProfile) {
        // Reset tree
        indicesGroup.removeAllChildren()
        aliasesGroup.removeAllChildren()
        dataStreamsGroup.removeAllChildren()
        templatesGroup.removeAllChildren()
        treeModel.reload()

        healthLabel.text = "Cluster health: loading..."

        ExplorerService().loadClusterData(project, profile,
            onSuccess = { data ->
                updateTree(data)
                healthLabel.text = "Cluster health: ${data.health?.status?.uppercase() ?: "unknown"} " +
                    "(${data.health?.numberOfNodes ?: 0} nodes, ${data.health?.activeShards ?: 0} shards)"
                healthLabel.foreground = when (data.health?.status?.lowercase()) {
                    "green" -> Color(0, 150, 0)
                    "yellow" -> Color(180, 150, 0)
                    "red" -> Color(180, 0, 0)
                    else -> Color.GRAY
                }
            },
            onError = { ex ->
                healthLabel.text = "Cluster health: error loading"
                healthLabel.foreground = Color.RED
                JOptionPane.showMessageDialog(
                    null,
                    "Failed to load cluster data: ${ex.message}",
                    "Error",
                    JOptionPane.ERROR_MESSAGE
                )
            }
        )
    }

    private fun updateTree(data: ClusterData) {
        // Add indices
        data.indices.forEach { info ->
            indicesGroup.add(ExplorerTreeNode.createIndexNode(info))
        }

        // Add aliases
        data.aliases.forEach { info ->
            aliasesGroup.add(ExplorerTreeNode.createAliasNode(info))
        }

        // Add data streams
        data.dataStreams.forEach { info ->
            dataStreamsGroup.add(ExplorerTreeNode.createDataStreamNode(info))
        }

        // Templates group - placeholder for now
        val templatesGroupNode = ExplorerTreeNode.createTemplatesGroup()
        templatesGroup.add(templatesGroupNode)

        treeModel.reload()
        explorerTree.expandRow(0)
    }

    private fun testConnection(project: Project, profile: ConnectionProfile) {
        ProgressManager.getInstance().run(
            object : Task.Backgroundable(
                project,
                "Testing connection '${profile.name}'",
                true
            ) {
                override fun run(indicator: ProgressIndicator) {
                    try {
                        val info = ClientFactory.identifyCluster(profile)
                        ApplicationManager.getApplication().invokeLater {
                            val notification = Notification(
                                "Elasticsearch.Connection",
                                "Connection successful",
                                "Cluster: ${info.clusterName}\nVersion: ${info.version}\nUUID: ${info.clusterUuid}",
                                NotificationType.INFORMATION
                            )
                            Notifications.Bus.notify(notification, project)
                        }
                    } catch (ex: Exception) {
                        ApplicationManager.getApplication().invokeLater {
                            val kind = EsErrorKind.fromException(ex)
                            val notification = Notification(
                                "Elasticsearch.Connection",
                                "Connection failed: ${profile.name}",
                                "${kind.message}\n${ex.message}",
                                kind.notificationType
                            )
                            Notifications.Bus.notify(notification, project)
                        }
                    }
                }
            }
        )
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

