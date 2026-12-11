package app.elastic.esplugin.ui

import app.elastic.esplugin.core.IndexDetails
import com.intellij.ui.components.JBTabbedPane
import com.intellij.util.ui.JBUI
import javax.swing.*
import java.awt.BorderLayout
import java.awt.Font

/**
 * Panel showing index details in three tabs: Settings, Mappings, Stats.
 * Displays pretty-printed JSON.
 */
class IndexDetailsPanel : JPanel(BorderLayout()) {

    private val tabbedPane = JBTabbedPane()
    private val settingsArea = JTextArea()
    private val mappingsArea = JTextArea()
    private val statsArea = JTextArea()

    init {
        border = JBUI.Borders.empty(5)

        settingsArea.isEditable = false
        settingsArea.font = Font(Font.MONOSPACED, Font.PLAIN, 12)
        mappingsArea.isEditable = false
        mappingsArea.font = Font(Font.MONOSPACED, Font.PLAIN, 12)
        statsArea.isEditable = false
        statsArea.font = Font(Font.MONOSPACED, Font.PLAIN, 12)

        tabbedPane.addTab("Settings", JScrollPane(settingsArea))
        tabbedPane.addTab("Mappings", JScrollPane(mappingsArea))
        tabbedPane.addTab("Stats", JScrollPane(statsArea))

        add(tabbedPane, BorderLayout.CENTER)

        // Selectable text
        settingsArea.setHighlighter(null)
        mappingsArea.setHighlighter(null)
        statsArea.setHighlighter(null)
    }

    /**
     * Loads index details into the panel.
     */
    fun loadDetails(details: IndexDetails) {
        settingsArea.text = formatJson(details.settings)
        mappingsArea.text = formatJson(details.mappings)
        statsArea.text = formatJson(details.stats)
    }

    /** Clears all tabs. */
    fun clear() {
        settingsArea.text = ""
        mappingsArea.text = ""
        statsArea.text = ""
    }

    private fun formatJson(node: com.fasterxml.jackson.databind.JsonNode?): String {
        return if (node == null) {
            "Not available"
        } else {
            try {
                com.fasterxml.jackson.databind.SerializationFeature.INDENT_OUTPUT.let {
                    val mapper = com.fasterxml.jackson.databind.ObjectMapper()
                    mapper.enable(it)
                    mapper.writeValueAsString(node)
                }
            } catch (ex: Exception) {
                node.toString()
            }
        }
    }
}
