package app.elastic.esplugin.ui

import app.elastic.esplugin.core.ConnectionProfile
import app.elastic.esplugin.core.RequestExecutor
import app.elastic.esplugin.editor.ParsedRequest
import com.fasterxml.jackson.databind.ObjectMapper
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.ui.Messages
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.FlowLayout
import javax.swing.JButton
import javax.swing.JComboBox
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JTextField

/**
 * Dialog for viewing and editing Index Templates, Component Templates, ILM Policies, and Ingest Pipelines.
 */
@Suppress("MagicNumber")
class TemplatesAndPipelinesDialog(
    private val project: Project,
    private val profile: ConnectionProfile
) : DialogWrapper(project, true) {

    private val typeCombo = JComboBox(
        arrayOf(
            "Index Templates (/_index_template)",
            "Component Templates (/_component_template)",
            "ILM Policies (/_ilm/policy)",
            "Ingest Pipelines (/_ingest/pipeline)"
        )
    )
    private val nameField = JTextField(18)
    private val jsonArea = JBTextArea().apply {
        lineWrap = true
    }
    private val executor = RequestExecutor()
    private val mapper = ObjectMapper()

    init {
        title = "Templates, ILM & Ingest Pipelines"
        init()
        loadSelected()
    }

    override fun createCenterPanel(): JComponent {
        val root = JPanel(BorderLayout(6, 6))
        root.preferredSize = Dimension(640, 480)

        val topBar = JPanel(FlowLayout(FlowLayout.LEFT, 6, 2))
        val loadBtn = JButton("Load")
        val saveBtn = JButton("Save (PUT)").apply { isEnabled = !profile.readOnly }
        val deleteBtn = JButton("Delete").apply { isEnabled = !profile.readOnly }

        topBar.add(typeCombo)
        topBar.add(JLabel("Name:"))
        topBar.add(nameField)
        topBar.add(loadBtn)
        topBar.add(saveBtn)
        topBar.add(deleteBtn)

        loadBtn.addActionListener { loadSelected() }
        saveBtn.addActionListener { saveSelected() }
        deleteBtn.addActionListener { deleteSelected() }

        root.add(topBar, BorderLayout.NORTH)
        root.add(JBScrollPane(jsonArea), BorderLayout.CENTER)
        return root
    }

    private fun baseEndpoint(): String = when (typeCombo.selectedIndex) {
        0 -> "/_index_template"
        1 -> "/_component_template"
        2 -> "/_ilm/policy"
        else -> "/_ingest/pipeline"
    }

    private fun loadSelected() {
        val name = nameField.text.trim()
        val path = if (name.isEmpty()) baseEndpoint() else "${baseEndpoint()}/$name"
        ProgressManager.getInstance().run(
            object : Task.Backgroundable(project, "Loading $path", true) {
                override fun run(indicator: ProgressIndicator) {
                    val res = executor.execute(profile, ParsedRequest("GET", path), indicator = indicator)
                    val formatted = runCatching {
                        mapper.writerWithDefaultPrettyPrinter().writeValueAsString(mapper.readTree(res.body))
                    }.getOrElse { res.body.ifEmpty { res.error ?: "" } }
                    ApplicationManager.getApplication().invokeLater {
                        jsonArea.text = formatted
                    }
                }
            }
        )
    }

    private fun saveSelected() {
        val name = nameField.text.trim()
        if (name.isEmpty()) {
            Messages.showWarningDialog(project, "Enter a resource name to save.", "Save")
            return
        }
        val path = "${baseEndpoint()}/$name"
        val body = jsonArea.text
        ProgressManager.getInstance().run(
            object : Task.Backgroundable(project, "Saving $path", true) {
                override fun run(indicator: ProgressIndicator) {
                    val res = executor.execute(
                        profile,
                        ParsedRequest("PUT", path, rawBody = body),
                        indicator = indicator
                    )
                    ApplicationManager.getApplication().invokeLater {
                        if (res.isSuccess) {
                            Messages.showInfoMessage(project, "Saved $path", "Success")
                        } else {
                            Messages.showErrorDialog(project, res.error ?: res.body, "Save Failed")
                        }
                    }
                }
            }
        )
    }

    private fun deleteSelected() {
        val name = nameField.text.trim()
        if (name.isEmpty()) {
            Messages.showWarningDialog(project, "Enter a resource name to delete.", "Delete")
            return
        }
        val path = "${baseEndpoint()}/$name"
        val confirm = Messages.showYesNoDialog(
            project, "Delete $path?", "Confirm Delete", Messages.getWarningIcon()
        )
        if (confirm != Messages.YES) {
            return
        }
        ProgressManager.getInstance().run(
            object : Task.Backgroundable(project, "Deleting $path", true) {
                override fun run(indicator: ProgressIndicator) {
                    val res = executor.execute(profile, ParsedRequest("DELETE", path), indicator = indicator)
                    ApplicationManager.getApplication().invokeLater {
                        if (res.isSuccess) {
                            jsonArea.text = ""
                            Messages.showInfoMessage(project, "Deleted $path", "Success")
                        } else {
                            Messages.showErrorDialog(project, res.error ?: res.body, "Delete Failed")
                        }
                    }
                }
            }
        )
    }
}
