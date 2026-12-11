package app.elastic.esplugin.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class KqlTranslatorTest {

    @Test
    fun `translates empty KQL to match_all`() {
        val dsl = KqlTranslator.toQueryDsl("   ")
        assertTrue(dsl.has("match_all"))
    }

    @Test
    fun `translates boolean AND, NOT, wildcard, and range expressions`() {
        val dsl = KqlTranslator.toQueryDsl("status: 200 and latency >= 100 and not host: \"web-*\"")
        assertTrue(dsl.has("bool"))
        val must = dsl.get("bool").get("must")
        assertEquals(3, must.size())
        assertEquals("200", must[0].get("match_phrase").get("status").asText())
        assertEquals(100.0, must[1].get("range").get("latency").get("gte").asDouble())
        assertEquals("web-*", must[2].get("bool").get("must_not")[0].get("wildcard").get("host").asText())
    }

    @Test
    fun `translates exists and OR group`() {
        val dsl = KqlTranslator.toQueryDsl("user.id: * or status: (200 or 201)")
        assertTrue(dsl.has("bool"))
        val should = dsl.get("bool").get("should")
        assertEquals(2, should.size())
        assertEquals("user.id", should[0].get("exists").get("field").asText())
    }
}
