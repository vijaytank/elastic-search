package app.elastic.esplugin.ui

import app.elastic.esplugin.core.ConnectionProfile
import app.elastic.esplugin.core.DocumentHit
import app.elastic.esplugin.service.DocumentService
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.ui.components.JBScrollPane
import javax.swing.*
import javax.swing.border.Border
import java.awt.*
import java.awt.event.*

/**
 * Panel for viewing and editing a single Elasticsearch document JSON.
 *
 * Features:
 * - JSON text area for the document source
 * - Save button with optimistic concurrency (if_seq_no / if_primary_term)
 * - Delete button with confirmation
 * - Read-only mode support (blocks write operations)
 */
class DocumentEditorPanel(
    private val project: Project,
    private val profile: ConnectionProfile
) : JPanel() {

    private val documentService = project.service<DocumentService>()

    private var currentHit: DocumentHit? = null

    // UI components
    private val jsonTextArea: JTextArea
    private val indexLabel: JLabel
    private val idLabel: JLabel
    private val versionLabel: JLabel
    private val seqNoLabel: JLabel
    private val primaryTermLabel: JLabel
    private val saveButton: JButton
    private val deleteButton: JButton
    private val readOnlyBadge: JLabel

    init {
        layout = BorderLayout(5, 5)
        border = BorderFactory.createEmptyBorder(5, 5, 5, 5)

        // Top info panel
        val infoPanel = JPanel(FlowLayout(FlowLayout.LEFT, 10, 5))
        indexLabel = JLabel("Index: --")
        idLabel = JLabel("ID: --")
        versionLabel = JLabel("Version: --")
        seqNoLabel = JLabel("SeqNo: --")
        primaryTermLabel = JLabel("PrimaryTerm: --")
        readOnlyBadge = JLabel("READ-ONLY")
        readOnlyBadge.foreground = Color.RED
        readOnlyBadge.font = Font(readOnlyBadge.font.fontName, Font.BOLD, 12)
        readOnlyBadge.isVisible = profile.readOnly

        infoPanel.add(indexLabel)
        infoPanel.add(idLabel)
        infoPanel.add(versionLabel)
        infoPanel.add(seqNoLabel)
        infoPanel.add(primaryTermLabel)
        infoPanel.add(Box.createHorizontalGlue())
        infoPanel.add(readOnlyBadge)
        add(infoPanel, BorderLayout.NORTH)

        // JSON text area
        jsonTextArea = JTextArea(20, 60)
        jsonTextArea.font = Font("Monospaced", Font.PLAIN, 12)
        jsonTextArea.isEditable = !profile.readOnly
        val scrollPane = JBScrollPane(jsonTextArea)
        add(scrollPane, BorderLayout.CENTER)

        // Button panel
        val buttonPanel = JPanel(FlowLayout(FlowLayout.RIGHT, 5, 5))

        saveButton = JButton("Save")
        saveButton.addActionListener { saveDocument() }
        saveButton.isEnabled = !profile.readOnly
        buttonPanel.add(saveButton)

        deleteButton = JButton("Delete")
        deleteButton.addActionListener { deleteDocument() }
        deleteButton.isEnabled = !profile.readOnly
        buttonPanel.add(deleteButton)

        add(buttonPanel, BorderLayout.SOUTH)

        clear()
    }

    /** Load a document hit for viewing/editing. */
    fun loadDocument(hit: DocumentHit) {
        currentHit = hit

        indexLabel.text = "Index: ${hit.index}"
        idLabel.text = "ID: ${hit.id}"
        versionLabel.text = "Version: ${hit.version ?: "?"}"
        seqNoLabel.text = "SeqNo: ${hit.seqNo ?: "?"}"
        primaryTermLabel.text = "PrimaryTerm: ${hit.primaryTerm ?: "?"}"
        readOnlyBadge.isVisible = profile.readOnly
        jsonTextArea.isEditable = !profile.readOnly
        saveButton.isEnabled = !profile.readOnly
        deleteButton.isEnabled = !profile.readOnly

        if (hit.source != null) {
            jsonTextArea.text = hit.sourcePretty
        } else {
            jsonTextArea.text = "null"
        }

        jsonTextArea.setCaretPosition(0)
    }

    /** Clear the editor. */
    fun clear() {
        currentHit = null
        indexLabel.text = "Index: --"
        idLabel.text = "ID: --"
        versionLabel.text = "Version: --"
        seqNoLabel.text = "SeqNo: --"
        primaryTermLabel.text = "PrimaryTerm: --"
        readOnlyBadge.isVisible = profile.readOnly
        jsonTextArea.isEditable = !profile.readOnly
        saveButton.isEnabled = false
        deleteButton.isEnabled = false
        jsonTextArea.text = ""
    }

    private fun saveDocument() {
        val hit = currentHit ?: return
        if (hit.seqNo == null || hit.primaryTerm == null) {
            Messages.showErrorDialog(
                project,
                "Cannot save: missing sequence number or primary term for optimistic concurrency.",
                "Save Failed"
            )
            return
        }

        val jsonText = jsonTextArea.text.trim()
        if (jsonText.isEmpty()) {
            Messages.showWarningDialog(project, "Document source cannot be empty", "Invalid Document")
            return
        }

        // Parse JSON to validate
        val mapper = com.fasterxml.jackson.databind.ObjectMapper()
        val sourceMap: Map<String, Any?>
        try {
            val tree = mapper.readTree(jsonText)
            sourceMap = mapper.convertValue(tree, object : com.fasterxml.jackson.core.type.TypeReference<Map<String, Any?>>() {}) as Map<String, Any?>
        } catch (e: Exception) {
            Messages.showErrorDialog(
                project,
                "Invalid JSON: ${e.message}",
                "Invalid Document"
            )
            return
        }

        // Run save in background
        com.intellij.openapi.progress.ProgressManager.getInstance().run(
            object : com.intellij.openapi.progress.Task.Backgroundable(project, "Saving document", false) {
                override fun run(indicator: com.intellij.openapi.progress.ProgressIndicator) {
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

                        javax.swing.SwingUtilities.invokeLater {
                            if (response.statusLine.statusCode in 200..299) {
                                Messages.showInfoMessage(
                                    "Document saved successfully.",
                                    "Save Complete"
                                )
                                // Refresh hit info
                                currentHit = documentService.getDocument(profile, hit.index, hit.id)
                                currentHit?.let { loadDocument(it) }
                            } else {
                                Messages.showErrorDialog(
                                    project,
                                    "Save failed: HTTP ${response.statusLine.statusCode}",
                                    "Save Failed"
                                )
                            }
                        }
                    } catch (e: Exception) {
                        javax.swing.SwingUtilities.invokeLater {
                            Messages.showErrorDialog(
                                project,
                                e.message ?: e::class.simpleName,
                                "Save Failed"
                            )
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
            "Are you sure you want to delete document '${hit.id}' from index '${hit.index}'?",
            "Confirm Delete",
            null
        )
        if (result != Messages.YES) return

        com.intellij.openapi.progress.ProgressManager.getInstance().run(
            object : com.intellij.openapi.progress.Task.Backgroundable(project, "Deleting document", false) {
                override fun run(indicator: com.intellij.openapi.progress.ProgressIndicator) {
                    try {
                        val response = documentService.deleteDocument(profile, hit.index, hit.id, indicator)

                        javax.swing.SwingUtilities.invokeLater {
                            if (response.statusLine.statusCode in 200..299) {
                                Messages.showInfoMessage(
                                    "Document deleted successfully.",
                                    "Delete Complete"
                                )
                                clear()
                            } else {
                                Messages.showErrorDialog(
                                    project,
                                    "Delete failed: HTTP ${response.statusLine.statusCode}",
                                    "Delete Failed"
                                )
                            }
                        }
                    } catch (e: Exception) {
                        javax.swing.SwingUtilities.invokeLater {
                            Messages.showErrorDialog(
                                project,
                                e.message ?: e::class.simpleName,
                                "Delete Failed"
                            )
                        }
                    }
                }
            }
        )
    }
}
