package app.elastic.esplugin.ui

import app.elastic.esplugin.core.ConnectionProfile
import app.elastic.esplugin.core.DocumentHit
import app.elastic.esplugin.core.DocumentSearchParams
import app.elastic.esplugin.core.DocumentSearchResult
import app.elastic.esplugin.service.DocumentService
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.table.JBTable
import javax.swing.*
import javax.swing.table.AbstractTableModel
import java.awt.*
import java.awt.event.*

/**
 * Panel showing a paginated table of Elasticsearch documents for an index.
 *
 * Features:
 * - Table view of documents (_id, _index, and source fields)
 * - Paging controls (prev/next, page size)
 * - Sort and query_string filter input
 * - Refresh button
 */
class DocumentTablePanel(private val project: Project, private val profile: ConnectionProfile) : JPanel() {

    private val documentService = project.service<DocumentService>()

    private var currentIndex: String = ""
    private var currentParams: DocumentSearchParams = DocumentSearchParams(index = "")
    private var lastResult: DocumentSearchResult? = null

    // UI components
    private val table: JBTable
    private val tableModel: DocumentTableModel
    private val indexField: JTextField
    private val queryField: JTextField
    private val sortField: JTextField
    private val pageSizeField: JTextField
    private val pageLabel: JLabel
    private val totalLabel: JLabel
    private val prevButton: JButton
    private val nextButton: JButton
    private val refreshButton: JButton

    init {
        layout = BorderLayout(5, 5)
        border = BorderFactory.createEmptyBorder(5, 5, 5, 5)

        // Top control panel
        val controlPanel = JPanel(FlowLayout(FlowLayout.LEFT, 5, 5))

        indexField = JTextField(15)
        indexField.toolTipText = "Index name (e.g. my-index, logs-*)"
        controlPanel.add(JLabel("Index:"))
        controlPanel.add(indexField)

        queryField = JTextField(20)
        queryField.toolTipText = "Query string (e.g. status:error AND level:WARN)"
        controlPanel.add(JLabel("Query:"))
        controlPanel.add(queryField)

        sortField = JTextField(15)
        sortField.toolTipText = "Sort field (e.g. @timestamp:desc)"
        controlPanel.add(JLabel("Sort:"))
        controlPanel.add(sortField)

        pageSizeField = JTextField("25", 5)
        controlPanel.add(JLabel("Page size:"))
        controlPanel.add(pageSizeField)

        refreshButton = JButton("Refresh")
        refreshButton.addActionListener { refresh() }
        controlPanel.add(refreshButton)

        add(controlPanel, BorderLayout.NORTH)

        // Table
        tableModel = DocumentTableModel()
        table = JBTable(tableModel)
        table.autoCreateRowSorter = true
        val scrollPane = JBScrollPane(table)
        add(scrollPane, BorderLayout.CENTER)

        // Bottom paging panel
        val pagingPanel = JPanel(FlowLayout(FlowLayout.LEFT, 5, 5))

        prevButton = JButton("Previous")
        prevButton.addActionListener { previousPage() }
        prevButton.isEnabled = false
        pagingPanel.add(prevButton)

        pageLabel = JLabel("Page 1")
        pagingPanel.add(pageLabel)

        nextButton = JButton("Next")
        nextButton.addActionListener { nextPage() }
        nextButton.isEnabled = false
        pagingPanel.add(nextButton)

        totalLabel = JLabel("Total: 0")
        pagingPanel.add(totalLabel)

        pagingPanel.add(Box.createHorizontalGlue())

        val docsLabel = JLabel("Documents")
        pagingPanel.add(docsLabel)

        add(pagingPanel, BorderLayout.SOUTH)
    }

    /** Set the index to search and refresh. */
    fun setIndex(index: String) {
        indexField.text = index
        currentIndex = index
        currentParams = DocumentSearchParams(index = index, size = pageSizeField.text.toIntOrNull() ?: 25)
        refresh()
    }

    private fun refresh() {
        val index = indexField.text.trim()
        if (index.isEmpty()) {
            Messages.showWarningDialog(project, "Please enter an index name", "Missing Index")
            return
        }

        val pageSize = pageSizeField.text.trim().toIntOrNull() ?: 25
        currentParams = DocumentSearchParams(
            index = index,
            queryString = queryField.text.trim().takeIf { it.isNotEmpty() },
            sort = sortField.text.trim().takeIf { it.isNotEmpty() },
            size = pageSize
        )

        // Run search in background
        com.intellij.openapi.progress.ProgressManager.getInstance().run(
            object : com.intellij.openapi.progress.Task.Backgroundable(project, "Searching documents", false) {
                override fun run(indicator: com.intellij.openapi.progress.ProgressIndicator) {
                    try {
                        val result = documentService.searchDocuments(profile, currentParams, indicator)
                        lastResult = result

                        // Update UI on EDT
                        javax.swing.SwingUtilities.invokeLater {
                            tableModel.setHits(result.hits)
                            pageLabel.text = "Page ${(currentParams.searchAfter?.size ?: 0) / pageSize + 1}"
                            totalLabel.text = "Total: ${result.total}"
                            prevButton.isEnabled = currentParams.searchAfter != null && currentParams.searchAfter!!.isNotEmpty()
                            nextButton.isEnabled = result.hasMore
                        }
                    } catch (e: Exception) {
                        javax.swing.SwingUtilities.invokeLater {
                            Messages.showErrorDialog(
                                project,
                                e.message ?: e::class.simpleName,
                                "Search failed"
                            )
                        }
                    }
                }
            }
        )
    }

    private fun previousPage() {
        // For simplicity with search_after, we can't go backward easily without PIT.
        // For now, just reset to page 1.
        currentParams = currentParams.copy(searchAfter = null)
        refresh()
    }

    private fun nextPage() {
        val lastHit = currentResult?.hits?.lastOrNull() ?: return
        val sortValues = mutableListOf<Any>()
        // Use _seq_no and _primary_term as search_after values if available
        lastHit.seqNo?.let { sortValues.add(it) }
        lastHit.primaryTerm?.let { sortValues.add(it) }
        if (sortValues.isNotEmpty()) {
            currentParams = currentParams.copy(searchAfter = sortValues)
            refresh()
        }
    }

    /** Get the currently selected document hit. */
    fun getSelectedHit(): DocumentHit? {
        val row = table.selectedRow
        if (row < 0) return null
        return tableModel.hits.getOrNull(row)
    }

    /** Returns the last search result, or null if none has been fetched. */
    val currentResult: DocumentSearchResult?
        get() = lastResult

    /** Returns the table's selection model for external listeners. */
    val tableSelectionModel: ListSelectionModel
        get() = table.selectionModel

    /**
     * Table model for document hits.
     * Shows _id and a preview of _source.
     */
    private inner class DocumentTableModel : AbstractTableModel() {
        val hits: MutableList<DocumentHit> = mutableListOf()

        override fun getRowCount(): Int = hits.size

        override fun getColumnCount(): Int = 2

        override fun getColumnName(column: Int): String = when (column) {
            0 -> "_id"
            1 -> "_source preview"
            else -> ""
        }

        override fun getValueAt(row: Int, column: Int): Any? {
            val hit = hits[row]
            return when (column) {
                0 -> hit.id
                1 -> hit.source?.toString()?.take(200) ?: "null"
                else -> null
            }
        }

        fun setHits(newHits: List<DocumentHit>) {
            hits.clear()
            hits.addAll(newHits)
            fireTableDataChanged()
        }
    }
}
