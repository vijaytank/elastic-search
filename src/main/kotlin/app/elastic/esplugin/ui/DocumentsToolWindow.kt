package app.elastic.esplugin.ui

import app.elastic.esplugin.core.ConnectionProfile
import app.elastic.esplugin.core.ConnectionService
import app.elastic.esplugin.service.BulkDataService
import app.elastic.esplugin.service.DataFormat
import app.elastic.esplugin.service.DocumentService
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.JBSplitter
import com.intellij.ui.content.ContentFactory
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.FlowLayout
import java.io.File
import java.nio.file.Files
import javax.swing.JButton
import javax.swing.JFileChooser
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.SwingConstants

/**
 * Tool window for browsing, viewing, editing, and exporting Elasticsearch documents.
 */
@Suppress("MagicNumber", "TooGenericExceptionCaught")
class DocumentsToolWindowFactory : ToolWindowFactory {

    private lateinit var project: Project
    private lateinit var holderPanel: JPanel

    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        this.project = project

        holderPanel = JPanel(BorderLayout())
        holderPanel.border = JBUI.Borders.empty(4)

        val content = ContentFactory.getInstance().createContent(holderPanel, "Documents", false)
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
            buildContent(profile)
        }

        holderPanel.removeAll()
        holderPanel.add(newPanel, BorderLayout.CENTER)
        holderPanel.revalidate()
        holderPanel.repaint()
    }

    private fun buildContent(profile: ConnectionProfile): JPanel {
        val mainPanel = JPanel(BorderLayout(4, 4))
        mainPanel.border = JBUI.Borders.empty(4)

        val tablePanel = DocumentTablePanel(project, profile)
        val editorPanel = DocumentEditorPanel(project, profile) {
            tablePanel.refresh()
        }
        mainPanel.putClientProperty("DocumentTablePanel", tablePanel)

        val splitter = JBSplitter(false, 0.52f).apply {
            setAndLoadSplitterProportionKey("Elasticsearch.Documents.Splitter")
            firstComponent = tablePanel
            secondComponent = editorPanel
        }

        val toolbar = JPanel(FlowLayout(FlowLayout.LEFT, 6, 2))
        val newDocBtn = JButton("New Document").apply {
            isEnabled = !profile.readOnly
            addActionListener {
                val idx = tablePanel.getCurrentIndex()
                if (idx.isEmpty()) {
                    Messages.showWarningDialog(project, "Select or enter an index first.", "Missing Index")
                } else {
                    editorPanel.startNewDocument(idx)
                }
            }
        }
        val exportJsonBtn = JButton("Export JSON")
        val exportCsvBtn = JButton("Export CSV")
        val exportDumpBtn = JButton("Export Dump (All)")
        val importBtn = JButton("Import...").apply {
            isEnabled = !profile.readOnly
        }
        toolbar.add(newDocBtn)
        toolbar.add(exportJsonBtn)
        toolbar.add(exportCsvBtn)
        toolbar.add(exportDumpBtn)
        toolbar.add(importBtn)

        tablePanel.tableSelectionModel.addListSelectionListener { e ->
            if (e.valueIsAdjusting) return@addListSelectionListener
            val hit = tablePanel.getSelectedHit()
            if (hit != null) editorPanel.loadDocument(hit) else editorPanel.clear()
        }

        exportJsonBtn.addActionListener { exportResults(mainPanel, tablePanel, isJson = true) }
        exportCsvBtn.addActionListener { exportResults(mainPanel, tablePanel, isJson = false) }
        exportDumpBtn.addActionListener { exportFullIndex(mainPanel, profile, tablePanel) }
        importBtn.addActionListener { importToIndex(mainPanel, profile, tablePanel) }

        mainPanel.add(toolbar, BorderLayout.NORTH)
        mainPanel.add(splitter, BorderLayout.CENTER)
        return mainPanel
    }

    private fun exportResults(parent: JPanel, tablePanel: DocumentTablePanel, isJson: Boolean) {
        val result = tablePanel.currentResult
        if (result == null || result.hits.isEmpty()) {
            Messages.showWarningDialog(project, "No results to export.", "Export")
            return
        }
        val ext = if (isJson) "json" else "csv"
        val chooser = JFileChooser().apply {
            dialogTitle = "Export Documents to ${ext.uppercase()}"
            selectedFile = File("documents-export.$ext")
        }
        if (chooser.showSaveDialog(parent) != JFileChooser.APPROVE_OPTION) return

        val file = chooser.selectedFile
        ProgressManager.getInstance().run(
            object : Task.Backgroundable(project, "Exporting to ${ext.uppercase()}", false) {
                override fun run(indicator: ProgressIndicator) {
                    try {
                        val svc = DocumentService.getInstance()
                        val data = if (isJson) svc.exportToJson(result) else svc.exportToCsv(result)
                        Files.write(file.toPath(), data.toByteArray())
                        ApplicationManager.getApplication().invokeLater {
                            Messages.showInfoMessage(
                                project,
                                "Exported ${result.hits.size} documents to ${file.absolutePath}",
                                "Export Complete"
                            )
                        }
                    } catch (e: Exception) {
                        ApplicationManager.getApplication().invokeLater {
                            Messages.showErrorDialog(project, e.message ?: "Export failed", "Export Failed")
                        }
                    }
                }
            }
        )
    }

    private fun exportFullIndex(parent: JPanel, profile: ConnectionProfile, tablePanel: DocumentTablePanel) {
        val index = tablePanel.getCurrentIndex()
        if (index.isEmpty()) {
            Messages.showWarningDialog(project, "Select or enter an index first.", "Export Dump")
            return
        }
        val formats = arrayOf("NDJSON Dump (.ndjson)", "JSON Array (.json)", "CSV (.csv)")
        val choice = Messages.showChooseDialog(
            project, "Select export format for '$index':", "Export Full Index", null, formats, formats[0]
        )
        if (choice < 0) return
        val (format, ext) = when (choice) {
            1 -> DataFormat.JSON to "json"
            2 -> DataFormat.CSV to "csv"
            else -> DataFormat.DUMP_NDJSON to "ndjson"
        }
        val chooser = JFileChooser().apply {
            dialogTitle = "Export Full Index ($ext)"
            selectedFile = File("$index-dump.$ext")
        }
        if (chooser.showSaveDialog(parent) != JFileChooser.APPROVE_OPTION) return
        val file = chooser.selectedFile
        ProgressManager.getInstance().run(
            object : Task.Backgroundable(project, "Exporting '$index' ($ext)", true) {
                override fun run(indicator: ProgressIndicator) {
                    try {
                        val count = BulkDataService().exportIndex(profile, index, format, file, indicator = indicator)
                        ApplicationManager.getApplication().invokeLater {
                            Messages.showInfoMessage(
                                project, "Exported $count documents to ${file.absolutePath}", "Export Complete"
                            )
                        }
                    } catch (ex: Exception) {
                        ApplicationManager.getApplication().invokeLater {
                            Messages.showErrorDialog(project, ex.message ?: "Export failed", "Export Failed")
                        }
                    }
                }
            }
        )
    }

    private fun importToIndex(parent: JPanel, profile: ConnectionProfile, tablePanel: DocumentTablePanel) {
        val index = tablePanel.getCurrentIndex()
        if (index.isEmpty()) {
            Messages.showWarningDialog(project, "Select or enter a target index first.", "Import")
            return
        }
        val chooser = JFileChooser().apply { dialogTitle = "Import CSV, JSON, or NDJSON Dump into '$index'" }
        if (chooser.showOpenDialog(parent) != JFileChooser.APPROVE_OPTION) return
        val file = chooser.selectedFile
        val format = when (file.extension.lowercase()) {
            "csv" -> DataFormat.CSV
            "json" -> DataFormat.JSON
            else -> DataFormat.DUMP_NDJSON
        }
        ProgressManager.getInstance().run(
            object : Task.Backgroundable(project, "Importing into '$index'", true) {
                override fun run(indicator: ProgressIndicator) {
                    try {
                        val report = BulkDataService().importFile(profile, index, format, file, indicator = indicator)
                        ApplicationManager.getApplication().invokeLater {
                            val errSuffix = if (report.errors.isNotEmpty()) {
                                "\nErrors:\n${report.errors.joinToString("\n")}"
                            } else ""
                            val msg = "Total: ${report.totalDocs}, Succeeded: ${report.succeeded}, " +
                                "Failed: ${report.failed}$errSuffix"
                            Messages.showInfoMessage(project, msg, "Import Complete")
                            tablePanel.refresh()
                        }
                    } catch (ex: Exception) {
                        ApplicationManager.getApplication().invokeLater {
                            Messages.showErrorDialog(project, ex.message ?: "Import failed", "Import Failed")
                        }
                    }
                }
            }
        )
    }
}
