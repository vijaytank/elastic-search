package app.elastic.esplugin.core

import org.jdom.Element
import org.jdom.input.SAXBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ConnectionStateSerializerTest {

    private val serializer = ConnectionStateSerializer()

    @Test
    fun `serialize and deserialize round-trip preserves all non-secret fields`() {
        val original = ConnectionState()
        original.addProfile(
            ConnectionProfile(
                name = "test-cluster",
                urls = listOf("http://localhost:9200", "http://node2:9200"),
                authType = AuthType.BASIC,
                username = "elastic",
                tls = TlsConfig(skipVerify = true, caCertPath = "/path/to/ca.pem"),
                defaultHeaders = mapOf("X-Custom" to "value"),
                readOnly = true,
                environmentTag = EnvironmentTag.PROD
            )
        )

        val element = serializer.saveState(original)
        val loaded = serializer.loadState(element)

        val loadedProfile: ConnectionProfile = loaded.getProfile(original.profiles.first().id)!!
        assertEquals("test-cluster", loadedProfile.name)
        assertEquals(listOf("http://localhost:9200", "http://node2:9200"), loadedProfile.urls)
        assertEquals(AuthType.BASIC, loadedProfile.authType)
        assertEquals("elastic", loadedProfile.username)
        assertEquals(TlsConfig(skipVerify = true, caCertPath = "/path/to/ca.pem"), loadedProfile.tls)
        assertEquals(mapOf("X-Custom" to "value"), loadedProfile.defaultHeaders)
        assertTrue(loadedProfile.readOnly)
        assertEquals(EnvironmentTag.PROD, loadedProfile.environmentTag)
    }

    @Test
    fun `secrets are empty after deserialization (not stored in XML)`() {
        val original = ConnectionState()
        original.addProfile(
            ConnectionProfile(
                name = "secret-cluster",
                urls = listOf("http://localhost:9200"),
                authType = AuthType.BASIC,
                username = "elastic",
                password = "super-secret",
                apiKey = "api-key-secret",
                bearerToken = "bearer-secret"
            )
        )

        val element = serializer.saveState(original)
        val xml = element.toString()

        // Secrets must not appear in XML
        assertFalse(xml.contains("super-secret"))
        assertFalse(xml.contains("api-key-secret"))
        assertFalse(xml.contains("bearer-secret"))

        val loaded = serializer.loadState(element)
        val loadedProfile: ConnectionProfile = loaded.getProfile(original.profiles.first().id)!!
        assertEquals("", loadedProfile.password)
        assertEquals("", loadedProfile.apiKey)
        assertEquals("", loadedProfile.bearerToken)
    }

    @Test
    fun `empty profile list serializes and deserializes correctly`() {
        val state = ConnectionState()
        val element = serializer.saveState(state)
        val loaded = serializer.loadState(element)
        assertEquals(0, loaded.profiles.size)
    }

    @Test
    fun `multiple profiles preserve order and ids`() {
        val state = ConnectionState()
        val p1 = ConnectionProfile(name = "first", urls = listOf("http://a:9200"))
        val p2 = ConnectionProfile(name = "second", urls = listOf("http://b:9200"))
        state.addProfile(p1)
        state.addProfile(p2)

        val element = serializer.saveState(state)
        val loaded = serializer.loadState(element)

        assertEquals(2, loaded.profiles.size)
        assertEquals(p1.id, loaded.profiles[0].id)
        assertEquals(p2.id, loaded.profiles[1].id)
        assertEquals("first", loaded.profiles[0].name)
        assertEquals("second", loaded.profiles[1].name)
    }

    @Test
    fun `xml contains version attribute`() {
        val state = ConnectionState()
        val element = serializer.saveState(state)
        assertEquals("1", element.getAttributeValue("version"))
    }

    @Test
    fun `default readOnly false when attribute missing`() {
        val xml = """
            <state version="1">
                <profiles>
                    <profile id="test-id" name="test" authType="NONE" environmentTag="DEV">
                        <urls><url>http://localhost:9200</url></urls>
                        <defaultHeaders/>
                        <tls skipVerify="false"/>
                    </profile>
                </profiles>
            </state>
        """.trimIndent()

        @Suppress("DEPRECATION")
        val builder = SAXBuilder()
        val doc = builder.build(java.io.StringReader(xml))
        val element = doc.getRootElement()

        val loaded = serializer.loadState(element)
        val profile: ConnectionProfile = loaded.getProfile("test-id")!!
        assertFalse(profile.readOnly)
    }
}
