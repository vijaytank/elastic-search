package app.elastic.esplugin.editor

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue

class RequestParserTest {

    private val parser = RequestParser()

    @Test
    fun `parses a simple GET request`() {
        val content = "GET /index/_search\n{\n  \"query\": { \"match_all\": {} }\n}"
        val requests = parser.parse(content)

        assertEquals(1, requests.size)
        assertEquals("GET", requests[0].method)
        assertEquals("/index/_search", requests[0].path)
        assertTrue(requests[0].hasBody)
        assertEquals(1, requests[0].lineStart)
    }

    @Test
    fun `parses a request without body`() {
        val content = "GET /_cluster/health"
        val requests = parser.parse(content)

        assertEquals(1, requests.size)
        assertEquals("GET", requests[0].method)
        assertEquals("/_cluster/health", requests[0].path)
        assertTrue(!requests[0].hasBody)
    }

    @Test
    fun `parses multiple requests separated by blank lines`() {
        val content = """GET /index/_search
        {
          "query": { "match_all": {} }
        }

        GET /_cat/indices"""
        val requests = parser.parse(content)

        assertEquals(2, requests.size)
        assertEquals("GET", requests[0].method)
        assertEquals("/index/_search", requests[0].path)
        assertEquals("GET", requests[1].method)
        assertEquals("/_cat/indices", requests[1].path)
        assertTrue(!requests[1].hasBody)
    }

    @Test
    fun `parses requests separated by ### separator`() {
        val content = """GET /index/_search
        { "query": { "match_all": {} } }
        ###
        POST /index/_doc
        { "field": "value" }"""
        val requests = parser.parse(content)

        assertEquals(2, requests.size)
        assertEquals("GET", requests[0].method)
        assertEquals("POST", requests[1].method)
    }

    @Test
    fun `ignores comment lines`() {
        val content = """# This is a comment
        GET /index/_search
        // Another comment
        { "query": {} }"""
        val requests = parser.parse(content)

        assertEquals(1, requests.size)
        assertEquals(2, requests[0].comments.size)
        assertTrue(requests[0].comments.any { it.startsWith("#") })
        assertTrue(requests[0].comments.any { it.startsWith("//") })
    }

    @Test
    fun `detects bulk requests`() {
        val content = """POST /_bulk
        { "index": { "_index": "idx" } }
        { "field": "value1" }
        { "index": { "_index": "idx" } }
        { "field": "value2" }"""
        val requests = parser.parse(content)

        assertEquals(1, requests.size)
        assertTrue(requests[0].isBulk)
        assertEquals("POST", requests[0].method)
        assertEquals("/_bulk", requests[0].path)
    }

    @Test
    fun `supports all HTTP methods`() {
        val methods = listOf("GET", "POST", "PUT", "DELETE", "HEAD", "PATCH", "OPTIONS")
        val content = methods.joinToString("\n") { it + " /test" }
        val requests = parser.parse(content)

        assertEquals(7, requests.size)
        methods.forEachIndexed { index, method ->
            assertEquals(method, requests[index].method)
        }
    }

    @Test
    fun `handles empty content`() {
        val requests = parser.parse("")
        assertEquals(0, requests.size)
    }

    @Test
    fun `handles only comments`() {
        val requests = parser.parse("# comment 1\n# comment 2\n")
        assertEquals(0, requests.size)
    }

    @Test
    fun `requestLine combines method and path`() {
        val req = ParsedRequest(method = "GET", path = "/index/_search")
        assertEquals("GET /index/_search", req.requestLine)
    }

    @Test
    fun `requestLine is just method when no path`() {
        val req = ParsedRequest(method = "GET", path = "")
        assertEquals("GET", req.requestLine)
    }

    @Test
    fun `parses PUT request with mapping body`() {
        val content = """PUT /my-index/_mapping
        {
          "properties": {
            "title": { "type": "text" },
            "created": { "type": "date" }
          }
        }"""
        val requests = parser.parse(content)

        assertEquals(1, requests.size)
        assertEquals("PUT", requests[0].method)
        assertEquals("/my-index/_mapping", requests[0].path)
        assertTrue(requests[0].hasBody)
        assertTrue(requests[0].rawBody.contains("title"))
        assertTrue(requests[0].rawBody.contains("created"))
    }
}
