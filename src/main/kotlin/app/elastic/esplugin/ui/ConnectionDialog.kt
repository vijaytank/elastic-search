package app.elastic.esplugin.ui

import app.elastic.esplugin.core.AuthType
import app.elastic.esplugin.core.AwsSigV4Config
import app.elastic.esplugin.core.CloudIdParser
import app.elastic.esplugin.core.ConnectionProfile
import app.elastic.esplugin.core.ConnectionService
import app.elastic.esplugin.core.EngineType
import app.elastic.esplugin.core.EnvironmentTag
import app.elastic.esplugin.core.SshAuthMethod
import app.elastic.esplugin.core.SshTunnelConfig
import app.elastic.esplugin.core.TlsConfig
import app.elastic.esplugin.settings.PasswordSafeService
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.ui.Messages
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.FormBuilder
import java.awt.BorderLayout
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
@Suppress("MagicNumber", "LongMethod", "TooGenericExceptionCaught")
class ConnectionDialog(
    project: Project,
    private val profile: ConnectionProfile? = null
) : DialogWrapper(project, true) {

    private val isEdit = profile != null

    // UI fields
    private val nameField = JTextField()
    private val engineCombo = JComboBox<EngineType>(EngineType.values())
    private val cloudIdField = JTextField()
    private val urlsField = JTextArea(3, 40)
    private val authCombo = JComboBox<AuthType>(AuthType.values())
    private val usernameField = JTextField()
    private val passwordField = JPasswordField()
    private val apiKeyField = JPasswordField()
    private val bearerTokenField = JPasswordField()
    private val awsAccessKeyField = JPasswordField()
    private val awsSecretKeyField = JPasswordField()
    private val awsSessionTokenField = JPasswordField()
    private val awsRegionField = JTextField("us-east-1")
    private val awsServiceCombo = JComboBox(arrayOf("es", "aoss"))
    private val sshEnabledCheck = JCheckBox("Enable SSH tunnel")
    private val sshHostField = JTextField()
    private val sshPortField = JTextField("22")
    private val sshUserField = JTextField()
    private val sshAuthCombo = JComboBox<SshAuthMethod>(SshAuthMethod.values())
    private val sshKeyPathField = JTextField()
    private val sshPasswordField = JPasswordField()
    private val sshPassphraseField = JPasswordField()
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
        engineCombo.selectedItem = profile?.engineType ?: EngineType.AUTO
        cloudIdField.text = profile?.cloudId ?: ""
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
        awsAccessKeyField.text = profile?.awsConfig?.accessKey ?: ""
        awsSecretKeyField.text = profile?.awsConfig?.secretKey ?: ""
        awsSessionTokenField.text = profile?.awsConfig?.sessionToken ?: ""
        awsRegionField.text = profile?.awsConfig?.region ?: "us-east-1"
        awsServiceCombo.selectedItem = profile?.awsConfig?.service ?: "es"
        sshEnabledCheck.isSelected = profile?.sshTunnel?.enabled ?: false
        sshHostField.text = profile?.sshTunnel?.host ?: ""
        sshPortField.text = (profile?.sshTunnel?.port ?: 22).toString()
        sshUserField.text = profile?.sshTunnel?.username ?: ""
        sshAuthCombo.selectedItem = profile?.sshTunnel?.authMethod ?: SshAuthMethod.PRIVATE_KEY
        sshKeyPathField.text = profile?.sshTunnel?.privateKeyPath ?: ""
        sshPasswordField.text = profile?.sshTunnel?.password ?: ""
        sshPassphraseField.text = profile?.sshTunnel?.passphrase ?: ""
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
        builder.addLabeledComponent("Engine:", engineCombo, 1, false)

        val parseCloudBtn = JButton("Parse Cloud ID").apply {
            addActionListener {
                try {
                    val endpoints = CloudIdParser.parse(cloudIdField.text)
                    if (nameField.text.isBlank()) nameField.text = endpoints.clusterName
                    urlsField.text = endpoints.elasticsearchUrl
                } catch (ex: Exception) {
                    Messages.showWarningDialog(ex.message ?: "Invalid Cloud ID", "Cloud ID")
                }
            }
        }
        val cloudRow = JPanel(BorderLayout(4, 0)).apply {
            add(cloudIdField, BorderLayout.CENTER)
            add(parseCloudBtn, BorderLayout.EAST)
        }
        builder.addLabeledComponent("Elastic Cloud ID:", cloudRow, 1, false)

        val urlsScroll = JBScrollPane(urlsField).apply {
            preferredSize = Dimension(420, 64)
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
        val awsCard = FormBuilder()
            .addLabeledComponent("AWS Access Key:", awsAccessKeyField, 1, false)
            .addLabeledComponent("AWS Secret Key:", awsSecretKeyField, 1, false)
            .addLabeledComponent("Session Token (optional):", awsSessionTokenField, 1, false)
            .addLabeledComponent("AWS Region:", awsRegionField, 1, false)
            .addLabeledComponent("AWS Service:", awsServiceCombo, 1, false)
            .panel
        val noneCard = JPanel()

        authCardsPanel.add(noneCard, AuthType.NONE.name)
        authCardsPanel.add(basicCard, AuthType.BASIC.name)
        authCardsPanel.add(apiKeyCard, AuthType.API_KEY.name)
        authCardsPanel.add(bearerCard, AuthType.BEARER.name)
        authCardsPanel.add(awsCard, AuthType.AWS_SIGV4.name)
        initAuthFieldVisibility()

        builder.addComponent(authCardsPanel, 1)

        val sshPanel = FormBuilder()
            .addLabeledComponent("SSH Host:", sshHostField, 1, false)
            .addLabeledComponent("SSH Port:", sshPortField, 1, false)
            .addLabeledComponent("SSH User:", sshUserField, 1, false)
            .addLabeledComponent("SSH Auth:", sshAuthCombo, 1, false)
            .addLabeledComponent("Private Key Path:", sshKeyPathField, 1, false)
            .addLabeledComponent("Key Passphrase:", sshPassphraseField, 1, false)
            .addLabeledComponent("SSH Password:", sshPasswordField, 1, false)
            .panel
        sshPanel.isVisible = sshEnabledCheck.isSelected
        sshEnabledCheck.addActionListener {
            sshPanel.isVisible = sshEnabledCheck.isSelected
            sshPanel.revalidate()
        }

        builder.addLabeledComponent("SSH Tunnel:", sshEnabledCheck, 1, false)
        builder.addComponent(sshPanel, 1)
        builder.addLabeledComponent("Skip TLS verification:", skipVerifyCheck, 1, false)
        builder.addLabeledComponent("Custom CA cert path:", caCertPathField, 1, false)
        builder.addLabeledComponent("Read-only:", readOnlyCheck, 1, false)
        builder.addLabeledComponent("Environment:", envCombo, 1, false)

        return JBScrollPane(builder.panel).apply {
            preferredSize = Dimension(520, 520)
        }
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
        val engineType = engineCombo.selectedItem as EngineType
        val cloudId = cloudIdField.text.trim().takeIf { it.isNotEmpty() }
        val username = (usernameField.text ?: "").trim()
        val password = String(passwordField.password)
        val apiKey = String(apiKeyField.password)
        val bearerToken = String(bearerTokenField.password)
        val awsAccessKey = String(awsAccessKeyField.password)
        val awsSecretKey = String(awsSecretKeyField.password)
        val awsSessionToken = String(awsSessionTokenField.password)
        val awsConfig = AwsSigV4Config(
            accessKey = awsAccessKey,
            secretKey = awsSecretKey,
            sessionToken = awsSessionToken,
            region = awsRegionField.text.trim().ifEmpty { "us-east-1" },
            service = awsServiceCombo.selectedItem as? String ?: "es"
        )
        val sshPassword = String(sshPasswordField.password)
        val sshPassphrase = String(sshPassphraseField.password)
        val sshTunnel = SshTunnelConfig(
            enabled = sshEnabledCheck.isSelected,
            host = sshHostField.text.trim(),
            port = sshPortField.text.trim().toIntOrNull() ?: 22,
            username = sshUserField.text.trim(),
            authMethod = sshAuthCombo.selectedItem as? SshAuthMethod ?: SshAuthMethod.PRIVATE_KEY,
            privateKeyPath = sshKeyPathField.text.trim(),
            password = sshPassword,
            passphrase = sshPassphrase
        )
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
            environmentTag = envTag,
            engineType = engineType,
            cloudId = cloudId,
            awsConfig = awsConfig,
            sshTunnel = sshTunnel
        )

        ConnectionService.getInstance().addOrUpdateProfile(updatedProfile)

        // Store secrets in PasswordSafe
        val ps = PasswordSafeService.getInstance()
        ps.store(updatedProfile.id, "password", password)
        ps.store(updatedProfile.id, "apiKey", apiKey)
        ps.store(updatedProfile.id, "bearerToken", bearerToken)
        ps.store(updatedProfile.id, "awsAccessKey", awsAccessKey)
        ps.store(updatedProfile.id, "awsSecretKey", awsSecretKey)
        ps.store(updatedProfile.id, "awsSessionToken", awsSessionToken)
        ps.store(updatedProfile.id, "sshPassword", sshPassword)
        ps.store(updatedProfile.id, "sshPassphrase", sshPassphrase)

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
