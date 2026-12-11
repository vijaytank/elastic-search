package app.elastic.esplugin.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SavedQueriesServiceTest {

    @Test
    fun `substitutes variables from active environment and preserves unknown vars`() {
        val svc = SavedQueriesService()
        svc.saveEnvironment(QueryEnvironment("prod", mutableMapOf("index" to "logs-2026", "size" to "50")))
        svc.setActiveEnvironment("prod")

        val resolved = svc.substituteVariables("/{{index}}/_search?size={{size}}&x={{unknown}}")
        assertEquals("/logs-2026/_search?size=50&x={{unknown}}", resolved)
    }

    @Test
    fun `persists state round-trip and toggles favorites`() {
        val svc = SavedQueriesService()
        val item = SavedQueryItem(
            id = "q1",
            name = "Errors",
            folder = "Logs",
            method = "POST",
            path = "/logs/_search",
            body = "{}",
            isFavorite = false
        )
        svc.saveQuery(item)
        svc.toggleFavorite("q1")
        assertTrue(svc.getFavorites().any { it.id == "q1" })

        val xml = svc.getState()
        val restored = SavedQueriesService()
        restored.loadState(xml)
        assertEquals(1, restored.getAllQueries().size)
        assertTrue(restored.getFavorites().any { it.name == "Errors" })
    }
}
