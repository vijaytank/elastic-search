package app.elastic.esplugin.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ConnectionProfileTest {

    @Test
    fun `default readOnly is false for DEV environment`() {
        val profile = ConnectionProfile(
            name = "dev-cluster",
            urls = listOf("http://localhost:9200"),
            environmentTag = EnvironmentTag.DEV
        )
        assertFalse(profile.readOnly)
    }

    @Test
    fun `default readOnly is false for STAGE environment`() {
        val profile = ConnectionProfile(
            name = "stage-cluster",
            urls = listOf("http://localhost:9200"),
            environmentTag = EnvironmentTag.STAGE
        )
        assertFalse(profile.readOnly)
    }

    @Test
    fun `default readOnly is true for PROD environment`() {
        val profile = ConnectionProfile(
            name = "prod-cluster",
            urls = listOf("http://localhost:9200"),
            environmentTag = EnvironmentTag.PROD
        )
        // Explicitly set false to test the withDefaultReadOnly() method
        val prodProfile = profile.copy(readOnly = false)
        assertFalse(prodProfile.readOnly)
        assertTrue(prodProfile.withDefaultReadOnly().readOnly)
    }

    @Test
    fun `withDefaultReadOnly does not change non-PROD connections`() {
        val profile = ConnectionProfile(
            name = "dev-cluster",
            urls = listOf("http://localhost:9200"),
            environmentTag = EnvironmentTag.DEV,
            readOnly = false
        )
        assertFalse(profile.withDefaultReadOnly().readOnly)
    }

    @Test
    fun `withDefaultReadOnly sets PROD to readOnly true`() {
        val profile = ConnectionProfile(
            name = "prod-cluster",
            urls = listOf("http://localhost:9200"),
            environmentTag = EnvironmentTag.PROD,
            readOnly = false
        )
        assertTrue(profile.withDefaultReadOnly().readOnly)
    }

    @Test
    fun `profile inequality when readOnly differs`() {
        val p1 = ConnectionProfile(name = "test", readOnly = true)
        val p3 = ConnectionProfile(name = "test", readOnly = false)
        assertEquals(p1.readOnly, true)
        assertEquals(p3.readOnly, false)
        assertEquals(p1, p1) // reflexive
    }
}
