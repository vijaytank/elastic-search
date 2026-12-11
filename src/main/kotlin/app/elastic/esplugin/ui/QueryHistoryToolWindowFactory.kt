package app.elastic.esplugin.ui

import app.elastic.esplugin.core.ConnectionProfile
import app.elastic.esplugin.core.ConnectionService
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.content.Content
import com.intellij.ui.content.ContentFactory

/**
 * Tool window factory for the Query History panel.
 *
 * Displays query history entries for the active connection, with search, rerun, copy, and clear.
 */
class QueryHistoryToolWindowFactory : ToolWindowFactory {

    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val profile: ConnectionProfile? = ConnectionService.getInstance().activeProfile

        val panel = if (profile != null) {
            QueryHistoryPanel(project, profile)
        } else {
            // Empty state prompting user to select a connection
            val emptyPanel = javax.swing.JPanel(java.awt.BorderLayout())
            emptyPanel.border = javax.swing.BorderFactory.createEmptyBorder(10, 10, 10, 10)
            val label = javax.swing.JLabel("No active connection. Please select a connection from the Connections tool window.")
            label.horizontalAlignment = javax.swing.SwingConstants.CENTER
            emptyPanel.add(label, java.awt.BorderLayout.CENTER)
            emptyPanel
        }

        val content: Content = ContentFactory.getInstance().createContent(panel, "Query History", false)
        toolWindow.contentManager.addContent(content)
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
