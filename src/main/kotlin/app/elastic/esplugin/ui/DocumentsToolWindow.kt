package app.elastic.esplugin.ui

import app.elastic.esplugin.core.ConnectionProfile
import app.elastic.esplugin.core.ConnectionService
import app.elastic.esplugin.core.DocumentHit
import app.elastic.esplugin.service.DocumentService
import com.intellij.openapi.components.service
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.content.Content
import com.intellij.ui.content.ContentFactory
import com.intellij.util.ui.JBUI
import javax.swing.*
import java.awt.*
import java.awt.event.*
import java.io.File
import java.nio.file.Files

/**
 * Tool window for browsing, viewing, editing, and exporting Elasticsearch documents.
 *
 * Features:
 * - Document table with paging, sorting, and query_string filtering
 * - Document view/edit with optimistic concurrency
 * - Export results to JSON/CSV
 */
class DocumentsToolWindowFactory : ToolWindowFactory {

    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val profile = ConnectionService.getInstance().activeProfile
        if (profile == null) {
            // Show empty state prompting user to select a connection
            val panel = JPanel(BorderLayout())
            panel.border = JBUI.Borders.empty(10)
            val label = JLabel("No active connection. Please select a connection from the Connections tool window.")
            label.horizontalAlignment = SwingConstants.CENTER
            panel.add(label, BorderLayout.CENTER)

            val content = ContentFactory.getInstance().createContent(panel, "Documents", false)
            toolWindow.contentManager.addContent(content)
            return
        }

        val mainPanel = JPanel(BorderLayout(5, 5))
        mainPanel.border = JBUI.Borders.empty(5)

        val tablePanel = DocumentTablePanel(project, profile)
        val editorPanel = DocumentEditorPanel(project, profile)

        // Split pane: table on left, editor on right
        val splitPane = JSplitPane(JSplitPane.HORIZONTAL_SPLIT, tablePanel, editorPanel)
        splitPane.dividerLocation = 550
        splitPane.resizeWeight = 0.5

        // Toolbar with export buttons
        val toolbar = JPanel(FlowLayout(FlowLayout.LEFT, 5, 5))
        val exportJsonBtn = JButton("Export JSON")
        val exportCsvBtn = JButton("Export CSV")
        toolbar.add(exportJsonBtn)
        toolbar.add(exportCsvBtn)

        // Listen for table selection changes to load document into editor
        tablePanel.tableSelectionModel.addListSelectionListener { e ->
            if (e.valueIsAdjusting) return@addListSelectionListener
            val hit = tablePanel.getSelectedHit()
            if (hit != null) {
                editorPanel.loadDocument(hit)
            } else {
                editorPanel.clear()
            }
        }

        // Export JSON
        exportJsonBtn.addActionListener {
            val result = tablePanel.currentResult
            if (result == null || result.hits.isEmpty()) {
                Messages.showWarningDialog(project, "No results to export.", "Export")
                return@addActionListener
            }
            val chooser = JFileChooser()
            chooser.dialogTitle = "Export Documents to JSON"
            chooser.selectedFile = File("documents-export.json")
            if (chooser.showSaveDialog(mainPanel) == JFileChooser.APPROVE_OPTION) {
                val file = chooser.selectedFile
                ProgressManager.getInstance().run(
                    object : com.intellij.openapi.progress.Task.Backgroundable(project, "Exporting to JSON", false) {
                        override fun run(indicator: com.intellij.openapi.progress.ProgressIndicator) {
                            try {
                                val json = project.service<DocumentService>().exportToJson(result)
                                javax.swing.SwingUtilities.invokeLater {
                                    Files.write(file.toPath(), json.toByteArray())
                                    Messages.showInfoMessage(
                                        "Exported ${result.hits.size} documents to ${file.absolutePath}",
                                        "Export Complete"
                                    )
                                }
                            } catch (e: Exception) {
                                javax.swing.SwingUtilities.invokeLater {
                                    Messages.showErrorDialog(
                                        project,
                                        e.message ?: e::class.simpleName,
                                        "Export Failed"
                                    )
                                }
                            }
                        }
                    }
                )
            }
        }

        // Export CSV
        exportCsvBtn.addActionListener {
            val result = tablePanel.currentResult
            if (result == null || result.hits.isEmpty()) {
                Messages.showWarningDialog(project, "No results to export.", "Export")
                return@addActionListener
            }
            val chooser = JFileChooser()
            chooser.dialogTitle = "Export Documents to CSV"
            chooser.selectedFile = File("documents-export.csv")
            if (chooser.showSaveDialog(mainPanel) == JFileChooser.APPROVE_OPTION) {
                val file = chooser.selectedFile
                ProgressManager.getInstance().run(
                    object : com.intellij.openapi.progress.Task.Backgroundable(project, "Exporting to CSV", false) {
                        override fun run(indicator: com.intellij.openapi.progress.ProgressIndicator) {
                            try {
                                val csv = project.service<DocumentService>().exportToCsv(result)
                                javax.swing.SwingUtilities.invokeLater {
                                    Files.write(file.toPath(), csv.toByteArray())
                                    Messages.showInfoMessage(
                                        "Exported ${result.hits.size} documents to ${file.absolutePath}",
                                        "Export Complete"
                                    )
                                }
                            } catch (e: Exception) {
                                javax.swing.SwingUtilities.invokeLater {
                                    Messages.showErrorDialog(
                                        project,
                                        e.message ?: e::class.simpleName,
                                        "Export Failed"
                                    )
                                }
                            }
                        }
                    }
                )
            }
        }

        // Assemble layout
        val topPanel = JPanel(BorderLayout())
        topPanel.add(toolbar, BorderLayout.WEST)

        mainPanel.add(topPanel, BorderLayout.NORTH)
        mainPanel.add(splitPane, BorderLayout.CENTER)

        val content = ContentFactory.getInstance().createContent(mainPanel, "Documents", false)
        toolWindow.contentManager.addContent(content)
    }
}
