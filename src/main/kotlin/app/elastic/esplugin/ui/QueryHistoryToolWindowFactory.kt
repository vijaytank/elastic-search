package app.elastic.esplugin.ui

import app.elastic.esplugin.core.ConnectionProfile
import app.elastic.esplugin.core.ConnectionService
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.content.Content
import com.intellij.ui.content.ContentFactory
import com.intellij.util.ui.JBUI
import javax.swing.*
import java.awt.*
import java.awt.event.*

/**
 * Tool window factory for the Query History panel.
 *
 * Displays query history entries for the active connection, with search, rerun, copy, and clear.
 * Reacts to active connection changes.
 */
class QueryHistoryToolWindowFactory : ToolWindowFactory {

    private lateinit var project: Project
    private lateinit var content: Content
    private lateinit var holderPanel: JPanel

    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        this.project = project

        holderPanel = JPanel(BorderLayout())
        holderPanel.border = JBUI.Borders.empty(5)

        content = ContentFactory.getInstance().createContent(holderPanel, "Query History", false)
        toolWindow.contentManager.addContent(content)

        refreshContent()

        ConnectionService.getInstance().addActiveProfileListener {
            refreshContent()
        }
    }

    private fun refreshContent() {
        val profile: ConnectionProfile? = ConnectionService.getInstance().activeProfile

        val newPanel: JPanel = if (profile == null) {
            val panel = JPanel(BorderLayout())
            panel.border = javax.swing.BorderFactory.createEmptyBorder(10, 10, 10, 10)
            val label = JLabel("No active connection. Please select a connection from the Connections tool window.")
            label.horizontalAlignment = SwingConstants.CENTER
            panel.add(label, BorderLayout.CENTER)
            panel
        } else {
            QueryHistoryPanel(project, profile)
        }

        holderPanel.removeAll()
        holderPanel.add(newPanel, BorderLayout.CENTER)
        holderPanel.revalidate()
        holderPanel.repaint()
    }

    companion object {
        const val TOOL_WINDOW_ID = "Elasticsearch.QueryHistory"

        /** Show the query history tool window for a project. */
        fun show(project: Project) {
            val toolWindow = com.intellij.openapi.wm.ToolWindowManager.getInstance(project)
                .getToolWindow(TOOL_WINDOW_ID)
            toolWindow?.isAvailable = true
        }
    }
}
