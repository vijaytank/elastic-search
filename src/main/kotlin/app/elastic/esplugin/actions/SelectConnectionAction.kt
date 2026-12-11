package app.elastic.esplugin.actions

import app.elastic.esplugin.core.ConnectionProfile
import app.elastic.esplugin.core.ConnectionService
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import javax.swing.*
import javax.swing.DefaultListCellRenderer

/**
 * Action to select the default connection for the current project.
 *
 * Shows a dialog listing all configured connections and lets the user pick one.
 */
class SelectConnectionAction : AnAction("Select Connection") {

    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val connectionService = project.service<ConnectionService>()
        val profiles = connectionService.profiles

        if (profiles.isEmpty()) {
            com.intellij.openapi.ui.Messages.showInfoMessage(
                project,
                "No connections configured. Add one in the Elasticsearch Client tool window.",
                "Select Connection"
            )
            return
        }

        val dialog = ConnectionSelectorDialog(project, profiles)
        if (dialog.showAndGet()) {
            val selected = dialog.selectedProfile
            if (selected != null) {
                connectionService.addOrUpdateProfile(selected)
                com.intellij.openapi.ui.Messages.showInfoMessage(
                    project,
                    "Connection '${selected.name}' selected as default.",
                    "Select Connection"
                )
            }
        }
    }

    override fun update(e: AnActionEvent) {
        e.presentation.isEnabled = e.project != null
    }

    companion object {
        const val ACTION_ID = "Elastic.SelectConnection"
    }
}

/**
 * Dialog for selecting a connection from a list.
 */
private class ConnectionSelectorDialog(
    project: Project,
    private val profiles: List<ConnectionProfile>
) : DialogWrapper(project) {

    var selectedProfile: ConnectionProfile? = null
    private val comboBox = JComboBox<ConnectionProfile>(profiles.toTypedArray())

    init {
        title = "Select Connection"
        // Renderer to show profile names instead of object references
        comboBox.renderer = object : DefaultListCellRenderer() {
            override fun getListCellRendererComponent(
                list: JList<*>,
                value: Any?,
                index: Int,
                isSelected: Boolean,
                cellHasFocus: Boolean
            ): java.awt.Component {
                val component = super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus)
                if (component is javax.swing.JLabel) {
                    val profile = value as? ConnectionProfile
                    component.text = profile?.name ?: value?.toString() ?: ""
                }
                return component
            }
        }
        init()
    }

    override fun createCenterPanel(): JComponent {
        val panel = javax.swing.JPanel(java.awt.BorderLayout())
        panel.add(javax.swing.JLabel("Connection:"), java.awt.BorderLayout.NORTH)
        panel.add(comboBox, java.awt.BorderLayout.SOUTH)
        return panel
    }

    override fun doOKAction() {
        selectedProfile = comboBox.selectedItem as? ConnectionProfile
        super.doOKAction()
    }

    companion object {
        const val DIALOG_TITLE = "Select Connection"
    }
}
