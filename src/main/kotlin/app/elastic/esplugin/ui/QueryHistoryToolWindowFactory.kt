package app.elastic.esplugin.ui

import app.elastic.esplugin.core.ConnectionService
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.ui.content.ContentFactory
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.SwingConstants

/**
 * Tool window factory for the Query History panel.
 */
@Suppress("MagicNumber")
class QueryHistoryToolWindowFactory : ToolWindowFactory {

    private lateinit var project: Project
    private lateinit var holderPanel: JPanel

    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        this.project = project

        holderPanel = JPanel(BorderLayout())
        holderPanel.border = JBUI.Borders.empty(4)

        val content = ContentFactory.getInstance().createContent(holderPanel, "Query History", false)
        toolWindow.contentManager.addContent(content)

        refreshContent()

        val listener: () -> Unit = {
            ApplicationManager.getApplication().invokeLater { refreshContent() }
        }
        ConnectionService.getInstance().addActiveProfileListener(listener)
        Disposer.register(content) {
            ConnectionService.getInstance().removeActiveProfileListener(listener)
        }
    }

    private fun refreshContent() {
        val profile = ConnectionService.getInstance().activeProfile

        val newPanel: JPanel = if (profile == null) {
            JPanel(BorderLayout()).apply {
                border = JBUI.Borders.empty(10)
                add(
                    JLabel(
                        "No active connection. Select a connection in the Connections tool window.",
                        SwingConstants.CENTER
                    ),
                    BorderLayout.CENTER
                )
            }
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
            val toolWindow = ToolWindowManager.getInstance(project).getToolWindow(TOOL_WINDOW_ID)
            toolWindow?.show(null)
        }
    }
}
