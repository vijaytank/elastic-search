package app.elastic.esplugin.editor

import app.elastic.esplugin.core.ConnectionService
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTabbedPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.content.ContentFactory
import com.intellij.ui.treeStructure.Tree
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Color
import java.awt.FlowLayout
import java.awt.Font
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import javax.swing.Box
import javax.swing.JButton
import javax.swing.JFileChooser
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.tree.DefaultMutableTreeNode
import javax.swing.tree.DefaultTreeModel

/**
 * Holds the last response data for the response viewer tool window and notifies open viewers.
 */
object LastResponseHolder {
    private var responseBody: String = ""
    private var requestLine: String = ""
    private var status: String = "200"
    private var durationMs: Long = 0L
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    fun set(body: String, requestLine: String, status: String = "200", durationMs: Long = 0L) {
        this.responseBody = body
        this.requestLine = requestLine
        this.status = status
        this.durationMs = durationMs
        listeners.forEach { it() }
    }

    fun get(): Pair<String, String> = Pair(responseBody, requestLine)

    fun getDetails(): ResponseSnapshot = ResponseSnapshot(responseBody, requestLine, status, durationMs)

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    data class ResponseSnapshot(
        val body: String,
        val requestLine: String,
        val status: String,
        val durationMs: Long
    )
}

/**
 * Tool window factory for the Elasticsearch response viewer.
 */
class ResponseViewerToolWindowFactory : ToolWindowFactory {

    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val panel = ResponseViewerPanel(project)
        val content = ContentFactory.getInstance().createContent(panel.component, "Response", false)
        toolWindow.contentManager.addContent(content)

        val listener: () -> Unit = {
            com.intellij.openapi.application.ApplicationManager.getApplication().invokeLater {
                panel.refreshFromHolder()
            }
        }
        LastResponseHolder.addListener(listener)
        Disposer.register(content) {
            LastResponseHolder.removeListener(listener)
        }
        panel.refreshFromHolder()
    }

    companion object {
        const val TOOL_WINDOW_ID = "Elasticsearch.ResponseViewer"

        /** Show the response viewer tool window for a project. */
        fun show(project: Project) {
            val toolWindow = ToolWindowManager.getInstance(project).getToolWindow(TOOL_WINDOW_ID)
            toolWindow?.show(null)
        }
    }
}

/**
 * Panel for displaying Elasticsearch response data (Pretty JSON, Tree, and Raw views).
 */
@Suppress("MagicNumber")
class ResponseViewerPanel(@Suppress("UNUSED_PARAMETER") private val project: Project) {

    val component: JPanel = JPanel(BorderLayout(4, 4))

    private val mapper = ObjectMapper()
    private val tabbedPane = JBTabbedPane()
    private val responseText = JBTextArea()
    private val rawText = JBTextArea()
    private val jsonTree = Tree(DefaultTreeModel(DefaultMutableTreeNode("Response")))
    private val statusLabel = JLabel("Status: --")
    private val timeLabel = JLabel("Time: --")
    private val sizeLabel = JLabel("Size: --")
    private val readOnlyBadge = JLabel("READ-ONLY")

    init {
        readOnlyBadge.foreground = JBColor(Color(180, 0, 0), Color(230, 100, 100))
        readOnlyBadge.font = readOnlyBadge.font.deriveFont(Font.BOLD, 12f)
        readOnlyBadge.isVisible = false

        component.border = JBUI.Borders.empty(6)

        val infoPanel = JPanel(FlowLayout(FlowLayout.LEFT, 8, 2))
        infoPanel.add(statusLabel)
        infoPanel.add(timeLabel)
        infoPanel.add(sizeLabel)
        infoPanel.add(Box.createHorizontalGlue())
        infoPanel.add(readOnlyBadge)

        val monoFont = Font(Font.MONOSPACED, Font.PLAIN, 12)
        responseText.isEditable = false
        responseText.font = monoFont
        responseText.emptyText.text = "Run an Elasticsearch request (Ctrl+Enter) to view response"

        rawText.isEditable = false
        rawText.font = monoFont

        tabbedPane.addTab("Pretty", JBScrollPane(responseText))
        tabbedPane.addTab("Tree", JBScrollPane(jsonTree))
        tabbedPane.addTab("Raw", JBScrollPane(rawText))

        val buttonPanel = JPanel(FlowLayout(FlowLayout.RIGHT, 6, 2))
        val copyButton = JButton("Copy").apply {
            addActionListener {
                val selection = responseText.selectedText
                val text = if (selection.isNullOrEmpty()) responseText.text else selection
                Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
            }
        }
        val exportButton = JButton("Export").apply {
            addActionListener {
                val chooser = JFileChooser()
                if (chooser.showSaveDialog(component) == JFileChooser.APPROVE_OPTION) {
                    Files.writeString(chooser.selectedFile.toPath(), responseText.text)
                }
            }
        }
        buttonPanel.add(copyButton)
        buttonPanel.add(exportButton)

        component.add(infoPanel, BorderLayout.NORTH)
        component.add(tabbedPane, BorderLayout.CENTER)
        component.add(buttonPanel, BorderLayout.SOUTH)

        clear()
    }

    fun display(responseBody: String, status: String = "200", timeMs: Long = 0) {
        statusLabel.text = "Status: $status"
        timeLabel.text = "Time: ${timeMs}ms"
        sizeLabel.text = "Size: ${responseBody.length} bytes"

        val isReadOnly = ConnectionService.getInstance().activeProfile?.readOnly == true
        readOnlyBadge.isVisible = isReadOnly

        rawText.text = responseBody
        rawText.caretPosition = 0

        val formatted = try {
            val obj = mapper.readTree(responseBody)
            jsonTree.model = DefaultTreeModel(buildJsonTreeNode("response", obj))
            mapper.writerWithDefaultPrettyPrinter().writeValueAsString(obj)
        } catch (_: Exception) {
            jsonTree.model = DefaultTreeModel(DefaultMutableTreeNode("Non-JSON response"))
            responseBody
        }

        responseText.text = formatted
        responseText.caretPosition = 0
    }

    private fun buildJsonTreeNode(label: String, node: JsonNode): DefaultMutableTreeNode {
        return when {
            node.isObject -> {
                val treeNode = DefaultMutableTreeNode("$label {${node.size()}}")
                node.fields().forEachRemaining { (k, v) ->
                    treeNode.add(buildJsonTreeNode(k, v))
                }
                treeNode
            }
            node.isArray -> {
                val treeNode = DefaultMutableTreeNode("$label [${node.size()}]")
                node.forEachIndexed { idx, elem ->
                    treeNode.add(buildJsonTreeNode("[$idx]", elem))
                }
                treeNode
            }
            else -> DefaultMutableTreeNode("$label: ${node.asText()}")
        }
    }

    fun clear() {
        statusLabel.text = "Status: --"
        timeLabel.text = "Time: --"
        sizeLabel.text = "Size: --"
        responseText.text = ""
        rawText.text = ""
        jsonTree.model = DefaultTreeModel(DefaultMutableTreeNode("Response"))
        readOnlyBadge.isVisible = false
    }

    /** Refresh from LastResponseHolder or latest history entry. */
    fun refreshFromHolder() {
        val snap = LastResponseHolder.getDetails()
        if (snap.body.isNotEmpty()) {
            display(snap.body, snap.status, snap.durationMs)
            return
        }
        val latest = app.elastic.esplugin.core.QueryHistoryService.getInstance()
            .getAllHistory()
            .firstOrNull { !it.responseBody.isNullOrBlank() }
        if (latest != null) {
            display(latest.responseBody ?: "", latest.statusCode.toString(), 0L)
        }
    }
}
