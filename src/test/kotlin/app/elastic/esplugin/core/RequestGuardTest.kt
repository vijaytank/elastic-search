package app.elastic.esplugin.core

import app.elastic.esplugin.editor.ParsedRequest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertEquals

class RequestGuardTest {

    private val guard = RequestGuard()

    @Test
    fun `allows GET cluster health on read-only connection`() {
        val profile = ConnectionProfile(readOnly = true)
        val request = ParsedRequest(method = "GET", path = "/_cluster/health")
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, request))
    }

    @Test
    fun `allows GET cat indices on read-only connection`() {
        val profile = ConnectionProfile(readOnly = true)
        val request = ParsedRequest(method = "GET", path = "/_cat/indices")
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, request))
    }

    @Test
    fun `allows GET my-index search on read-only connection`() {
        val profile = ConnectionProfile(readOnly = true)
        val request = ParsedRequest(method = "GET", path = "/my-index/_search")
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, request))
    }

    @Test
    fun `blocks DELETE on read-only connection`() {
        val profile = ConnectionProfile(readOnly = true)
        val request = ParsedRequest(method = "DELETE", path = "/my-index/_doc/1")
        assertEquals(RequestGuardResult.BLOCKED_READ_ONLY, guard.check(profile, request))
    }

    @Test
    fun `blocks POST my-index doc on read-only connection`() {
        val profile = ConnectionProfile(readOnly = true)
        val request = ParsedRequest(method = "POST", path = "/my-index/_doc")
        assertEquals(RequestGuardResult.BLOCKED_READ_ONLY, guard.check(profile, request))
    }

    @Test
    fun `allows everything on non-read-only connection`() {
        val profile = ConnectionProfile(readOnly = false)
        val request = ParsedRequest(method = "DELETE", path = "/my-index/_doc/1")
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, request))
    }

    @Test
    fun `detects destructive DELETE`() {
        val request = ParsedRequest(method = "DELETE", path = "/my-index/_doc/1")
        assertEquals(true, guard.isDestructive(request))
    }

    @Test
    fun `detects destructive _delete_by_query`() {
        val request = ParsedRequest(method = "POST", path = "/my-index/_delete_by_query")
        assertEquals(true, guard.isDestructive(request))
    }

    @Test
    fun `does not detect GET as destructive`() {
        val request = ParsedRequest(method = "GET", path = "/my-index/_search")
        assertEquals(false, guard.isDestructive(request))
    }

    @Test
    fun `getBlockReason returns message for blocked`() {
        val reason = guard.getBlockReason(RequestGuardResult.BLOCKED_READ_ONLY)
        assertEquals("Request is blocked: connection is read-only and this operation is not in the allowlist.", reason)
    }
}
