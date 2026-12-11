package app.elastic.esplugin.ui

import app.elastic.esplugin.core.AuthType
import app.elastic.esplugin.core.ConnectionProfile
import app.elastic.esplugin.core.ConnectionService
import app.elastic.esplugin.core.EnvironmentTag
import app.elastic.esplugin.core.TlsConfig
import app.elastic.esplugin.settings.PasswordSafeService
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.FormBuilder
import java.awt.CardLayout
import java.awt.Dimension
import java.awt.event.ItemEvent
import javax.swing.*

/**
 * Dialog for adding or editing an Elasticsearch connection profile.
 *
 * Includes a "Read-only" checkbox that defaults to ON for PROD-tagged connections.
 * Turning read-only off shows a confirmation dialog (typed confirmation for PROD).
 */
class ConnectionDialog(
    project: Project,
    private val profile: ConnectionProfile? = null
) : DialogWrapper(project, true) {

    private val isEdit = profile != null

    // UI fields
    private val nameField = JTextField()
    private val urlsField = JTextArea(4, 40)
    private val authCombo = JComboBox<AuthType>(AuthType.values())
    private val usernameField = JTextField()
    private val passwordField = JPasswordField()
    private val apiKeyField = JPasswordField()
    private val bearerTokenField = JPasswordField()
    private val skipVerifyCheck = JCheckBox("Skip certificate verification (unsafe)")
    private val caCertPathField = JTextField()
    private val readOnlyCheck = JCheckBox("Read-only")
    private val envCombo = JComboBox<EnvironmentTag>(EnvironmentTag.values())

    // Auth-specific card container
    private val authCardsLayout = CardLayout()
    private val authCardsPanel = JPanel(authCardsLayout)

    private var readOnlyTooltip: String? = null

    init {
        title = if (isEdit) "Edit Connection" else "Add Connection"

        nameField.text = profile?.name ?: ""
        urlsField.text = profile?.urls?.joinToString("\n") ?: ""
        urlsField.border = javax.swing.BorderFactory.createCompoundBorder(
            javax.swing.BorderFactory.createLineBorder(javax.swing.UIManager.getColor("TextField.inactiveForeground"), 1),
            javax.swing.BorderFactory.createEmptyBorder(2, 4, 2, 4)
        )
        urlsField.background = javax.swing.UIManager.getColor("TextField.background")
        authCombo.selectedItem = profile?.authType ?: AuthType.NONE
        usernameField.text = profile?.username ?: ""
        passwordField.text = profile?.password ?: ""
        apiKeyField.text = profile?.apiKey ?: ""
        bearerTokenField.text = profile?.bearerToken ?: ""
        skipVerifyCheck.isSelected = profile?.tls?.skipVerify ?: false
        caCertPathField.text = profile?.tls?.caCertPath ?: ""
        readOnlyCheck.isSelected = profile?.readOnly ?: false
        envCombo.selectedItem = profile?.environmentTag ?: EnvironmentTag.DEV

        // PROD defaults readOnly to true
        if (profile == null && envCombo.selectedItem == EnvironmentTag.PROD) {
            readOnlyCheck.isSelected = true
        }

        readOnlyCheck.toolTipText = buildReadOnlyTooltip()
        envCombo.toolTipText = "Environment tag. PROD connections default to read-only."

        initAuthFieldVisibility()
        authCombo.addActionListener { initAuthFieldVisibility() }

        envCombo.addItemListener { e ->
            if (e.stateChange == ItemEvent.SELECTED && e.item == EnvironmentTag.PROD) {
                readOnlyCheck.isSelected = true
            }
        }

        init()
    }

    override fun createCenterPanel(): JComponent {
        val builder = FormBuilder()

        builder.addLabeledComponent("Name:", nameField, 1, false)
        val urlsScroll = JBScrollPane(urlsField).apply {
            preferredSize = Dimension(380, 72)
        }
        builder.addLabeledComponent("URL(s) (one per line):", urlsScroll, 1, false)
        builder.addLabeledComponent("Auth type:", authCombo, 1, false)

        val basicCard = FormBuilder()
            .addLabeledComponent("Username:", usernameField, 1, false)
            .addLabeledComponent("Password:", passwordField, 1, false)
            .panel
        val apiKeyCard = FormBuilder()
            .addLabeledComponent("API key:", apiKeyField, 1, false)
            .panel
        val bearerCard = FormBuilder()
            .addLabeledComponent("Bearer token:", bearerTokenField, 1, false)
            .panel
        val noneCard = JPanel()

        authCardsPanel.add(noneCard, AuthType.NONE.name)
        authCardsPanel.add(basicCard, AuthType.BASIC.name)
        authCardsPanel.add(apiKeyCard, AuthType.API_KEY.name)
        authCardsPanel.add(bearerCard, AuthType.BEARER.name)
        initAuthFieldVisibility()

        builder.addComponent(authCardsPanel, 1)
        builder.addLabeledComponent("Skip TLS verification:", skipVerifyCheck, 1, false)
        builder.addLabeledComponent("Custom CA cert path:", caCertPathField, 1, false)
        builder.addLabeledComponent("Read-only:", readOnlyCheck, 1, false)
        builder.addLabeledComponent("Environment:", envCombo, 1, false)

        return builder.panel
    }

    override fun validate() {
        val name = (nameField.text ?: "").trim()
        if (name.isEmpty()) {
            setErrorText("Connection name is required")
            return
        }

        val urlsText = urlsField.text ?: ""
        val urls = urlsText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (urls.isEmpty()) {
            setErrorText("At least one URL is required")
            return
        }

        for (url in urls) {
            if (!url.startsWith("http://") && !url.startsWith("https://")) {
                setErrorText("Invalid URL: $url (must start with http:// or https://)")
                return
            }
        }

        // If read-only is being turned off, require confirmation
        val newReadOnly = readOnlyCheck.isSelected
        val existingProfile = ConnectionService.getInstance().getProfile(profile?.id ?: "")
        val wasReadOnly = existingProfile?.readOnly ?: false
        if (wasReadOnly && !newReadOnly) {
            if (!confirmReadOnlyDisable()) {
                setErrorText("Read-only cannot be disabled without confirmation")
                return
            }
        }

        setErrorText(null)
        super.validate()
    }

    override fun doOKAction() {
        val name = (nameField.text ?: "").trim()
        val urlsText = urlsField.text ?: ""
        val urls = urlsText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val authType = authCombo.selectedItem as AuthType
        val username = (usernameField.text ?: "").trim()
        val password = String(passwordField.password)
        val apiKey = String(apiKeyField.password)
        val bearerToken = String(bearerTokenField.password)
        val skipVerify = skipVerifyCheck.isSelected
        val caCertPath = (caCertPathField.text ?: "").trim()
        val caCert = caCertPath.takeIf { it.isNotEmpty() }
        val envTag = envCombo.selectedItem as EnvironmentTag
        val readOnly = readOnlyCheck.isSelected

        val updatedProfile = ConnectionProfile(
            id = profile?.id ?: java.util.UUID.randomUUID().toString(),
            name = name,
            urls = urls,
            authType = authType,
            username = username,
            password = password,
            apiKey = apiKey,
            bearerToken = bearerToken,
            tls = TlsConfig(skipVerify = skipVerify, caCertPath = caCert),
            defaultHeaders = emptyMap(),
            readOnly = readOnly,
            environmentTag = envTag
        )

        ConnectionService.getInstance().addOrUpdateProfile(updatedProfile)

        // Store secrets in PasswordSafe
        val ps = PasswordSafeService.getInstance()
        ps.store(updatedProfile.id, "password", password)
        ps.store(updatedProfile.id, "apiKey", apiKey)
        ps.store(updatedProfile.id, "bearerToken", bearerToken)

        super.doOKAction()
    }

    private fun initAuthFieldVisibility() {
        val auth = authCombo.selectedItem as? AuthType ?: AuthType.NONE
        authCardsLayout.show(authCardsPanel, auth.name)
        authCardsPanel.revalidate()
        authCardsPanel.repaint()
    }

    private fun buildReadOnlyTooltip(): String {
        return """
            |When enabled, all non-allowlisted requests (PUT, DELETE, writes, index/template changes)
            |are blocked before reaching the server.
            |
            |Read-only is a client-side safety net, not a security boundary. For real enforcement,
            |use a read-only Elasticsearch role or API key.
        """.trimMargin()
    }

    private fun confirmReadOnlyDisable(): Boolean {
        val existingName = profile?.name ?: "this connection"
        val envTag = envCombo.selectedItem as EnvironmentTag

        if (envTag != EnvironmentTag.PROD) {
            val confirmed = JOptionPane.showConfirmDialog(
                null,
                "Disable read-only for connection '$existingName'?",
                "Confirm Disable Read-Only",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE
            )
            return confirmed == JOptionPane.YES_OPTION
        }

        // PROD: typed confirmation of connection name
        val inputField = JTextField()
        val panel = JPanel()
        panel.add(JLabel("Type the connection name '$existingName' to confirm:"))
        panel.add(inputField)

        val result = JOptionPane.showConfirmDialog(
            null,
            panel,
            "Confirm Disable Read-Only (PRODUCTION)",
            JOptionPane.OK_CANCEL_OPTION,
            JOptionPane.WARNING_MESSAGE
        )

        if (result != JOptionPane.OK_OPTION) return false
        return inputField.text.trim() == existingName
    }
}
