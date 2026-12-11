package app.elastic.esplugin.ui

import app.elastic.esplugin.core.ClientFactory
import app.elastic.esplugin.core.ConnectionProfile
import app.elastic.esplugin.core.ConnectionService
import app.elastic.esplugin.core.EnvironmentTag
import app.elastic.esplugin.core.EsErrorKind
import app.elastic.esplugin.editor.EsLanguage
import app.elastic.esplugin.service.ClusterData
import app.elastic.esplugin.service.ExplorerService
import app.elastic.esplugin.service.IndexOperationsService
import app.elastic.esplugin.settings.ConnectionSettings
import com.intellij.ide.BrowserUtil
import com.intellij.notification.Notification
import com.intellij.notification.NotificationType
import com.intellij.notification.Notifications
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.ide.scratch.ScratchRootType
import com.intellij.ui.JBColor
import com.intellij.ui.JBSplitter
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextField
import com.intellij.ui.content.ContentFactory
import com.intellij.ui.treeStructure.Tree
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Component
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.DefaultListCellRenderer
import javax.swing.JButton
import javax.swing.JComboBox
import javax.swing.JLabel
import javax.swing.JList
import javax.swing.JMenuItem
import javax.swing.JPanel
import javax.swing.JPopupMenu
import javax.swing.tree.DefaultTreeModel

/**
 * Tool window showing Elasticsearch connections, cluster explorer tree, and index details.
 */
@Suppress("MagicNumber", "TooManyFunctions", "LabeledExpression", "LongMethod", "CyclomaticComplexMethod")
class ConnectionsToolWindowFactory : ToolWindowFactory {

    private lateinit var connectionCombo: JComboBox<ConnectionProfile>
    private lateinit var explorerTree: Tree
    private lateinit var treeModel: DefaultTreeModel
    private lateinit var clusterRoot: ExplorerTreeNode
    private lateinit var indicesGroup: ExplorerTreeNode
    private lateinit var aliasesGroup: ExplorerTreeNode
    private lateinit var nodesGroup: ExplorerTreeNode
    private lateinit var dataStreamsGroup: ExplorerTreeNode
    private lateinit var templatesGroup: ExplorerTreeNode
    private lateinit var healthLabel: JLabel
    private lateinit var indexDetailsPanel: IndexDetailsPanel
    private lateinit var filterField: JBTextField
    private lateinit var hideSystemCheck: JBCheckBox
    private lateinit var editButton: JButton
    private lateinit var deleteButton: JButton
    private lateinit var testButton: JButton
    private lateinit var refreshButton: JButton
    private lateinit var createIndexButton: JButton
    private lateinit var templatesButton: JButton

    private var currentProfile: ConnectionProfile? = null
    private var lastClusterData: ClusterData? = null
    private var isRefreshingCombo = false

    private val greenColor = JBColor(Color(0, 140, 0), Color(98, 190, 98))
    private val yellowColor = JBColor(Color(180, 130, 0), Color(220, 180, 60))
    private val redColor = JBColor(Color(180, 0, 0), Color(230, 100, 100))

    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val panel = JPanel(BorderLayout(0, 4))
        panel.border = JBUI.Borders.empty(6)

        panel.add(buildHeaderPanel(project), BorderLayout.NORTH)
        panel.add(buildCenterSplitter(project), BorderLayout.CENTER)
        panel.add(buildHealthPanel(), BorderLayout.SOUTH)

        wireConnectionActions(project)
        refreshCombo(selectInitial = true)

        val content = ContentFactory.getInstance().createContent(panel, "Connections", false)
        toolWindow.contentManager.addContent(content)
    }

    private fun buildHeaderPanel(project: Project): JPanel {
        val headerPanel = JPanel(BorderLayout(0, 4))
        headerPanel.add(buildConnectionRow(project), BorderLayout.NORTH)
        headerPanel.add(buildActionsRow(project), BorderLayout.SOUTH)
        return headerPanel
    }

    private fun buildConnectionRow(project: Project): JPanel {
        val row1 = JPanel(BorderLayout(6, 0))
        connectionCombo = JComboBox<ConnectionProfile>().apply {
            renderer = ConnectionCellRenderer()
            minimumSize = Dimension(120, 28)
        }
        val crudPanel = JPanel(FlowLayout(FlowLayout.RIGHT, 4, 0))
        val addButton = JButton("Add")
        editButton = JButton("Edit")
        deleteButton = JButton("Delete")
        crudPanel.add(addButton)
        crudPanel.add(editButton)
        crudPanel.add(deleteButton)

        row1.add(JLabel("Connection:"), BorderLayout.WEST)
        row1.add(connectionCombo, BorderLayout.CENTER)
        row1.add(crudPanel, BorderLayout.EAST)

        addButton.addActionListener {
            if (ConnectionDialog(project).showAndGet()) {
                refreshCombo(selectInitial = true)
            }
        }
        editButton.addActionListener {
            val selected = connectionCombo.selectedItem as? ConnectionProfile ?: return@addActionListener
            if (ConnectionDialog(project, selected).showAndGet()) {
                refreshCombo(selectInitial = false)
                loadSelectedProfile(project)
            }
        }
        deleteButton.addActionListener {
            val selected = connectionCombo.selectedItem as? ConnectionProfile ?: return@addActionListener
            val confirm = Messages.showYesNoDialog(
                project,
                "Delete connection '${selected.name}'?",
                "Confirm Delete",
                Messages.getQuestionIcon()
            )
            if (confirm == Messages.YES) {
                ConnectionService.getInstance().removeProfile(selected.id)
                refreshCombo(selectInitial = true)
            }
        }
        return row1
    }

    private fun buildActionsRow(project: Project): JPanel {
        val row2 = JPanel(BorderLayout(6, 0))
        val actionsPanel = JPanel(FlowLayout(FlowLayout.LEFT, 4, 0))
        testButton = JButton("Test")
        refreshButton = JButton("Refresh")
        createIndexButton = JButton("New Index")
        templatesButton = JButton("Templates/ILM")
        actionsPanel.add(testButton)
        actionsPanel.add(refreshButton)
        actionsPanel.add(createIndexButton)
        actionsPanel.add(templatesButton)

        testButton.addActionListener {
            (connectionCombo.selectedItem as? ConnectionProfile)?.let { testConnection(project, it) }
        }
        refreshButton.addActionListener {
            (connectionCombo.selectedItem as? ConnectionProfile)?.let { loadClusterData(project, it) }
        }
        createIndexButton.addActionListener {
            val profile = connectionCombo.selectedItem as? ConnectionProfile ?: return@addActionListener
            if (profile.readOnly) {
                notify(project, "Blocked", "Connection '${profile.name}' is read-only.", NotificationType.WARNING)
                return@addActionListener
            }
            CreateIndexDialog(project, profile) {
                loadClusterData(project, profile)
            }.show()
        }
        templatesButton.addActionListener {
            val profile = connectionCombo.selectedItem as? ConnectionProfile ?: return@addActionListener
            TemplatesAndPipelinesDialog(project, profile).show()
        }

        filterField = JBTextField().apply {
            emptyText.text = "Filter indices..."
            addKeyListener(object : KeyAdapter() {
                override fun keyReleased(e: KeyEvent) {
                    lastClusterData?.let { updateTree(it) }
                }
            })
        }

        hideSystemCheck = JBCheckBox("Hide system", ConnectionSettings.getInstance().hideSystemIndices).apply {
            toolTipText = "Hide indices starting with '.'"
            addActionListener {
                ConnectionSettings.getInstance().hideSystemIndices = isSelected
                lastClusterData?.let { updateTree(it) }
            }
        }

        row2.add(actionsPanel, BorderLayout.WEST)
        row2.add(filterField, BorderLayout.CENTER)
        row2.add(hideSystemCheck, BorderLayout.EAST)
        return row2
    }

    private fun buildCenterSplitter(project: Project): JBSplitter {
        clusterRoot = ExplorerTreeNode.createClusterRoot("Select a connection", null)
        indicesGroup = ExplorerTreeNode.createIndicesGroup()
        aliasesGroup = ExplorerTreeNode.createAliasesGroup()
        nodesGroup = ExplorerTreeNode.createNodesGroup()
        dataStreamsGroup = ExplorerTreeNode.createDataStreamsGroup()
        templatesGroup = ExplorerTreeNode.createTemplatesGroup()

        clusterRoot.add(indicesGroup)
        clusterRoot.add(aliasesGroup)
        clusterRoot.add(nodesGroup)
        clusterRoot.add(dataStreamsGroup)
        clusterRoot.add(templatesGroup)

        treeModel = DefaultTreeModel(clusterRoot)
        explorerTree = Tree(treeModel).apply {
            cellRenderer = ExplorerCellRenderer()
            showsRootHandles = true
            emptyText.text = "Select a connection to explore cluster"
        }

        explorerTree.addTreeSelectionListener { event ->
            val node = event.path.lastPathComponent as? ExplorerTreeNode ?: return@addTreeSelectionListener
            if (node.type == ExplorerNodeType.INDEX) {
                val info = node.indexInfo
                val profile = currentProfile
                if (info != null && profile != null) {
                    loadIndexDetails(project, profile, info.index)
                }
            } else {
                indexDetailsPanel.clear()
            }
        }

        installContextMenu(project)

        val treePanel = JPanel(BorderLayout(0, 4)).apply {
            val label = JLabel("Explorer").apply { font = font.deriveFont(13f) }
            add(label, BorderLayout.NORTH)
            add(JBScrollPane(explorerTree), BorderLayout.CENTER)
            minimumSize = Dimension(150, 120)
        }

        indexDetailsPanel = IndexDetailsPanel()
        val detailsPanel = JPanel(BorderLayout(0, 4)).apply {
            val label = JLabel("Index Details").apply { font = font.deriveFont(13f) }
            add(label, BorderLayout.NORTH)
            add(indexDetailsPanel, BorderLayout.CENTER)
            minimumSize = Dimension(150, 120)
        }

        return JBSplitter(false, 0.42f).apply {
            setAndLoadSplitterProportionKey("ElasticConnections.Splitter")
            firstComponent = treePanel
            secondComponent = detailsPanel
        }
    }

    private fun installContextMenu(project: Project) {
        val popupMenu = JPopupMenu()
        val browseDocsItem = JMenuItem("Browse Documents")
        val openQueryItem = JMenuItem("Open in Query Editor")
        val copyItem = JMenuItem("Copy Name")
        val refreshIdxItem = JMenuItem("Refresh Index")
        val flushIdxItem = JMenuItem("Flush Index")
        val clearCacheItem = JMenuItem("Clear Index Cache")
        val openIdxItem = JMenuItem("Open Index")
        val closeIdxItem = JMenuItem("Close Index")
        val copyIdxItem = JMenuItem("Copy / Reindex Index...")
        val deleteIdxItem = JMenuItem("Delete Index")
        val openDocsItem = JMenuItem("Open Elasticsearch Docs")

        popupMenu.add(browseDocsItem)
        popupMenu.add(openQueryItem)
        popupMenu.add(copyItem)
        popupMenu.addSeparator()
        popupMenu.add(refreshIdxItem)
        popupMenu.add(flushIdxItem)
        popupMenu.add(clearCacheItem)
        popupMenu.add(openIdxItem)
        popupMenu.add(closeIdxItem)
        popupMenu.add(copyIdxItem)
        popupMenu.add(deleteIdxItem)
        popupMenu.addSeparator()
        popupMenu.add(openDocsItem)

        explorerTree.addMouseListener(object : MouseAdapter() {
            override fun mousePressed(e: MouseEvent) = maybeShowPopup(e)
            override fun mouseReleased(e: MouseEvent) = maybeShowPopup(e)
            override fun mouseClicked(e: MouseEvent) {
                if (e.clickCount == 2) {
                    val node = explorerTree.lastSelectedPathComponent as? ExplorerTreeNode ?: return
                    if (node.type == ExplorerNodeType.INDEX) {
                        openIndexInDocuments(project, node.name)
                    }
                }
            }

            private fun maybeShowPopup(e: MouseEvent) {
                if (!e.isPopupTrigger) return
                val row = explorerTree.getClosestRowForLocation(e.x, e.y)
                if (row < 0) return
                explorerTree.selectionPath = explorerTree.getPathForRow(row)
                val node = explorerTree.lastSelectedPathComponent as? ExplorerTreeNode ?: return
                val isIndex = node.type == ExplorerNodeType.INDEX
                val isBrowsable = isIndex || node.type == ExplorerNodeType.ALIAS ||
                    node.type == ExplorerNodeType.DATA_STREAM
                val isWritable = currentProfile?.readOnly != true

                browseDocsItem.isVisible = isBrowsable
                openQueryItem.isVisible = isBrowsable
                listOf(
                    refreshIdxItem, flushIdxItem, clearCacheItem,
                    openIdxItem, closeIdxItem, copyIdxItem, deleteIdxItem
                ).forEach {
                    it.isVisible = isIndex && isWritable
                }
                popupMenu.show(explorerTree, e.x, e.y)
            }
        })

        browseDocsItem.addActionListener {
            val node = selectedNode() ?: return@addActionListener
            openIndexInDocuments(project, node.name)
        }
        openQueryItem.addActionListener {
            val node = selectedNode() ?: return@addActionListener
            openIndexInQueryEditor(project, node.name)
        }
        copyItem.addActionListener {
            val node = selectedNode() ?: return@addActionListener
            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(node.name), null)
        }
        refreshIdxItem.addActionListener {
            runIndexOp(project, "Refresh", false) { svc, p, idx, ind -> svc.refreshIndex(p, idx, ind) }
        }
        flushIdxItem.addActionListener {
            runIndexOp(project, "Flush", false) { svc, p, idx, ind -> svc.flushIndex(p, idx, ind) }
        }
        clearCacheItem.addActionListener {
            runIndexOp(project, "Clear Cache", false) { svc, p, idx, ind -> svc.clearCache(p, idx, ind) }
        }
        openIdxItem.addActionListener {
            runIndexOp(project, "Open Index", false) { svc, p, idx, ind -> svc.openIndex(p, idx, ind) }
        }
        closeIdxItem.addActionListener {
            runIndexOp(project, "Close Index", true) { svc, p, idx, ind -> svc.closeIndex(p, idx, ind) }
        }
        copyIdxItem.addActionListener {
            val node = selectedNode() ?: return@addActionListener
            val profile = currentProfile ?: return@addActionListener
            CopyIndexDialog(project, profile, node.name) {
                loadClusterData(project, profile)
            }.show()
        }
        deleteIdxItem.addActionListener {
            runIndexOp(project, "Delete Index", true) { svc, p, idx, ind -> svc.deleteIndex(p, idx, ind) }
        }
        openDocsItem.addActionListener {
            BrowserUtil.browse("https://www.elastic.co/guide/en/elasticsearch/reference/current/index.html")
        }
    }

    private fun selectedNode(): ExplorerTreeNode? =
        explorerTree.selectionPath?.lastPathComponent as? ExplorerTreeNode

    private fun openIndexInDocuments(project: Project, indexName: String) {
        val tw = ToolWindowManager.getInstance(project).getToolWindow("Elasticsearch.Documents")
        tw?.show {
            val content = tw.contentManager.getContent(0)
            val tablePanel = content?.component?.getClientProperty("DocumentTablePanel") as? DocumentTablePanel
            tablePanel?.setIndex(indexName)
        }
    }

    private fun openIndexInQueryEditor(project: Project, indexName: String) {
        val content = "GET /$indexName/_search\n{\n  \"query\": {\n    \"match_all\": {}\n  },\n  \"size\": 25\n}\n"
        val file = ScratchRootType.getInstance().createScratchFile(
            project,
            "$indexName.es",
            EsLanguage,
            content
        ) ?: return
        FileEditorManager.getInstance(project).openFile(file, true)
    }

    @Suppress("MaxLineLength")
    private fun runIndexOp(
        project: Project,
        opName: String,
        confirm: Boolean,
        action: (
            IndexOperationsService,
            ConnectionProfile,
            String,
            ProgressIndicator
        ) -> app.elastic.esplugin.core.RequestResult
    ) {
        val node = selectedNode() ?: return
        val profile = currentProfile ?: return
        val indexName = node.name
        if (confirm) {
            val ans = Messages.showYesNoDialog(
                project,
                "$opName '$indexName' on cluster '${profile.name}'?",
                "Confirm $opName",
                Messages.getWarningIcon()
            )
            if (ans != Messages.YES) return
        }
        ProgressManager.getInstance().run(object : Task.Backgroundable(project, "$opName '$indexName'", true) {
            override fun run(indicator: ProgressIndicator) {
                val res = action(IndexOperationsService(), profile, indexName, indicator)
                ApplicationManager.getApplication().invokeLater {
                    if (res.isSuccess) {
                        notify(
                            project,
                            "$opName Complete",
                            "$opName succeeded on '$indexName'.",
                            NotificationType.INFORMATION
                        )
                        loadClusterData(project, profile)
                    } else {
                        notify(project, "$opName Failed", res.error ?: "HTTP ${res.statusCode}", NotificationType.ERROR)
                    }
                }
            }
        })
    }

    private fun buildHealthPanel(): JPanel {
        val healthPanel = JPanel(BorderLayout())
        healthPanel.border = JBUI.Borders.empty(4, 2, 2, 2)
        healthLabel = JLabel("Cluster health: --")
        healthLabel.font = healthLabel.font.deriveFont(12f)
        healthPanel.add(healthLabel, BorderLayout.WEST)
        return healthPanel
    }

    private fun wireConnectionActions(project: Project) {
        connectionCombo.addActionListener {
            if (!isRefreshingCombo) {
                loadSelectedProfile(project)
            }
        }
        updateActionButtons(false)
    }

    private fun loadSelectedProfile(project: Project) {
        val selected = connectionCombo.selectedItem as? ConnectionProfile
        currentProfile = selected
        ConnectionService.getInstance().setActiveProfile(selected?.id)
        updateActionButtons(selected != null)
        if (selected != null) {
            loadClusterData(project, selected)
        } else {
            resetExplorerEmpty()
        }
    }

    private fun updateActionButtons(hasSelection: Boolean) {
        editButton.isEnabled = hasSelection
        deleteButton.isEnabled = hasSelection
        testButton.isEnabled = hasSelection
        refreshButton.isEnabled = hasSelection
        createIndexButton.isEnabled = hasSelection && currentProfile?.readOnly != true
        templatesButton.isEnabled = hasSelection
    }

    private fun refreshCombo(selectInitial: Boolean) {
        isRefreshingCombo = true
        try {
            val previousId = (connectionCombo.selectedItem as? ConnectionProfile)?.id
                ?: ConnectionService.getInstance().activeProfile?.id
            connectionCombo.removeAllItems()
            val profiles = ConnectionService.getInstance().profiles
            profiles.forEach { connectionCombo.addItem(it) }

            if (profiles.isNotEmpty()) {
                val matchIdx = profiles.indexOfFirst { it.id == previousId }
                connectionCombo.selectedIndex = if (matchIdx >= 0) matchIdx else 0
            }
        } finally {
            isRefreshingCombo = false
        }

        if (selectInitial) {
            val selected = connectionCombo.selectedItem as? ConnectionProfile
            currentProfile = selected
            updateActionButtons(selected != null)
            if (selected != null) {
                val project = com.intellij.openapi.project.ProjectManager.getInstance().openProjects.firstOrNull()
                if (project != null) {
                    ConnectionService.getInstance().setActiveProfile(selected.id)
                    loadClusterData(project, selected)
                }
            } else {
                resetExplorerEmpty()
            }
        }
    }

    private fun resetExplorerEmpty() {
        lastClusterData = null
        clusterRoot = ExplorerTreeNode.createClusterRoot("Select a connection", null)
        indicesGroup.removeAllChildren()
        aliasesGroup.removeAllChildren()
        nodesGroup.removeAllChildren()
        dataStreamsGroup.removeAllChildren()
        templatesGroup.removeAllChildren()
        clusterRoot.add(indicesGroup)
        clusterRoot.add(aliasesGroup)
        clusterRoot.add(nodesGroup)
        clusterRoot.add(dataStreamsGroup)
        clusterRoot.add(templatesGroup)
        treeModel.setRoot(clusterRoot)
        treeModel.reload()
        indexDetailsPanel.clear()
        healthLabel.text = "Cluster health: --"
        healthLabel.foreground = JBColor.GRAY
    }

    private fun loadClusterData(project: Project, profile: ConnectionProfile) {
        indicesGroup.removeAllChildren()
        aliasesGroup.removeAllChildren()
        nodesGroup.removeAllChildren()
        dataStreamsGroup.removeAllChildren()
        templatesGroup.removeAllChildren()
        clusterRoot = ExplorerTreeNode.createClusterRoot("${profile.name} (loading...)", null)
        clusterRoot.add(indicesGroup)
        clusterRoot.add(aliasesGroup)
        clusterRoot.add(nodesGroup)
        clusterRoot.add(dataStreamsGroup)
        clusterRoot.add(templatesGroup)
        treeModel.setRoot(clusterRoot)
        treeModel.reload()

        healthLabel.text = "Cluster health: loading..."
        healthLabel.foreground = JBColor.GRAY

        ExplorerService.getInstance().loadClusterData(
            project,
            profile,
            onSuccess = { data ->
                lastClusterData = data
                val clusterName = data.health?.clusterName ?: profile.name
                clusterRoot = ExplorerTreeNode.createClusterRoot(clusterName, data.health)
                clusterRoot.add(indicesGroup)
                clusterRoot.add(aliasesGroup)
                clusterRoot.add(nodesGroup)
                clusterRoot.add(dataStreamsGroup)
                clusterRoot.add(templatesGroup)
                treeModel.setRoot(clusterRoot)
                updateTree(data)
                updateHealthLabel(data)
                // Notify listeners that cluster data is available (e.g. Documents index dropdown)
                ConnectionService.getInstance().setActiveProfile(profile.id)
            },
            onError = { ex ->
                healthLabel.text = "Cluster health: connection error"
                healthLabel.foreground = redColor
                val kind = EsErrorKind.fromException(ex as? Exception ?: Exception(ex))
                notify(
                    project,
                    "Failed to load cluster '${profile.name}'",
                    "${kind.message}: ${ex.message}",
                    kind.notificationType
                )
            }
        )
    }

    private fun updateHealthLabel(data: ClusterData) {
        val status = data.health?.status?.uppercase() ?: "UNKNOWN"
        val nodes = data.health?.numberOfNodes ?: 0
        val shards = data.health?.activeShards ?: 0
        healthLabel.text = "Cluster health: $status ($nodes nodes, $shards shards, ${data.indices.size} indices)"
        healthLabel.foreground = when (data.health?.status?.lowercase()) {
            "green" -> greenColor
            "yellow" -> yellowColor
            "red" -> redColor
            else -> JBColor.GRAY
        }
    }

    private fun updateTree(data: ClusterData) {
        indicesGroup.removeAllChildren()
        aliasesGroup.removeAllChildren()
        nodesGroup.removeAllChildren()
        dataStreamsGroup.removeAllChildren()
        templatesGroup.removeAllChildren()

        val filter = filterField.text.trim().lowercase()
        val hideSystem = hideSystemCheck.isSelected

        data.indices
            .filter { !hideSystem || !it.index.startsWith(".") }
            .filter { filter.isEmpty() || it.index.lowercase().contains(filter) }
            .forEach { indicesGroup.add(ExplorerTreeNode.createIndexNode(it)) }

        data.aliases
            .filter { !hideSystem || !it.alias.startsWith(".") }
            .filter { filter.isEmpty() || it.alias.lowercase().contains(filter) }
            .forEach { aliasesGroup.add(ExplorerTreeNode.createAliasNode(it)) }

        data.nodes
            .filter { filter.isEmpty() || it.name.lowercase().contains(filter) }
            .forEach { nodesGroup.add(ExplorerTreeNode.createNodeInfoNode(it)) }

        data.dataStreams
            .filter { !hideSystem || !it.name.startsWith(".") }
            .filter { filter.isEmpty() || it.name.lowercase().contains(filter) }
            .forEach { dataStreamsGroup.add(ExplorerTreeNode.createDataStreamNode(it)) }

        data.templates
            .filter { !hideSystem || !it.name.startsWith(".") }
            .filter { filter.isEmpty() || it.name.lowercase().contains(filter) }
            .forEach { templatesGroup.add(ExplorerTreeNode.createTemplateNode(it)) }

        treeModel.reload()
        explorerTree.expandRow(0)
        explorerTree.expandRow(1)
    }

    private fun loadIndexDetails(project: Project, profile: ConnectionProfile, indexName: String) {
        ProgressManager.getInstance().run(
            object : Task.Backgroundable(project, "Loading details for '$indexName'", true) {
                override fun run(indicator: ProgressIndicator) {
                    try {
                        val restClient = ClientFactory.createRestClient(profile)
                        try {
                            val details = ExplorerService.getInstance().fetchIndexDetails(restClient, indexName)
                            ApplicationManager.getApplication().invokeLater {
                                indexDetailsPanel.loadDetails(details)
                            }
                        } finally {
                            restClient.close()
                        }
                    } catch (ex: Exception) {
                        ApplicationManager.getApplication().invokeLater {
                            indexDetailsPanel.clear()
                            notify(project, "Failed to load index details", "${ex.message}", NotificationType.ERROR)
                        }
                    }
                }
            }
        )
    }

    private fun testConnection(project: Project, profile: ConnectionProfile) {
        ProgressManager.getInstance().run(
            object : Task.Backgroundable(project, "Testing connection '${profile.name}'", true) {
                override fun run(indicator: ProgressIndicator) {
                    try {
                        val info = ClientFactory.identifyCluster(profile)
                        ApplicationManager.getApplication().invokeLater {
                            notify(
                                project,
                                "Connection successful",
                                "Cluster: ${info.clusterName}\nVersion: ${info.version}\nUUID: ${info.clusterUuid}",
                                NotificationType.INFORMATION
                            )
                        }
                    } catch (ex: Exception) {
                        ApplicationManager.getApplication().invokeLater {
                            val kind = EsErrorKind.fromException(ex)
                            notify(
                                project,
                                "Connection failed: ${profile.name}",
                                "${kind.message}\n${ex.message}",
                                kind.notificationType
                            )
                        }
                    }
                }
            }
        )
    }

    private fun notify(project: Project, title: String, content: String, type: NotificationType) {
        Notifications.Bus.notify(
            Notification("Elasticsearch.Connection", title, content, type),
            project
        )
    }
}

/**
 * Custom cell renderer for connection profiles.
 * Shows environment tag, lock icon for read-only connections, and profile name.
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
        if (value is ConnectionProfile && component is JLabel) {
            val lock = if (value.readOnly) "🔒 " else ""
            val env = when (value.environmentTag) {
                EnvironmentTag.PROD -> "[PROD]"
                EnvironmentTag.STAGE -> "[STAGE]"
                EnvironmentTag.DEV -> "[DEV]"
            }
            component.text = "$lock${value.name} $env"
            component.toolTipText =
                "${value.name} (${value.environmentTag}) | ${value.urls.joinToString(", ")} | Auth: ${value.authType}"
        }
        return component
    }
}
