package app.elastic.esplugin.ui

import app.elastic.esplugin.core.ConnectionProfile
import app.elastic.esplugin.core.DocumentHit
import app.elastic.esplugin.core.DocumentSearchParams
import app.elastic.esplugin.core.DocumentSearchResult
import app.elastic.esplugin.service.DocumentService
import app.elastic.esplugin.service.ExplorerService
import app.elastic.esplugin.settings.ConnectionSettings
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextField
import com.intellij.ui.table.JBTable
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.event.ActionListener
import javax.swing.Box
import javax.swing.JButton
import javax.swing.JComboBox
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.ListSelectionModel
import javax.swing.table.AbstractTableModel

/**
 * Panel showing a paginated table of Elasticsearch documents for an index.
 */
@Suppress("MagicNumber")
class DocumentTablePanel(
    private val project: Project,
    private val profile: ConnectionProfile
) : JPanel() {

    private val documentService: DocumentService
        get() = DocumentService.getInstance()

    private var currentPage: Int = 1
    private var currentParams: DocumentSearchParams = DocumentSearchParams(index = "")
    private var lastResult: DocumentSearchResult? = null
    private val searchAfterStack = ArrayDeque<List<Any>?>()

    private val table: JBTable
    private val tableModel: DocumentTableModel
    private val indexCombo: JComboBox<String>
    private val queryField: JBTextField
    private val sortField: JBTextField
    private val pageSizeField: JBTextField
    private val pageLabel: JLabel
    private val totalLabel: JLabel
    private val prevButton: JButton
    private val nextButton: JButton
    private val refreshButton: JButton

    init {
        layout = BorderLayout(4, 4)
        border = JBUI.Borders.empty(4)
        minimumSize = Dimension(220, 150)

        // Responsive 2-row control panel
        val controlPanel = JPanel(BorderLayout(0, 4))

        val row1 = JPanel(BorderLayout(6, 0))
        indexCombo = JComboBox<String>().apply {
            isEditable = true
            toolTipText = "Index name or pattern (e.g. my-index, logs-*)"
            minimumSize = Dimension(120, 28)
        }
        queryField = JBTextField().apply {
            emptyText.text = "query_string (e.g. status:error)"
            toolTipText = "Elasticsearch query_string filter"
        }
        refreshButton = JButton("Search")

        val indexBox = JPanel(BorderLayout(4, 0)).apply {
            add(JLabel("Index:"), BorderLayout.WEST)
            add(indexCombo, BorderLayout.CENTER)
        }
        val queryBox = JPanel(BorderLayout(4, 0)).apply {
            add(JLabel("Query:"), BorderLayout.WEST)
            add(queryField, BorderLayout.CENTER)
        }
        val fieldsRow = JPanel(java.awt.GridLayout(1, 2, 6, 0)).apply {
            add(indexBox)
            add(queryBox)
        }
        row1.add(fieldsRow, BorderLayout.CENTER)
        row1.add(refreshButton, BorderLayout.EAST)

        val row2 = JPanel(FlowLayout(FlowLayout.LEFT, 6, 0))
        sortField = JBTextField(14).apply {
            emptyText.text = "field:desc"
            toolTipText = "Sort field (e.g. @timestamp:desc)"
        }
        val defaultSize = ApplicationManager.getApplication()
            ?.getService(ConnectionSettings::class.java)?.defaultPageSize ?: 25
        pageSizeField = JBTextField(defaultSize.toString(), 4)
        row2.add(JLabel("Sort:"))
        row2.add(sortField)
        row2.add(JLabel("Size:"))
        row2.add(pageSizeField)

        controlPanel.add(row1, BorderLayout.NORTH)
        controlPanel.add(row2, BorderLayout.SOUTH)
        add(controlPanel, BorderLayout.NORTH)

        val triggerSearch = ActionListener {
            currentPage = 1
            searchAfterStack.clear()
            refresh()
        }
        refreshButton.addActionListener(triggerSearch)
        queryField.addActionListener(triggerSearch)
        sortField.addActionListener(triggerSearch)
        pageSizeField.addActionListener(triggerSearch)
        (indexCombo.editor.editorComponent as? javax.swing.JTextField)?.addActionListener(triggerSearch)

        // Table
        tableModel = DocumentTableModel()
        table = JBTable(tableModel).apply {
            autoCreateRowSorter = true
            emptyText.text = "Select an index and click Search"
        }
        add(JBScrollPane(table), BorderLayout.CENTER)

        // Bottom paging panel
        val pagingPanel = JPanel(FlowLayout(FlowLayout.LEFT, 6, 2))
        prevButton = JButton("Previous").apply {
            isEnabled = false
            addActionListener { previousPage() }
        }
        pageLabel = JLabel("Page 1")
        nextButton = JButton("Next").apply {
            isEnabled = false
            addActionListener { nextPage() }
        }
        totalLabel = JLabel("Total: 0")
        pagingPanel.add(prevButton)
        pagingPanel.add(pageLabel)
        pagingPanel.add(nextButton)
        pagingPanel.add(Box.createHorizontalStrut(8))
        pagingPanel.add(totalLabel)
        add(pagingPanel, BorderLayout.SOUTH)

        populateIndicesFromCache()
    }

    private fun populateIndicesFromCache() {
        val data = ExplorerService.getInstance().getCachedClusterData(profile.id) ?: return
        val hideSystem = ApplicationManager.getApplication()
            ?.getService(ConnectionSettings::class.java)?.hideSystemIndices ?: true
        val indices = data.indices
            .map { it.index }
            .filter { !hideSystem || !it.startsWith(".") }

        indexCombo.removeAllItems()
        indices.forEach { indexCombo.addItem(it) }
        if (indices.isNotEmpty()) {
            indexCombo.selectedIndex = 0
            setIndex(indices.first())
        }
    }

    /** Set the index to search and refresh. */
    fun setIndex(index: String) {
        indexCombo.selectedItem = index
        currentPage = 1
        searchAfterStack.clear()
        val pageSize = pageSizeField.text.toIntOrNull()?.coerceIn(1, 1000) ?: 25
        currentParams = DocumentSearchParams(index = index, size = pageSize)
        refresh()
    }

    /** Returns the currently entered or selected index name. */
    fun getCurrentIndex(): String {
        val raw = indexCombo.editor.item?.toString() ?: indexCombo.selectedItem?.toString() ?: ""
        return raw.trim()
    }

    fun refresh() {
        val index = getCurrentIndex()
        if (index.isEmpty()) {
            Messages.showWarningDialog(project, "Please select or enter an index name.", "Missing Index")
            return
        }

        val pageSize = pageSizeField.text.trim().toIntOrNull()?.coerceIn(1, 1000) ?: 25
        val fromOffset = (currentPage - 1) * pageSize
        val useSearchAfter = currentParams.searchAfter != null

        currentParams = DocumentSearchParams(
            index = index,
            queryString = queryField.text.trim().takeIf { it.isNotEmpty() },
            sort = sortField.text.trim().takeIf { it.isNotEmpty() },
            size = pageSize,
            from = if (useSearchAfter) 0 else fromOffset,
            searchAfter = currentParams.searchAfter
        )

        ProgressManager.getInstance().run(
            object : Task.Backgroundable(project, "Searching '$index'", true) {
                override fun run(indicator: ProgressIndicator) {
                    try {
                        val result = documentService.searchDocuments(profile, currentParams, indicator)
                        lastResult = result

                        ApplicationManager.getApplication().invokeLater {
                            tableModel.setHits(result.hits)
                            pageLabel.text = "Page $currentPage"
                            totalLabel.text = "Total: ${result.total} (${result.took} ms)"
                            prevButton.isEnabled = currentPage > 1
                            val shownSoFar = (currentPage - 1).toLong() * pageSize + result.hits.size
                            nextButton.isEnabled = result.hits.isNotEmpty() && shownSoFar < result.total
                        }
                    } catch (e: Exception) {
                        ApplicationManager.getApplication().invokeLater {
                            Messages.showErrorDialog(
                                project,
                                e.message ?: e::class.simpleName ?: "Search failed",
                                "Search Failed"
                            )
                        }
                    }
                }
            }
        )
    }

    private fun previousPage() {
        if (currentPage <= 1) return
        currentPage--
        val prevSearchAfter = if (searchAfterStack.isNotEmpty()) searchAfterStack.removeLast() else null
        currentParams = currentParams.copy(searchAfter = prevSearchAfter)
        refresh()
    }

    private fun nextPage() {
        val pageSize = currentParams.size
        val nextFrom = currentPage * pageSize
        if (nextFrom >= 10_000) {
            val sortValues = lastResult?.hits?.lastOrNull()?.sortValues
            if (sortValues.isNullOrEmpty()) {
                Messages.showWarningDialog(
                    project,
                    "Deep paging beyond 10,000 documents requires a Sort field (e.g. _doc:asc or @timestamp:desc).",
                    "Sort Required for Deep Paging"
                )
                return
            }
            searchAfterStack.addLast(currentParams.searchAfter)
            currentParams = currentParams.copy(searchAfter = sortValues)
        } else {
            searchAfterStack.addLast(null)
            currentParams = currentParams.copy(searchAfter = null)
        }
        currentPage++
        refresh()
    }

    /** Get the currently selected document hit. */
    fun getSelectedHit(): DocumentHit? {
        val viewRow = table.selectedRow
        if (viewRow < 0) return null
        val modelRow = table.convertRowIndexToModel(viewRow)
        return tableModel.hits.getOrNull(modelRow)
    }

    /** Returns the last search result, or null if none has been fetched. */
    val currentResult: DocumentSearchResult?
        get() = lastResult

    /** Returns the table's selection model for external listeners. */
    val tableSelectionModel: ListSelectionModel
        get() = table.selectionModel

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
