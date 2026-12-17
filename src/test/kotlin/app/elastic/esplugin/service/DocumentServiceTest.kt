package app.elastic.esplugin.service

import app.elastic.esplugin.core.AuthType
import app.elastic.esplugin.core.ConnectionProfile
import app.elastic.esplugin.core.DocumentSearchParams
import app.elastic.esplugin.core.QueryHistoryService
import app.elastic.esplugin.core.TlsConfig
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DocumentServiceTest {

    @Test
    fun `searchDocuments parses hits and records history without stream error`() {
        val server = MockWebServer()
        val body = """
            {
              "took": 5,
              "timed_out": false,
              "hits": {
                "total": { "value": 1, "relation": "eq" },
                "hits": [
                  {
                    "_index": "products",
                    "_id": "101",
                    "_version": 2,
                    "_seq_no": 7,
                    "_primary_term": 1,
                    "_source": { "title": "Elasticsearch Guide", "price": 42 },
                    "sort": [1700000000]
                  }
                ]
              }
            }
        """.trimIndent()
        server.enqueue(MockResponse().setResponseCode(200).setBody(body))
        server.start()
        try {
            QueryHistoryService.getInstance().clearAllHistory()
            val profile = ConnectionProfile(
                id = "doc-test-1",
                name = "local",
                urls = listOf(server.url("/").toString().trimEnd('/')),
                authType = AuthType.BASIC,
                username = "elastic",
                password = "changeme",
                tls = TlsConfig(skipVerify = true)
            )
            val service = DocumentService()
            val result = service.searchDocuments(profile, DocumentSearchParams(index = "products", size = 25))

            assertEquals(1L, result.total)
            assertEquals(5L, result.took)
            assertEquals(1, result.hits.size)
            val hit = result.hits.first()
            assertEquals("101", hit.id)
            assertEquals(7L, hit.seqNo)
            assertEquals(1L, hit.primaryTerm)
            assertEquals(listOf(1700000000L), hit.sortValues)
            assertEquals("Elasticsearch Guide", hit.source?.get("title")?.asText())

            val history = QueryHistoryService.getInstance().getHistoryForProfile("doc-test-1")
            assertEquals(1, history.size)
            assertEquals(200, history.first().statusCode)

            val recorded = server.takeRequest()
            assertTrue(recorded.getHeader("Authorization")?.startsWith("Basic ") == true)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `readOnly profile blocks create and delete before hitting network`() {
        val server = MockWebServer()
        server.start()
        try {
            val profile = ConnectionProfile(
                id = "ro-doc-1",
                name = "prod",
                urls = listOf(server.url("/").toString().trimEnd('/')),
                readOnly = true
            )
            val service = DocumentService()
            assertThrows(IllegalStateException::class.java) {
                service.createDocument(profile, "products", "1", mapOf("a" to 1))
            }
            assertThrows(IllegalStateException::class.java) {
                service.deleteDocument(profile, "products", "1")
            }
            assertEquals(0, server.requestCount)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `getDocument URL-encodes document id to prevent path injection`() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(200).setBody("{\"found\":false}"))
        server.start()
        try {
            val profile = ConnectionProfile(
                id = "enc-doc-1",
                name = "local",
                urls = listOf(server.url("/").toString().trimEnd('/'))
            )
            DocumentService().getDocument(profile, "products", "a/b?x=1#frag")
            val req = server.takeRequest()
            assertEquals("/products/_doc/a%2Fb%3Fx%3D1%23frag", req.path)
        } finally {
            server.shutdown()
        }
    }
}
