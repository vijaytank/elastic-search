package app.elastic.esplugin.ui

import app.elastic.esplugin.service.IndexOperationsService
import app.elastic.esplugin.core.ConnectionProfile
import app.elastic.esplugin.core.RequestResult
import com.intellij.openapi.project.Project
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.ui.ValidationInfo
import com.intellij.openapi.application.ApplicationManager
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.FormBuilder
import com.intellij.util.ui.JBUI
import javax.swing.*
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener
import java.awt.*
import java.awt.event.*

/**
 * Dialog for creating an index with settings and mappings.
 */
class CreateIndexDialog(
    private val project: Project,
    private val profile: ConnectionProfile,
    private val onCreated: (String) -> Unit
) : DialogWrapper(project, true) {

    private val indexNameField = JTextField()
    private val settingsArea = JTextArea(15, 50)
    private val mappingsArea = JTextArea(15, 50)
    private val indexOps = IndexOperationsService()

    init {
        title = "Create Index"
        indexNameField.text = "my-index"
        settingsArea.text = """{
  "number_of_shards": 1,
  "number_of_replicas": 1
}""".trimIndent()
        mappingsArea.text = """{
  "properties": {
    "title": { "type": "text" },
    "content": { "type": "text" },
    "status": { "type": "keyword" },
    "created_at": { "type": "date" }
  }
}""".trimIndent()

        init()
    }

    override fun createCenterPanel(): JComponent {
        val builder = FormBuilder()

        builder.addLabeledComponent("Index Name:", indexNameField, 1, true)

        settingsArea.font = Font("Monospaced", Font.PLAIN, 12)
        val settingsScroll = JBScrollPane(settingsArea)
        settingsScroll.preferredSize = Dimension(500, 200)
        builder.addLabeledComponent("Settings (JSON):", settingsScroll, 15, true)

        mappingsArea.font = Font("Monospaced", Font.PLAIN, 12)
        val mappingsScroll = JBScrollPane(mappingsArea)
        mappingsScroll.preferredSize = Dimension(500, 200)
        builder.addLabeledComponent("Mappings (JSON):", mappingsScroll, 15, true)

        return builder.panel
    }

    override fun doValidate(): ValidationInfo? {
        val name = indexNameField.text.trim()
        if (name.isEmpty()) {
            return ValidationInfo("Index name is required", indexNameField)
        }

        // Validate JSON
        if (!validateJson(settingsArea.text, "Settings")) {
            return ValidationInfo("Invalid Settings JSON", settingsArea)
        }
        if (!validateJson(mappingsArea.text, "Mappings")) {
            return ValidationInfo("Invalid Mappings JSON", mappingsArea)
        }

        return null
    }

    private fun validateJson(text: String, label: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return true
        try {
            com.fasterxml.jackson.databind.ObjectMapper().readTree(trimmed)
            return true
        } catch (e: Exception) {
            return false
        }
    }

    override fun doOKAction() {
        val name = indexNameField.text.trim()
        val settings = settingsArea.text.trim().takeIf { it.isNotEmpty() }
        val mappings = mappingsArea.text.trim().takeIf { it.isNotEmpty() }

        ProgressManager.getInstance().run(
            object : Task.Backgroundable(project, "Creating index $name", false) {
                override fun run(indicator: ProgressIndicator) {
                    val result = indexOps.createIndex(profile, name, settings, mappings, indicator)
                    ApplicationManager.getApplication().invokeLater {
                        if (result.isSuccess) {
                            onCreated(name)
                            close(OK_EXIT_CODE)
                        } else {
                            setErrorText("Failed to create index: ${result.error ?: "HTTP ${result.statusCode}"}")
                        }
                    }
                }
            }
        )
    }
}
