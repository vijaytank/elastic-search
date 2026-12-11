package app.elastic.esplugin.editor

import app.elastic.esplugin.core.ConnectionService
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.ui.content.Content
import javax.swing.*
import java.awt.*
import java.awt.Color

/**
 * Holds the last response data for the response viewer tool window.
 */
object LastResponseHolder {
    private var responseBody: String = ""
    private var requestLine: String = ""

    fun set(body: String, requestLine: String) {
        this.responseBody = body
        this.requestLine = requestLine
    }

    fun get(): Pair<String, String> = Pair(responseBody, requestLine)
}

/**
 * Tool window factory for the Elasticsearch response viewer.
 *
 * Displays response body, status, headers, and timing for executed requests.
 */
class ResponseViewerToolWindowFactory : ToolWindowFactory {

    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val panel = ResponseViewerPanel(project)
        val content = com.intellij.ui.content.ContentFactory.getInstance().createContent(
            panel.component, "Response", false
        )
        toolWindow.contentManager.addContent(content)
    }

    companion object {
        const val TOOL_WINDOW_ID = "Elasticsearch.ResponseViewer"

        /** Show the response viewer tool window for a project. */
        fun show(project: Project) {
            val toolWindow = ToolWindowManager.getInstance(project)
                .getToolWindow(TOOL_WINDOW_ID)
            toolWindow?.isAvailable = true
        }
    }
}

/**
 * Panel for displaying Elasticsearch response data.
 */
class ResponseViewerPanel(private val project: Project) {

    val component: JPanel = JPanel(BorderLayout())

    private val responseText = JTextArea()
    private val statusLabel = JLabel("Status: --")
    private val timeLabel = JLabel("Time: --")
    private val sizeLabel = JLabel("Size: --")
    private val readOnlyBadge = JLabel("READ-ONLY")

    init {
        readOnlyBadge.foreground = Color.RED
        readOnlyBadge.font = Font(readOnlyBadge.font.fontName, Font.BOLD, 12)
        readOnlyBadge.isVisible = false

        component.border = javax.swing.BorderFactory.createEmptyBorder(10, 10, 10, 10)

        // Top info panel
        val infoPanel = JPanel(FlowLayout(FlowLayout.LEFT))
        infoPanel.add(statusLabel)
        infoPanel.add(Box.createHorizontalStrut(20))
        infoPanel.add(timeLabel)
        infoPanel.add(Box.createHorizontalStrut(20))
        infoPanel.add(sizeLabel)
        infoPanel.add(Box.createHorizontalGlue())
        infoPanel.add(readOnlyBadge)

        // Response text area
        responseText.isEditable = false
        responseText.font = java.awt.Font("Monospaced", java.awt.Font.PLAIN, 12)
        val scrollPane = JScrollPane(responseText)
        scrollPane.preferredSize = Dimension(600, 400)

        // Bottom buttons
        val buttonPanel = JPanel(FlowLayout(FlowLayout.RIGHT))
        val copyButton = JButton("Copy")
        copyButton.addActionListener {
            val selection = responseText.selectedText
            val text = if (selection.isNullOrEmpty()) responseText.text else selection
            java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(
                java.awt.datatransfer.StringSelection(text), null
            )
        }
        val exportButton = JButton("Export")
        exportButton.addActionListener {
            val chooser = javax.swing.JFileChooser()
            if (chooser.showSaveDialog(component) == javax.swing.JFileChooser.APPROVE_OPTION) {
                val file = chooser.selectedFile
                java.nio.file.Files.writeString(file.toPath(), responseText.text)
            }
        }
        buttonPanel.add(copyButton)
        buttonPanel.add(exportButton)

        component.add(infoPanel, BorderLayout.NORTH)
        component.add(scrollPane, BorderLayout.CENTER)
        component.add(buttonPanel, BorderLayout.SOUTH)

        clear()
    }

    fun display(responseBody: String, status: String = "200", timeMs: Long = 0) {
        statusLabel.text = "Status: $status"
        timeLabel.text = "Time: ${timeMs}ms"
        sizeLabel.text = "Size: ${responseBody.length} bytes"

        // Show read-only badge if active connection is read-only
        val isReadOnly = ConnectionService.getInstance().activeProfile?.readOnly == true
        readOnlyBadge.isVisible = isReadOnly

        // Try to pretty-print JSON
        val formatted = try {
            val mapper = com.fasterxml.jackson.databind.ObjectMapper()
            val obj = mapper.readTree(responseBody)
            mapper.writerWithDefaultPrettyPrinter().writeValueAsString(obj)
        } catch (e: Exception) {
            responseBody
        }

        responseText.text = formatted
        responseText.setCaretPosition(0)
    }

    fun clear() {
        statusLabel.text = "Status: --"
        timeLabel.text = "Time: --"
        sizeLabel.text = "Size: --"
        responseText.text = ""
        readOnlyBadge.isVisible = false
    }

    /** Refresh from LastResponseHolder (call when tool window becomes visible). */
    fun refreshFromHolder() {
        val (body, requestLine) = LastResponseHolder.get()
        if (body.isNotEmpty()) {
            display(body)
        }
    }
}
