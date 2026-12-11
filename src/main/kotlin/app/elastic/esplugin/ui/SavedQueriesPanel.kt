package app.elastic.esplugin.ui

import app.elastic.esplugin.core.ConnectionService
import app.elastic.esplugin.core.QueryEnvironment
import app.elastic.esplugin.core.RequestExecutor
import app.elastic.esplugin.core.SavedQueriesService
import app.elastic.esplugin.core.SavedQueryItem
import app.elastic.esplugin.editor.EsLanguage
import app.elastic.esplugin.editor.LastResponseHolder
import app.elastic.esplugin.editor.ParsedRequest
import app.elastic.esplugin.editor.ResponseViewerToolWindowFactory
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.ide.scratch.ScratchRootType
import com.intellij.ui.JBSplitter
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.util.ui.FormBuilder
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.FlowLayout
import java.io.File
import java.nio.file.Files
import javax.swing.DefaultListModel
import javax.swing.JButton
import javax.swing.JComboBox
import javax.swing.JFileChooser
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JTextField
import javax.swing.ListSelectionModel

/**
 * Panel for managing Favorites, Saved Query Collections, and `{{var}}` Environments.
 */
@Suppress("MagicNumber", "TooManyFunctions", "LabeledExpression")
class SavedQueriesPanel(private val project: Project) : JPanel(BorderLayout(4, 4)) {

    private val service: SavedQueriesService
        get() = SavedQueriesService.getInstance()

    private val listModel = DefaultListModel<SavedQueryItem>()
    private val queryList = JBList(listModel).apply {
        selectionMode = ListSelectionModel.SINGLE_SELECTION
    }
    private val favoritesOnlyCheck = JBCheckBox("Favorites only")
    private val envCombo = JComboBox<String>()
    private val previewArea = JBTextArea().apply {
        isEditable = false
        lineWrap = true
    }

    init {
        border = JBUI.Borders.empty(4)

        val topBar = JPanel(BorderLayout(4, 4))
        val btnRow = JPanel(FlowLayout(FlowLayout.LEFT, 4, 2))
        val addBtn = JButton("New")
        val favBtn = JButton("★ Favorite")
        val runBtn = JButton("Run")
        val openEditorBtn = JButton("Open in Editor")
        val deleteBtn = JButton("Delete")
        val importBtn = JButton("Import")
        val exportBtn = JButton("Export")
        btnRow.add(addBtn)
        btnRow.add(favBtn)
        btnRow.add(runBtn)
        btnRow.add(openEditorBtn)
        btnRow.add(deleteBtn)
        btnRow.add(importBtn)
        btnRow.add(exportBtn)

        val envRow = JPanel(FlowLayout(FlowLayout.LEFT, 6, 2))
        val manageVarsBtn = JButton("Variables...")
        envRow.add(favoritesOnlyCheck)
        envRow.add(JLabel("Environment:"))
        envRow.add(envCombo)
        envRow.add(manageVarsBtn)

        topBar.add(btnRow, BorderLayout.NORTH)
        topBar.add(envRow, BorderLayout.SOUTH)
        add(topBar, BorderLayout.NORTH)

        queryList.setCellRenderer { _, value, index, isSelected, _ ->
            val star = if (value.isFavorite) "★ " else ""
            JLabel("$star[${value.folder}] ${value.method} ${value.path} — ${value.name}").apply {
                isOpaque = true
                background = if (isSelected) queryList.selectionBackground else queryList.background
                foreground = if (isSelected) queryList.selectionForeground else queryList.foreground
                border = JBUI.Borders.empty(3, 6)
            }
        }

        queryList.addListSelectionListener {
            val selected = queryList.selectedValue
            previewArea.text = if (selected != null) {
                buildString {
                    append("${selected.method} ${selected.path}\n")
                    if (selected.body.isNotBlank()) append(selected.body)
                }
            } else ""
        }

        val splitter = JBSplitter(true, 0.55f).apply {
            firstComponent = JBScrollPane(queryList)
            secondComponent = JBScrollPane(previewArea)
        }
        add(splitter, BorderLayout.CENTER)

        favoritesOnlyCheck.addActionListener { refreshList() }
        envCombo.addActionListener {
            val selectedEnv = envCombo.selectedItem as? String
            service.setActiveEnvironment(if (selectedEnv == "(none)") null else selectedEnv)
        }

        addBtn.addActionListener { showAddDialog() }
        favBtn.addActionListener {
            val selected = queryList.selectedValue ?: return@addActionListener
            service.toggleFavorite(selected.id)
            refreshList()
        }
        deleteBtn.addActionListener {
            val selected = queryList.selectedValue ?: return@addActionListener
            service.deleteQuery(selected.id)
            refreshList()
        }
        openEditorBtn.addActionListener { openSelectedInEditor() }
        runBtn.addActionListener { runSelected() }
        manageVarsBtn.addActionListener { showVariablesDialog() }
        exportBtn.addActionListener { exportQueries() }
        importBtn.addActionListener { importQueries() }

        refreshEnvironments()
        refreshList()
    }

    fun refreshList() {
        listModel.clear()
        val items = if (favoritesOnlyCheck.isSelected) service.getFavorites() else service.getAllQueries()
        items.forEach { listModel.addElement(it) }
    }

    private fun refreshEnvironments() {
        envCombo.removeAllItems()
        envCombo.addItem("(none)")
        service.getEnvironments().forEach { envCombo.addItem(it.name) }
        val active = service.getActiveEnvironment()?.name
        envCombo.selectedItem = active ?: "(none)"
    }

    private fun showAddDialog() {
        val nameField = JTextField()
        val folderField = JTextField("General")
        val methodCombo = JComboBox(arrayOf("GET", "POST", "PUT", "DELETE", "HEAD"))
        val pathField = JTextField("/_search")
        val bodyArea = JBTextArea(6, 36)
        val favCheck = JBCheckBox("Add to Favorites", true)

        val panel = FormBuilder()
            .addLabeledComponent("Name:", nameField)
            .addLabeledComponent("Folder:", folderField)
            .addLabeledComponent("Method:", methodCombo)
            .addLabeledComponent("Path:", pathField)
            .addLabeledComponent("Body:", JBScrollPane(bodyArea))
            .addComponent(favCheck)
            .panel

        val res = javax.swing.JOptionPane.showConfirmDialog(
            this, panel, "Save Query", javax.swing.JOptionPane.OK_CANCEL_OPTION
        )
        if (res == javax.swing.JOptionPane.OK_OPTION && nameField.text.isNotBlank()) {
            service.saveQuery(
                SavedQueryItem(
                    name = nameField.text.trim(),
                    folder = folderField.text.trim().ifEmpty { "General" },
                    method = methodCombo.selectedItem as String,
                    path = pathField.text.trim().ifEmpty { "/" },
                    body = bodyArea.text,
                    isFavorite = favCheck.isSelected
                )
            )
            refreshList()
        }
    }

    private fun showVariablesDialog() {
        val envNameField = JTextField(service.getActiveEnvironment()?.name ?: "default")
        val currentVars = service.getActiveEnvironment()?.variables
            ?.entries?.joinToString("\n") { "${it.key}=${it.value}" } ?: ""
        val varsArea = JBTextArea(8, 36).apply { text = currentVars }

        val panel = FormBuilder()
            .addLabeledComponent("Environment Name:", envNameField)
            .addLabeledComponent("Variables (key=value per line):", JBScrollPane(varsArea))
            .panel

        val res = javax.swing.JOptionPane.showConfirmDialog(
            this, panel, "Manage {{var}} Environment", javax.swing.JOptionPane.OK_CANCEL_OPTION
        )
        if (res == javax.swing.JOptionPane.OK_OPTION && envNameField.text.isNotBlank()) {
            val map = mutableMapOf<String, String>()
            varsArea.text.lines().forEach { line ->
                val idx = line.indexOf('=')
                if (idx > 0) {
                    map[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
                }
            }
            service.saveEnvironment(QueryEnvironment(envNameField.text.trim(), map))
            service.setActiveEnvironment(envNameField.text.trim())
            refreshEnvironments()
        }
    }

    private fun openSelectedInEditor() {
        val item = queryList.selectedValue ?: return
        val content = buildString {
            append("// ${item.name}\n")
            append("${item.method} ${item.path}\n")
            if (item.body.isNotBlank()) append(item.body).append("\n")
        }
        val vf = ScratchRootType.getInstance().createScratchFile(
            project,
            "${item.name.replace(' ', '_')}.es",
            EsLanguage,
            content
        ) ?: return
        FileEditorManager.getInstance(project).openFile(vf, true)
    }

    private fun runSelected() {
        val item = queryList.selectedValue ?: return
        val profile = ConnectionService.getInstance().activeProfile
        if (profile == null) {
            Messages.showWarningDialog(project, "No active connection selected.", "Run Saved Query")
            return
        }
        ProgressManager.getInstance().run(
            object : Task.Backgroundable(project, "Running '${item.name}'", true) {
                override fun run(indicator: ProgressIndicator) {
                    val executor = RequestExecutor()
                    val req = ParsedRequest(method = item.method, path = item.path, rawBody = item.body)
                    val res = executor.execute(profile, req, indicator = indicator)
                    ApplicationManager.getApplication().invokeLater {
                        val body = res.body.ifEmpty { res.error ?: "" }
                        val reqLine = "${item.method} ${item.path}"
                        LastResponseHolder.set(body, reqLine, res.statusCode.toString(), res.durationMs)
                        ResponseViewerToolWindowFactory.show(project)
                    }
                }
            }
        )
    }

    private fun exportQueries() {
        val chooser = JFileChooser().apply {
            dialogTitle = "Export Saved Queries"
            selectedFile = File("elastic-saved-queries.json")
        }
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return
        Files.write(chooser.selectedFile.toPath(), service.exportToJson().toByteArray())
        Messages.showInfoMessage(project, "Exported saved queries to ${chooser.selectedFile.name}", "Export")
    }

    private fun importQueries() {
        val chooser = JFileChooser().apply { dialogTitle = "Import Saved Queries (JSON)" }
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return
        val json = String(Files.readAllBytes(chooser.selectedFile.toPath()))
        val count = service.importFromJson(json)
        refreshList()
        Messages.showInfoMessage(project, "Imported $count queries.", "Import")
    }
}
