package app.elastic.esplugin.ui

import app.elastic.esplugin.core.ConnectionProfile
import app.elastic.esplugin.core.DocumentHit
import app.elastic.esplugin.service.DocumentService
import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Font
import java.util.UUID
import javax.swing.Box
import javax.swing.JButton
import javax.swing.JLabel
import javax.swing.JPanel

/**
 * Panel for viewing, creating, and editing a single Elasticsearch document JSON.
 */
@Suppress("MagicNumber")
class DocumentEditorPanel(
    private val project: Project,
    private val profile: ConnectionProfile,
    private val onDocumentChanged: (() -> Unit)? = null
) : JPanel() {

    private val documentService: DocumentService
        get() = DocumentService.getInstance()
    private val mapper = ObjectMapper()

    private var currentHit: DocumentHit? = null
    private var createModeIndex: String? = null

    private val jsonTextArea: JBTextArea
    private val indexLabel: JLabel
    private val idField: JBTextField
    private val versionLabel: JLabel
    private val seqNoLabel: JLabel
    private val primaryTermLabel: JLabel
    private val saveButton: JButton
    private val deleteButton: JButton
    private val readOnlyBadge: JLabel

    init {
        layout = BorderLayout(4, 4)
        border = JBUI.Borders.empty(4)
        minimumSize = Dimension(220, 150)

        val infoPanel = JPanel(FlowLayout(FlowLayout.LEFT, 8, 2))
        indexLabel = JLabel("Index: --")
        idField = JBTextField(14).apply {
            isEditable = false
            emptyText.text = "ID"
        }
        versionLabel = JLabel("Ver: --")
        seqNoLabel = JLabel("Seq: --")
        primaryTermLabel = JLabel("Term: --")
        readOnlyBadge = JLabel("READ-ONLY").apply {
            foreground = JBColor(Color(180, 0, 0), Color(230, 100, 100))
            font = font.deriveFont(Font.BOLD, 12f)
            isVisible = profile.readOnly
        }

        infoPanel.add(indexLabel)
        infoPanel.add(JLabel("ID:"))
        infoPanel.add(idField)
        infoPanel.add(versionLabel)
        infoPanel.add(seqNoLabel)
        infoPanel.add(primaryTermLabel)
        infoPanel.add(Box.createHorizontalGlue())
        infoPanel.add(readOnlyBadge)
        add(infoPanel, BorderLayout.NORTH)

        jsonTextArea = JBTextArea().apply {
            font = Font(Font.MONOSPACED, Font.PLAIN, 12)
            isEditable = !profile.readOnly
            emptyText.text = "Select a document from the table to view or edit JSON"
        }
        add(JBScrollPane(jsonTextArea), BorderLayout.CENTER)

        val buttonPanel = JPanel(FlowLayout(FlowLayout.RIGHT, 6, 2))
        saveButton = JButton("Save").apply {
            addActionListener { saveDocument() }
            isEnabled = false
        }
        deleteButton = JButton("Delete").apply {
            addActionListener { deleteDocument() }
            isEnabled = false
        }
        buttonPanel.add(saveButton)
        buttonPanel.add(deleteButton)
        add(buttonPanel, BorderLayout.SOUTH)

        clear()
    }

    /** Switch editor into "New Document" mode for the given index. */
    fun startNewDocument(index: String) {
        if (profile.readOnly) return
        currentHit = null
        createModeIndex = index
        indexLabel.text = "Index: $index"
        idField.text = UUID.randomUUID().toString()
        idField.isEditable = true
        versionLabel.text = "Ver: new"
        seqNoLabel.text = "Seq: --"
        primaryTermLabel.text = "Term: --"
        jsonTextArea.isEditable = true
        jsonTextArea.text = "{\n  \n}"
        jsonTextArea.caretPosition = 4
        saveButton.isEnabled = true
        deleteButton.isEnabled = false
    }

    /** Load a document hit for viewing/editing. */
    fun loadDocument(hit: DocumentHit) {
        currentHit = hit
        createModeIndex = null

        indexLabel.text = "Index: ${hit.index}"
        idField.text = hit.id
        idField.isEditable = false
        versionLabel.text = "Ver: ${hit.version ?: "?"}"
        seqNoLabel.text = "Seq: ${hit.seqNo ?: "?"}"
        primaryTermLabel.text = "Term: ${hit.primaryTerm ?: "?"}"
        readOnlyBadge.isVisible = profile.readOnly
        jsonTextArea.isEditable = !profile.readOnly
        saveButton.isEnabled = !profile.readOnly
        deleteButton.isEnabled = !profile.readOnly

        jsonTextArea.text = if (hit.source != null) hit.sourcePretty else "null"
        jsonTextArea.caretPosition = 0
    }

    /** Clear the editor. */
    fun clear() {
        currentHit = null
        createModeIndex = null
        indexLabel.text = "Index: --"
        idField.text = ""
        idField.isEditable = false
        versionLabel.text = "Ver: --"
        seqNoLabel.text = "Seq: --"
        primaryTermLabel.text = "Term: --"
        readOnlyBadge.isVisible = profile.readOnly
        jsonTextArea.isEditable = !profile.readOnly
        saveButton.isEnabled = false
        deleteButton.isEnabled = false
        jsonTextArea.text = ""
    }

    private fun saveDocument() {
        val sourceMap = parseSourceMap() ?: return
        val newIdx = createModeIndex
        if (newIdx != null) {
            val newId = idField.text.trim()
            if (newId.isEmpty()) {
                Messages.showWarningDialog(project, "Document ID is required.", "Missing ID")
                return
            }
            createDocumentAsync(newIdx, newId, sourceMap)
            return
        }

        val hit = currentHit ?: return
        if (hit.seqNo == null || hit.primaryTerm == null) {
            Messages.showErrorDialog(
                project,
                "Cannot save: missing sequence number or primary term for optimistic concurrency.",
                "Save Failed"
            )
            return
        }
        updateDocumentAsync(hit, sourceMap)
    }

    private fun parseSourceMap(): Map<String, Any?>? {
        val jsonText = jsonTextArea.text.trim()
        if (jsonText.isEmpty()) {
            Messages.showWarningDialog(project, "Document source cannot be empty.", "Invalid Document")
            return null
        }
        return try {
            val tree = mapper.readTree(jsonText)
            mapper.convertValue(tree, object : TypeReference<Map<String, Any?>>() {})
        } catch (e: Exception) {
            Messages.showErrorDialog(project, "Invalid JSON: ${e.message}", "Invalid Document")
            null
        }
    }

    private fun createDocumentAsync(index: String, id: String, sourceMap: Map<String, Any?>) {
        ProgressManager.getInstance().run(
            object : Task.Backgroundable(project, "Creating document", false) {
                override fun run(indicator: ProgressIndicator) {
                    try {
                        val response = documentService.createDocument(profile, index, id, sourceMap, indicator)
                        val refreshed = if (response.statusLine.statusCode in 200..299) {
                            documentService.getDocument(profile, index, id, indicator)
                        } else null
                        ApplicationManager.getApplication().invokeLater {
                            if (response.statusLine.statusCode in 200..299) {
                                Messages.showInfoMessage(project, "Document created.", "Create Complete")
                                refreshed?.let { loadDocument(it) }
                                onDocumentChanged?.invoke()
                            } else {
                                Messages.showErrorDialog(
                                    project,
                                    "Create failed: HTTP ${response.statusLine.statusCode}",
                                    "Create Failed"
                                )
                            }
                        }
                    } catch (e: Exception) {
                        ApplicationManager.getApplication().invokeLater {
                            Messages.showErrorDialog(project, e.message ?: "Create failed", "Create Failed")
                        }
                    }
                }
            }
        )
    }

    private fun updateDocumentAsync(hit: DocumentHit, sourceMap: Map<String, Any?>) {
        ProgressManager.getInstance().run(
            object : Task.Backgroundable(project, "Saving document", false) {
                override fun run(indicator: ProgressIndicator) {
                    try {
                        val response = documentService.updateDocument(
                            profile = profile,
                            index = hit.index,
                            id = hit.id,
                            source = sourceMap,
                            ifSeqNo = hit.seqNo!!,
                            ifPrimaryTerm = hit.primaryTerm!!,
                            indicator = indicator
                        )
                        val refreshed = if (response.statusLine.statusCode in 200..299) {
                            documentService.getDocument(profile, hit.index, hit.id, indicator)
                        } else null
                        ApplicationManager.getApplication().invokeLater {
                            if (response.statusLine.statusCode in 200..299) {
                                Messages.showInfoMessage(project, "Document saved.", "Save Complete")
                                refreshed?.let { loadDocument(it) }
                                onDocumentChanged?.invoke()
                            } else {
                                Messages.showErrorDialog(
                                    project,
                                    "Save failed: HTTP ${response.statusLine.statusCode}",
                                    "Save Failed"
                                )
                            }
                        }
                    } catch (e: Exception) {
                        ApplicationManager.getApplication().invokeLater {
                            Messages.showErrorDialog(project, e.message ?: "Save failed", "Save Failed")
                        }
                    }
                }
            }
        )
    }

    private fun deleteDocument() {
        val hit = currentHit ?: return
        val result = Messages.showYesNoDialog(
            project,
            "Delete document '${hit.id}' from index '${hit.index}'?",
            "Confirm Delete",
            Messages.getWarningIcon()
        )
        if (result != Messages.YES) return

        ProgressManager.getInstance().run(
            object : Task.Backgroundable(project, "Deleting document", false) {
                override fun run(indicator: ProgressIndicator) {
                    try {
                        val response = documentService.deleteDocument(profile, hit.index, hit.id, indicator)
                        ApplicationManager.getApplication().invokeLater {
                            if (response.statusLine.statusCode in 200..299) {
                                Messages.showInfoMessage(project, "Document deleted.", "Delete Complete")
                                clear()
                                onDocumentChanged?.invoke()
                            } else {
                                Messages.showErrorDialog(
                                    project,
                                    "Delete failed: HTTP ${response.statusLine.statusCode}",
                                    "Delete Failed"
                                )
                            }
                        }
                    } catch (e: Exception) {
                        ApplicationManager.getApplication().invokeLater {
                            Messages.showErrorDialog(project, e.message ?: "Delete failed", "Delete Failed")
                        }
                    }
                }
            }
        )
    }
}
