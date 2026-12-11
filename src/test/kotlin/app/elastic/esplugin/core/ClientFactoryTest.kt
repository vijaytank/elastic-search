package app.elastic.esplugin.core

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.apache.http.util.EntityUtils
import org.elasticsearch.client.Request
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ClientFactoryTest {

    @Test
    fun `createRestClient sends Basic auth header even when skipVerify is true`() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"cluster_name":"test"}"""))
        server.start()
        try {
            val profile = ConnectionProfile(
                id = "p1",
                name = "local",
                urls = listOf(server.url("/").toString().trimEnd('/')),
                authType = AuthType.BASIC,
                username = "elastic",
                password = "secret",
                tls = TlsConfig(skipVerify = true)
            )
            val restClient = ClientFactory.createRestClient(profile)
            restClient.use { client ->
                val response = client.performRequest(Request("GET", "/"))
                assertEquals(200, response.statusLine.statusCode)
                EntityUtils.consumeQuietly(response.entity)
            }
            val recorded = server.takeRequest()
            val authHeader = recorded.getHeader("Authorization")
            assertTrue(authHeader != null && authHeader.startsWith("Basic "))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `createRestClient throws when URLs are empty`() {
        val profile = ConnectionProfile(id = "p2", name = "empty", urls = emptyList())
        assertThrows(IllegalArgumentException::class.java) {
            ClientFactory.createRestClient(profile)
        }
    }
}
