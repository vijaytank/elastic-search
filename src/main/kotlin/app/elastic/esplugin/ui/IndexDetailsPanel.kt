package app.elastic.esplugin.ui

import app.elastic.esplugin.core.IndexDetails
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.SerializationFeature
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTabbedPane
import com.intellij.ui.components.JBTextArea
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Font
import javax.swing.JPanel

/**
 * Panel showing index details in three tabs: Settings, Mappings, Stats.
 * Displays pretty-printed JSON.
 */
@Suppress("MagicNumber")
class IndexDetailsPanel : JPanel(BorderLayout()) {

    private val tabbedPane = JBTabbedPane()
    private val settingsArea = JBTextArea()
    private val mappingsArea = JBTextArea()
    private val statsArea = JBTextArea()
    private val mapper = ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT)

    init {
        border = JBUI.Borders.empty(4)

        val monoFont = Font(Font.MONOSPACED, Font.PLAIN, 12)
        listOf(settingsArea, mappingsArea, statsArea).forEach { area ->
            area.isEditable = false
            area.font = monoFont
            area.emptyText.text = "Select an index in the Explorer to view details"
        }

        tabbedPane.addTab("Settings", JBScrollPane(settingsArea))
        tabbedPane.addTab("Mappings", JBScrollPane(mappingsArea))
        tabbedPane.addTab("Stats", JBScrollPane(statsArea))

        add(tabbedPane, BorderLayout.CENTER)
    }

    /**
     * Loads index details into the panel.
     */
    fun loadDetails(details: IndexDetails) {
        settingsArea.text = formatJson(details.settings)
        mappingsArea.text = formatJson(details.mappings)
        statsArea.text = formatJson(details.stats)
        settingsArea.caretPosition = 0
        mappingsArea.caretPosition = 0
        statsArea.caretPosition = 0
    }

    /** Clears all tabs. */
    fun clear() {
        settingsArea.text = ""
        mappingsArea.text = ""
        statsArea.text = ""
    }

    private fun formatJson(node: JsonNode?): String {
        if (node == null) return "Not available"
        return try {
            mapper.writeValueAsString(node)
        } catch (_: Exception) {
            node.toString()
        }
    }
}
