package app.elastic.esplugin.core

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertNotNull
import java.util.concurrent.TimeUnit

class QueryHistoryServiceTest {

    private val service = QueryHistoryService(maxEntries = 10)

    @Test
    fun `adds and retrieves history entries`() {
        service.add("profile-1", "GET", "/_cluster/health", "{}", 200, "{\"status\":\"green\"}")
        Thread.sleep(20)
        service.add("profile-1", "POST", "/my-index/_search", "{\"query\":{}}", 200, "{\"hits\":[]}")

        val entries = service.getHistoryForProfile("profile-1")
        assertEquals(2, entries.size)
        val methods = entries.map { it.method }.toSortedSet()
        assertEquals(setOf("GET", "POST"), methods)
        val paths = entries.map { it.path }.toSortedSet()
        assertEquals(setOf("/_cluster/health", "/my-index/_search"), paths)
    }

    @Test
    fun `returns entries newest first`() {
        service.add("p1", "GET", "/a", null, 200, null)
        Thread.sleep(10)
        service.add("p1", "GET", "/b", null, 200, null)
        Thread.sleep(10)
        service.add("p1", "GET", "/c", null, 200, null)

        val entries = service.getHistoryForProfile("p1")
        assertEquals(3, entries.size)
        assertEquals("/c", entries[0].path)
        assertEquals("/b", entries[1].path)
        assertEquals("/a", entries[2].path)
    }

    @Test
    fun `returns empty list for unknown profile`() {
        val entries = service.getHistoryForProfile("nonexistent")
        assertEquals(0, entries.size)
    }

    @Test
    fun `searches history by query text`() {
        service.add("p1", "GET", "/my-index/_search", "{\"query\":{\"match\":{\"title\":\"hello\"}}}", 200, null)
        service.add("p1", "POST", "/other-index/_doc", "{\"field\":\"value\"}", 200, null)

        val results = service.searchHistory("my-index")
        assertEquals(1, results.size)
        assertEquals("/my-index/_search", results[0].path)

        val results2 = service.searchHistory("hello")
        assertEquals(1, results2.size)
        assertEquals("GET", results2[0].method)
    }

    @Test
    fun `searches with profile filter`() {
        service.add("p1", "GET", "/index1/_search", null, 200, null)
        service.add("p2", "GET", "/index1/_search", null, 200, null)

        val p1Results = service.searchHistory("index1", "p1")
        assertEquals(1, p1Results.size)

        val p2Results = service.searchHistory("index1", "p2")
        assertEquals(1, p2Results.size)

        val allResults = service.searchHistory("index1")
        assertEquals(2, allResults.size)
    }

    @Test
    fun `evicts oldest entries when over capacity`() {
        val smallService = QueryHistoryService(maxEntries = 3)
        smallService.add("p1", "GET", "/a", null, 200, null)
        Thread.sleep(10)
        smallService.add("p1", "GET", "/b", null, 200, null)
        Thread.sleep(10)
        smallService.add("p1", "GET", "/c", null, 200, null)
        Thread.sleep(10)
        smallService.add("p1", "GET", "/d", null, 200, null)

        val entries = smallService.getHistoryForProfile("p1")
        assertEquals(3, entries.size)
        assertEquals("/d", entries[0].path)
        assertEquals("/c", entries[1].path)
        assertEquals("/b", entries[2].path)
        // /a should have been evicted
        assertFalse(entries.any { it.path == "/a" })
    }

    @Test
    fun `clears history for a profile`() {
        service.add("p1", "GET", "/a", null, 200, null)
        service.add("p1", "GET", "/b", null, 200, null)
        service.add("p2", "GET", "/c", null, 200, null)

        service.clearHistoryForProfile("p1")

        assertEquals(0, service.countForProfile("p1"))
        assertEquals(1, service.countForProfile("p2"))
    }

    @Test
    fun `clears all history`() {
        service.add("p1", "GET", "/a", null, 200, null)
        service.add("p2", "GET", "/b", null, 200, null)

        service.clearAllHistory()

        assertEquals(0, service.getAllHistory().size)
    }

    @Test
    fun `redacts secret fields in request body`() {
        service.add("p1", "POST", "/_security/_authenticate",
            "{\"username\":\"admin\",\"password\":\"secret123\",\"apiKey\":\"abc123\"}", 200, null)

        val entries = service.getHistoryForProfile("p1")
        val body = entries[0].body
        assertNotNull(body)
        assertFalse(body!!.contains("secret123"))
        assertFalse(body.contains("abc123"))
        assertTrue(body.contains("***REDACTED***"))
    }

    @Test
    fun `redacts secret fields in response body`() {
        service.add("p1", "POST", "/login", "{}", 200,
            "{\"token\":\"my-secret-token\",\"user\":\"admin\"}")

        val entries = service.getHistoryForProfile("p1")
        val responseBody = entries[0].responseBody
        assertNotNull(responseBody)
        assertFalse(responseBody!!.contains("my-secret-token"))
        assertTrue(responseBody.contains("***REDACTED***"))
    }

    @Test
    fun `handles null body gracefully`() {
        service.add("p1", "GET", "/_cluster/health", null, 200, null)
        val entries = service.getHistoryForProfile("p1")
        assertEquals(1, entries.size)
        assertNull(entries[0].body)
    }

    @Test
    fun `countForProfile returns correct count`() {
        assertEquals(0, service.countForProfile("p1"))
        service.add("p1", "GET", "/a", null, 200, null)
        service.add("p1", "GET", "/b", null, 200, null)
        assertEquals(2, service.countForProfile("p1"))
    }

    @Test
    fun `summary combines method and path`() {
        val entry = HistoryEntry(profileId = "p1", method = "GET", path = "/index/_search")
        assertEquals("GET /index/_search", entry.summary)
    }

    @Test
    fun `hasResponse is true when responseBody is present`() {
        val entryWithBody = HistoryEntry(profileId = "p1", method = "GET", path = "/a", responseBody = "{}")
        assertTrue(entryWithBody.hasResponse)

        val entryWithoutBody = HistoryEntry(profileId = "p1", method = "GET", path = "/a")
        assertFalse(entryWithoutBody.hasResponse)

        val entryWithNullBody = HistoryEntry(profileId = "p1", method = "GET", path = "/a", responseBody = null)
        assertFalse(entryWithNullBody.hasResponse)
    }

    @Test
    fun `redacts authorization header field`() {
        service.add("p1", "GET", "/_cluster/health",
            "{\"Authorization\":\"Bearer token123\"}", 200, null)

        val entries = service.getHistoryForProfile("p1")
        val body = entries[0].body
        assertNotNull(body)
        assertFalse(body!!.contains("token123"))
        assertTrue(body.contains("***REDACTED***"))
    }

    @Test
    fun `blocked field defaults to false`() {
        service.add("p1", "GET", "/_cluster/health", "{}", 200, null)
        val entries = service.getHistoryForProfile("p1")
        assertFalse(entries[0].blocked)
    }

    @Test
    fun `blocked field can be set to true`() {
        service.add("p1", "POST", "/my-index/_doc", "{}", 0, null, blocked = true)
        val entries = service.getHistoryForProfile("p1")
        assertEquals(1, entries.size)
        assertTrue(entries[0].blocked)
        assertEquals(0, entries[0].statusCode)
    }
}
