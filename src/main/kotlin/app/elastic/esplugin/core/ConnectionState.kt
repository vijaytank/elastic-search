package app.elastic.esplugin.core

import org.jdom.Element
import org.jdom.JDOMException

/**
 * In-memory holder for Elasticsearch connection profiles.
 *
 * Serialization is handled by [ConnectionStateSerializer] (JDOM-based) so that
 * secret fields never appear in XML state. [ConnectionService] is the
 * [com.intellij.openapi.components.PersistentStateComponent] that bridges this
 * holder to IntelliJ's persistence mechanism.
 */
class ConnectionState {

    var profiles: MutableList<ConnectionProfile> = mutableListOf()

    fun getProfile(id: String): ConnectionProfile? =
        profiles.find { it.id == id }

    fun addProfile(profile: ConnectionProfile) {
        profiles.removeAll { it.id == profile.id }
        profiles.add(profile)
    }

    fun removeProfile(id: String) {
        profiles.removeAll { it.id == id }
    }

    fun updateProfile(profile: ConnectionProfile) {
        addProfile(profile)
    }
}

/**
 * JDOM-based state storage so the plugin can control serialization of [ConnectionProfile].
 * This avoids leaking secret fields into the XML state file.
 */
class ConnectionStateSerializer {

    companion object {
        const val STATE_VERSION = 1
    }

    fun loadState(element: Element): ConnectionState {
        val state = ConnectionState()
        val profilesElement = element.getChild("profiles")
            ?: return state

        val profileElements = profilesElement.getChildren("profile")
        for (pe in profileElements) {
            val profile = deserializeProfile(pe)
            if (profile != null) {
                state.addProfile(profile)
            }
        }
        return state
    }

    fun saveState(state: ConnectionState): Element {
        val element = Element("state")
        element.setAttribute("version", STATE_VERSION.toString())

        val profilesElement = Element("profiles")
        for (profile in state.profiles) {
            profilesElement.addContent(serializeProfile(profile))
        }
        element.addContent(profilesElement)

        return element
    }

    private fun serializeProfile(p: ConnectionProfile): Element {
        val el = Element("profile")
        el.setAttribute("id", p.id)
        el.setAttribute("name", p.name)
        el.setAttribute("authType", p.authType.name)
        el.setAttribute("readOnly", p.readOnly.toString())
        el.setAttribute("environmentTag", p.environmentTag.name)

        val urlsEl = Element("urls")
        for (url in p.urls) {
            val u = Element("url")
            u.setText(url)
            urlsEl.addContent(u)
        }
        el.addContent(urlsEl)

        val headersEl = Element("defaultHeaders")
        for ((k, v) in p.defaultHeaders) {
            val h = Element("header")
            h.setAttribute("key", k)
            h.setAttribute("value", v)
            headersEl.addContent(h)
        }
        el.addContent(headersEl)

        val tlsEl = Element("tls")
        tlsEl.setAttribute("skipVerify", p.tls.skipVerify.toString())
        p.tls.caCertPath?.let { tlsEl.setAttribute("caCertPath", it) }
        el.addContent(tlsEl)

        el.setAttribute("username", p.username)
        el.setAttribute("engineType", p.engineType.name)
        p.cloudId?.takeIf { it.isNotBlank() }?.let { el.setAttribute("cloudId", it) }

        val awsEl = Element("aws")
        awsEl.setAttribute("region", p.awsConfig.region)
        awsEl.setAttribute("service", p.awsConfig.service)
        el.addContent(awsEl)

        val sshEl = Element("ssh")
        sshEl.setAttribute("enabled", p.sshTunnel.enabled.toString())
        sshEl.setAttribute("host", p.sshTunnel.host)
        sshEl.setAttribute("port", p.sshTunnel.port.toString())
        sshEl.setAttribute("username", p.sshTunnel.username)
        sshEl.setAttribute("authMethod", p.sshTunnel.authMethod.name)
        sshEl.setAttribute("privateKeyPath", p.sshTunnel.privateKeyPath)
        el.addContent(sshEl)

        return el
    }

    @Suppress("LongMethod", "CyclomaticComplexMethod")
    @Throws(JDOMException::class)
    private fun deserializeProfile(el: Element): ConnectionProfile? {
        val id = el.getAttributeValue("id") ?: return null
        val name = el.getAttributeValue("name") ?: ""
        val authType = AuthType.valueOf(el.getAttributeValue("authType") ?: "NONE")
        val readOnly = el.getAttributeValue("readOnly")?.toBoolean() ?: false
        val environmentTag =
            EnvironmentTag.valueOf(el.getAttributeValue("environmentTag") ?: "DEV")

        val urls = el.getChild("urls")
            ?.getChildren("url")
            ?.map { it.getTextTrim() }
            ?: emptyList()

        val defaultHeaders = el.getChild("defaultHeaders")
            ?.getChildren("header")
            ?.associate { h -> h.getAttributeValue("key") to h.getAttributeValue("value") }
            ?: emptyMap()

        val tlsEl = el.getChild("tls")
        val tls = TlsConfig(
            skipVerify = tlsEl?.getAttributeValue("skipVerify")?.toBoolean() ?: false,
            caCertPath = tlsEl?.getAttributeValue("caCertPath")
        )

        val username = el.getAttributeValue("username") ?: ""
        val engineType = el.getAttributeValue("engineType")
            ?.let { runCatching { EngineType.valueOf(it) }.getOrNull() }
            ?: EngineType.AUTO
        val cloudId = el.getAttributeValue("cloudId")

        val awsEl = el.getChild("aws")
        val awsConfig = AwsSigV4Config(
            region = awsEl?.getAttributeValue("region") ?: "us-east-1",
            service = awsEl?.getAttributeValue("service") ?: "es"
        )

        val sshEl = el.getChild("ssh")
        val sshTunnel = SshTunnelConfig(
            enabled = sshEl?.getAttributeValue("enabled")?.toBoolean() ?: false,
            host = sshEl?.getAttributeValue("host") ?: "",
            port = sshEl?.getAttributeValue("port")?.toIntOrNull() ?: 22,
            username = sshEl?.getAttributeValue("username") ?: "",
            authMethod = sshEl?.getAttributeValue("authMethod")
                ?.let { runCatching { SshAuthMethod.valueOf(it) }.getOrNull() }
                ?: SshAuthMethod.PRIVATE_KEY,
            privateKeyPath = sshEl?.getAttributeValue("privateKeyPath") ?: ""
        )

        return ConnectionProfile(
            id = id,
            name = name,
            urls = urls,
            authType = authType,
            username = username,
            password = "", // secret: loaded from PasswordSafe separately
            apiKey = "",   // secret: loaded from PasswordSafe separately
            bearerToken = "", // secret: loaded from PasswordSafe separately
            tls = tls,
            defaultHeaders = defaultHeaders,
            readOnly = readOnly,
            environmentTag = environmentTag,
            engineType = engineType,
            cloudId = cloudId,
            awsConfig = awsConfig,
            sshTunnel = sshTunnel
        )
    }
}
