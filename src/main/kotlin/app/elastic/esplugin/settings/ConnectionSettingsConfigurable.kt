package app.elastic.esplugin.settings

import com.intellij.openapi.options.Configurable
import com.intellij.ui.components.panels.VerticalLayout
import com.intellij.util.ui.FormBuilder
import com.intellij.util.ui.JBUI
import javax.swing.*
import javax.swing.JComponent

/**
 * Settings page for Elasticsearch plugin.
 *
 * Configures connect timeout, socket timeout, default page size, etc.
 * Applied to new Elasticsearch clients.
 */
class ConnectionSettingsConfigurable : Configurable {

    private val settings = ConnectionSettings.getInstance()

    private lateinit var connectTimeoutField: JTextField
    private lateinit var socketTimeoutField: JTextField
    private lateinit var defaultPageSizeField: JTextField
    private lateinit var maxResultWindowField: JTextField
    private lateinit var hideSystemIndicesCheck: JCheckBox

    override fun getDisplayName(): String = "Elasticsearch"

    override fun createComponent(): JComponent {
        val panel = JPanel(VerticalLayout(10))
        panel.setBorder(JBUI.Borders.empty(10))

        val builder = FormBuilder()

        connectTimeoutField = JTextField(settings.connectTimeoutMs.toString(), 10)
        socketTimeoutField = JTextField(settings.socketTimeoutMs.toString(), 10)
        defaultPageSizeField = JTextField(settings.defaultPageSize.toString(), 10)
        maxResultWindowField = JTextField(settings.maxResultWindow.toString(), 10)
        hideSystemIndicesCheck = JCheckBox("Hide system indices in explorer")
        hideSystemIndicesCheck.isSelected = settings.hideSystemIndices

        builder.addLabeledComponent("Connect timeout (ms):", connectTimeoutField, 1, false)
        builder.addLabeledComponent("Socket timeout (ms):", socketTimeoutField, 1, false)
        builder.addLabeledComponent("Default page size:", defaultPageSizeField, 1, false)
        builder.addLabeledComponent("Max result window:", maxResultWindowField, 1, false)
        builder.addLabeledComponent("Hide system indices:", hideSystemIndicesCheck, 1, false)

        val component = builder.panel
        panel.add(component)

        return panel
    }

    override fun isModified(): Boolean {
        try {
            return connectTimeoutField.text.toInt() != settings.connectTimeoutMs ||
                socketTimeoutField.text.toInt() != settings.socketTimeoutMs ||
                defaultPageSizeField.text.toInt() != settings.defaultPageSize ||
                maxResultWindowField.text.toInt() != settings.maxResultWindow ||
                hideSystemIndicesCheck.isSelected != settings.hideSystemIndices
        } catch (_: NumberFormatException) {
            return true
        }
    }

    override fun apply() {
        settings.connectTimeoutMs = connectTimeoutField.text.toInt()
        settings.socketTimeoutMs = socketTimeoutField.text.toInt()
        settings.defaultPageSize = defaultPageSizeField.text.toInt()
        settings.maxResultWindow = maxResultWindowField.text.toInt()
        settings.hideSystemIndices = hideSystemIndicesCheck.isSelected
    }

    override fun reset() {
        connectTimeoutField.text = settings.connectTimeoutMs.toString()
        socketTimeoutField.text = settings.socketTimeoutMs.toString()
        defaultPageSizeField.text = settings.defaultPageSize.toString()
        maxResultWindowField.text = settings.maxResultWindow.toString()
        hideSystemIndicesCheck.isSelected = settings.hideSystemIndices
    }

    override fun disposeUIResources() {
        connectTimeoutField = JTextField("")
        socketTimeoutField = JTextField("")
        defaultPageSizeField = JTextField("")
        maxResultWindowField = JTextField("")
    }
}
