package app.elastic.esplugin.editor

import app.elastic.esplugin.core.ConnectionService
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.ActionPlaces
import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.fileEditor.TextEditor
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.ui.EditorNotificationPanel
import com.intellij.ui.EditorNotificationProvider
import java.util.function.Function
import javax.swing.JComponent

/**
 * Adds a banner at the top of `.es` files with a Run button and active connection selector.
 */
class EsEditorNotificationProvider : EditorNotificationProvider {

    override fun collectNotificationData(
        project: Project,
        file: VirtualFile
    ): Function<in FileEditor, out JComponent?>? {
        if (file.extension != "es") return null

        return Function { fileEditor ->
            val profile = ConnectionService.getInstance().activeProfile
            val connText = if (profile != null) {
                val lock = if (profile.readOnly) " 🔒" else ""
                "Connection: ${profile.name} [${profile.environmentTag}]$lock"
            } else {
                "No active connection"
            }

            val panel = EditorNotificationPanel(fileEditor, EditorNotificationPanel.Status.Info)
            panel.text = connText
            panel.createActionLabel("Run Request (Ctrl+Enter)") {
                val textEditor = fileEditor as? TextEditor
                val action = ActionManager.getInstance().getAction("Elastic.RunRequest")
                if (textEditor != null && action != null) {
                    ActionManager.getInstance().tryToExecute(
                        action,
                        null,
                        textEditor.editor.component,
                        ActionPlaces.EDITOR_TOOLBAR,
                        true
                    )
                }
            }
            panel.createActionLabel("Select Connection") {
                val action = ActionManager.getInstance().getAction("Elastic.SelectConnection")
                if (action != null) {
                    ActionManager.getInstance().tryToExecute(
                        action,
                        null,
                        fileEditor.component,
                        ActionPlaces.EDITOR_TOOLBAR,
                        true
                    )
                }
            }
            panel
        }
    }
}
