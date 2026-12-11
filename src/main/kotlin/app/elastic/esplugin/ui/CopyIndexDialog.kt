package app.elastic.esplugin.ui

import app.elastic.esplugin.core.ConnectionProfile
import app.elastic.esplugin.service.IndexOperationsService
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.ui.Messages
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.util.ui.FormBuilder
import java.awt.Dimension
import javax.swing.JComponent
import javax.swing.JTextField

/**
 * Dialog for copying (reindexing) an index to a new or existing destination index.
 */
@Suppress("MagicNumber", "TooGenericExceptionCaught")
class CopyIndexDialog(
    private val project: Project,
    private val profile: ConnectionProfile,
    sourceIndex: String = "",
    private val onSuccess: () -> Unit = {}
) : DialogWrapper(project, true) {

    private val sourceField = JTextField(sourceIndex)
    private val destField = JTextField(if (sourceIndex.isNotEmpty()) "${sourceIndex}_copy" else "")
    private val queryArea = JBTextArea(4, 36)
    private val scriptArea = JBTextArea(4, 36)

    init {
        title = "Copy / Reindex"
        init()
    }

    override fun createCenterPanel(): JComponent {
        val panel = FormBuilder()
            .addLabeledComponent("Source index:", sourceField)
            .addLabeledComponent("Destination index:", destField)
            .addLabeledComponent("Optional query JSON:", JBScrollPane(queryArea))
            .addLabeledComponent("Optional script JSON:", JBScrollPane(scriptArea))
            .panel
        panel.preferredSize = Dimension(460, 320)
        return panel
    }

    override fun doOKAction() {
        val src = sourceField.text.trim()
        val dst = destField.text.trim()
        if (src.isEmpty() || dst.isEmpty()) {
            Messages.showWarningDialog(project, "Source and destination index are required.", "Copy Index")
            return
        }
        val query = queryArea.text.trim().takeIf { it.isNotEmpty() }
        val script = scriptArea.text.trim().takeIf { it.isNotEmpty() }

        ProgressManager.getInstance().run(
            object : Task.Backgroundable(project, "Reindexing '$src' -> '$dst'", true) {
                override fun run(indicator: ProgressIndicator) {
                    try {
                        val res = IndexOperationsService().reindex(profile, src, dst, query, script, indicator)
                        ApplicationManager.getApplication().invokeLater {
                            if (res.isSuccess) {
                                Messages.showInfoMessage(project, "Reindex completed: $src -> $dst", "Copy Index")
                                onSuccess()
                            } else {
                                Messages.showErrorDialog(project, res.error ?: res.body, "Copy Index Failed")
                            }
                        }
                    } catch (ex: Exception) {
                        ApplicationManager.getApplication().invokeLater {
                            Messages.showErrorDialog(project, ex.message ?: "Reindex failed", "Copy Index Error")
                        }
                    }
                }
            }
        )
        super.doOKAction()
    }
}
