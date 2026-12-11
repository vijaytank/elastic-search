package app.elastic.esplugin.ui

import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.components.JBTabbedPane
import com.intellij.ui.content.ContentFactory

/**
 * Tool window for Saved Queries / Favorites, `{{var}}` Environments, and ES|QL / SQL Console.
 */
class SavedQueriesToolWindowFactory : ToolWindowFactory {

    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val tabs = JBTabbedPane().apply {
            addTab("Saved Queries & Favorites", SavedQueriesPanel(project))
            addTab("ES|QL / SQL Console", TabularQueryPanel(project))
        }
        val content = ContentFactory.getInstance().createContent(tabs, "Queries", false)
        toolWindow.contentManager.addContent(content)
    }
}
