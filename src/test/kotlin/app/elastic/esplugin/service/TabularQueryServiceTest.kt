package app.elastic.esplugin.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class TabularQueryServiceTest {

    @Test
    fun `parses ESQL columns and values`() {
        val svc = TabularQueryService()
        val json = """
            {
              "columns": [{"name": "host", "type": "keyword"}, {"name": "count", "type": "long"}],
              "values": [["web-1", 42], ["web-2", 17]]
            }
        """.trimIndent()
        val result = svc.parseTabularResponse(json, 12L)
        assertEquals(listOf("host", "count"), result.columns)
        assertEquals(listOf(listOf("web-1", "42"), listOf("web-2", "17")), result.rows)
        assertNull(result.cursor)
        assertEquals(12L, result.tookMs)
    }

    @Test
    fun `parses SQL rows and cursor`() {
        val svc = TabularQueryService()
        val json = """
            {
              "columns": [{"name": "status"}],
              "rows": [[200], [500]],
              "cursor": "abc123"
            }
        """.trimIndent()
        val result = svc.parseTabularResponse(json)
        assertEquals(listOf("status"), result.columns)
        assertEquals(listOf(listOf("200"), listOf("500")), result.rows)
        assertEquals("abc123", result.cursor)
    }
}
