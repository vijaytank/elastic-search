package app.elastic.esplugin.ui

import app.elastic.esplugin.core.ConnectionService
import app.elastic.esplugin.core.VersionDetector
import app.elastic.esplugin.service.TabularQueryResult
import app.elastic.esplugin.service.TabularQueryService
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.ui.JBSplitter
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.table.JBTable
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.FlowLayout
import javax.swing.JButton
import javax.swing.JComboBox
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.table.DefaultTableModel

/**
 * Interactive ES|QL (`_query`) and SQL (`_sql`) console with tabular results and cursor paging.
 */
@Suppress("MagicNumber", "LabeledExpression", "TooGenericExceptionCaught")
class TabularQueryPanel(private val project: Project) : JPanel(BorderLayout(4, 4)) {

    private val modeCombo = JComboBox(arrayOf("ES|QL", "SQL"))
    private val queryArea = JBTextArea(5, 40).apply {
        text = "FROM logs-* | LIMIT 25"
    }
    private val tableModel = DefaultTableModel()
    private val resultTable = JBTable(tableModel)
    private val statusLabel = JLabel("Ready")
    private val nextCursorBtn = JButton("Next Page (Cursor)").apply { isEnabled = false }
    private var currentCursor: String? = null
    private val service = TabularQueryService()

    init {
        border = JBUI.Borders.empty(4)

        val toolbar = JPanel(FlowLayout(FlowLayout.LEFT, 6, 2))
        val runBtn = JButton("Run")
        toolbar.add(JLabel("Language:"))
        toolbar.add(modeCombo)
        toolbar.add(runBtn)
        toolbar.add(nextCursorBtn)
        toolbar.add(statusLabel)
        add(toolbar, BorderLayout.NORTH)

        val splitter = JBSplitter(true, 0.30f).apply {
            firstComponent = JBScrollPane(queryArea)
            secondComponent = JBScrollPane(resultTable)
        }
        add(splitter, BorderLayout.CENTER)

        modeCombo.addActionListener {
            if (modeCombo.selectedItem == "SQL" && queryArea.text.startsWith("FROM ")) {
                queryArea.text = "SELECT * FROM \"logs-*\" LIMIT 25"
            } else if (modeCombo.selectedItem == "ES|QL" && queryArea.text.startsWith("SELECT ")) {
                queryArea.text = "FROM logs-* | LIMIT 25"
            }
        }

        runBtn.addActionListener { runQuery(cursor = null) }
        nextCursorBtn.addActionListener {
            val cursor = currentCursor ?: return@addActionListener
            runQuery(cursor = cursor)
        }
    }

    private fun runQuery(cursor: String?) {
        val profile = ConnectionService.getInstance().activeProfile
        if (profile == null) {
            Messages.showWarningDialog(project, "No active connection selected.", "ES|QL / SQL")
            return
        }
        val mode = modeCombo.selectedItem as String
        val vd = ApplicationManager.getApplication()?.getService(VersionDetector::class.java)
        if (mode == "ES|QL" && vd?.getVersion() != null && !vd.isEsqlSupported()) {
            val reason = vd.featureNotAvailableReason("ES|QL", 8, 11)
            Messages.showWarningDialog(project, reason ?: "ES|QL requires Elasticsearch 8.11+", "Unsupported")
            return
        }

        val queryText = queryArea.text.trim()
        ProgressManager.getInstance().run(
            object : Task.Backgroundable(project, "Running $mode query", true) {
                override fun run(indicator: ProgressIndicator) {
                    try {
                        val result = if (mode == "ES|QL") {
                            service.executeEsql(profile, queryText, indicator)
                        } else {
                            service.executeSql(profile, queryText, cursor = cursor, indicator = indicator)
                        }
                        ApplicationManager.getApplication().invokeLater {
                            displayResult(result)
                        }
                    } catch (ex: Exception) {
                        ApplicationManager.getApplication().invokeLater {
                            statusLabel.text = "Error: ${ex.message}"
                            Messages.showErrorDialog(project, ex.message ?: "Query failed", "$mode Error")
                        }
                    }
                }
            }
        )
    }

    private fun displayResult(result: TabularQueryResult) {
        tableModel.setRowCount(0)
        tableModel.setColumnIdentifiers(result.columns.toTypedArray())
        result.rows.forEach { row ->
            tableModel.addRow(row.toTypedArray())
        }
        currentCursor = result.cursor
        nextCursorBtn.isEnabled = !result.cursor.isNullOrBlank()
        statusLabel.text = "${result.rows.size} rows (${result.tookMs} ms)"
    }
}
