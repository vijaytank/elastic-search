package app.elastic.esplugin.core

import app.elastic.esplugin.editor.ParsedRequest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue

class RequestGuardTest {

    private val guard = RequestGuard()

    // ------------------------------------------------------------------
    // Non-read-only connections: everything allowed
    // ------------------------------------------------------------------

    @Test
    fun `allows everything on non-read-only connection GET`() {
        val profile = ConnectionProfile(readOnly = false)
        val request = ParsedRequest(method = "GET", path = "/_cluster/health")
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, request))
    }

    @Test
    fun `allows everything on non-read-only connection DELETE`() {
        val profile = ConnectionProfile(readOnly = false)
        val request = ParsedRequest(method = "DELETE", path = "/my-index/_doc/1")
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, request))
    }

    @Test
    fun `allows everything on non-read-only connection PUT`() {
        val profile = ConnectionProfile(readOnly = false)
        val request = ParsedRequest(method = "PUT", path = "/my-index")
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, request))
    }

    @Test
    fun `allows everything on non-read-only connection POST`() {
        val profile = ConnectionProfile(readOnly = false)
        val request = ParsedRequest(method = "POST", path = "/my-index/_doc")
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, request))
    }

    @Test
    fun `allows everything on non-read-only connection POST _bulk`() {
        val profile = ConnectionProfile(readOnly = false)
        val request = ParsedRequest(method = "POST", path = "/my-index/_bulk")
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, request))
    }

    // ------------------------------------------------------------------
    // Read-only: GET on any path -> ALLOWED
    // ------------------------------------------------------------------

    @Test
    fun `read-only allows GET root`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("GET", "/")))
    }

    @Test
    fun `read-only allows GET cluster health`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("GET", "/_cluster/health")))
    }

    @Test
    fun `read-only allows GET cluster stats`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("GET", "/_cluster/stats")))
    }

    @Test
    fun `read-only allows GET cluster settings`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("GET", "/_cluster/settings")))
    }

    @Test
    fun `read-only allows GET cluster nodes`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("GET", "/_cluster/nodes")))
    }

    @Test
    fun `read-only allows GET nodes`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("GET", "/_nodes")))
    }

    @Test
    fun `read-only allows GET cat indices`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("GET", "/_cat/indices")))
    }

    @Test
    fun `read-only allows GET cat nodes`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("GET", "/_cat/nodes")))
    }

    @Test
    fun `read-only allows GET cat aliases`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("GET", "/_cat/aliases")))
    }

    @Test
    fun `read-only allows GET cat data_streams`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("GET", "/_cat/data_streams")))
    }

    @Test
    fun `read-only allows GET cat master`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("GET", "/_cat/master")))
    }

    @Test
    fun `read-only allows GET document`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("GET", "/my-index/_doc/1")))
    }

    @Test
    fun `read-only allows GET document source`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("GET", "/my-index/_source/1")))
    }

    @Test
    fun `read-only allows GET index exists HEAD equivalent`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("GET", "/my-index")))
    }

    @Test
    fun `read-only allows GET with query string`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("GET", "/_cat/indices?v=true")))
    }

    // ------------------------------------------------------------------
    // Read-only: HEAD on any path -> ALLOWED
    // ------------------------------------------------------------------

    @Test
    fun `read-only allows HEAD any path`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("HEAD", "/my-index")))
    }

    @Test
    fun `read-only allows HEAD root`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("HEAD", "/")))
    }

    // ------------------------------------------------------------------
    // Read-only: POST/GET to read-only endpoints -> ALLOWED
    // ------------------------------------------------------------------

    @Test
    fun `read-only allows POST index search`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("POST", "/my-index/_search")))
    }

    @Test
    fun `read-only allows GET index search`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("GET", "/my-index/_search")))
    }

    @Test
    fun `read-only allows POST root search`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("POST", "/_search")))
    }

    @Test
    fun `read-only allows POST count`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("POST", "/my-index/_count")))
    }

    @Test
    fun `read-only allows GET count`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("GET", "/my-index/_count")))
    }

    @Test
    fun `read-only allows POST msearch`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("POST", "/_msearch")))
    }

    @Test
    fun `read-only allows GET mget`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("GET", "/_mget")))
    }

    @Test
    fun `read-only allows POST validate_per_query`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("POST", "/my-index/_validate/query")))
    }

    @Test
    fun `read-only allows POST explain`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("POST", "/my-index/_explain/1")))
    }

    @Test
    fun `read-only allows POST field_caps`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("POST", "/my-index/_field_caps")))
    }

    @Test
    fun `read-only allows POST analyze`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("POST", "/my-index/_analyze")))
    }

    @Test
    fun `read-only allows POST sql`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("POST", "/_sql")))
    }

    @Test
    fun `read-only allows POST sql_per_translate`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("POST", "/_sql/translate")))
    }

    @Test
    fun `read-only allows GET sql_per_translate`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("GET", "/_sql/translate")))
    }

    @Test
    fun `read-only allows POST _query (ES|QL)`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("POST", "/_query")))
    }

    @Test
    fun `read-only allows POST terms_enum`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("POST", "/my-index/_terms_enum")))
    }

    @Test
    fun `read-only allows POST rank_eval`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("POST", "/_rank_eval")))
    }

    @Test
    fun `read-only allows POST mtermvectors`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("POST", "/_mtermvectors")))
    }

    @Test
    fun `read-only allows POST termvectors`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("POST", "/my-index/_termvectors")))
    }

    @Test
    fun `read-only allows POST _pit`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("POST", "/_pit")))
    }

    @Test
    fun `read-only allows POST _search_per_scroll`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("POST", "/_search/scroll")))
    }

    // ------------------------------------------------------------------
    // Read-only: blocked operations -> BLOCKED_READ_ONLY
    // ------------------------------------------------------------------

    @Test
    fun `read-only blocks PUT index`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.BLOCKED_READ_ONLY, guard.check(profile, ParsedRequest("PUT", "/my-index")))
    }

    @Test
    fun `read-only blocks DELETE document`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.BLOCKED_READ_ONLY, guard.check(profile, ParsedRequest("DELETE", "/my-index/_doc/1")))
    }

    @Test
    fun `read-only blocks POST document create`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.BLOCKED_READ_ONLY, guard.check(profile, ParsedRequest("POST", "/my-index/_doc")))
    }

    @Test
    fun `read-only blocks POST _bulk`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.BLOCKED_READ_ONLY, guard.check(profile, ParsedRequest("POST", "/my-index/_bulk")))
    }

    @Test
    fun `read-only blocks POST _update`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.BLOCKED_READ_ONLY, guard.check(profile, ParsedRequest("POST", "/my-index/_update/1")))
    }

    @Test
    fun `read-only blocks POST _delete_by_query`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.BLOCKED_READ_ONLY, guard.check(profile, ParsedRequest("POST", "/my-index/_delete_by_query")))
    }

    @Test
    fun `read-only blocks POST _update_by_query`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.BLOCKED_READ_ONLY, guard.check(profile, ParsedRequest("POST", "/my-index/_update_by_query")))
    }

    @Test
    fun `read-only blocks POST _reindex`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.BLOCKED_READ_ONLY, guard.check(profile, ParsedRequest("POST", "/_reindex")))
    }

    @Test
    fun `read-only blocks DELETE _delete_by_query`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.BLOCKED_READ_ONLY, guard.check(profile, ParsedRequest("DELETE", "/my-index/_delete_by_query")))
    }

    @Test
    fun `read-only blocks POST _pit on non-root path`() {
        val profile = ConnectionProfile(readOnly = true)
        // _pit is only allowed at root level, /my-index/_pit is not
        assertEquals(RequestGuardResult.BLOCKED_READ_ONLY, guard.check(profile, ParsedRequest("POST", "/my-index/_pit")))
    }

    @Test
    fun `read-only blocks POST _search_per_scroll on non-root path`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.BLOCKED_READ_ONLY, guard.check(profile, ParsedRequest("POST", "/my-index/_search/scroll")))
    }

    // ------------------------------------------------------------------
    // Path normalization: strip query string
    // ------------------------------------------------------------------

    @Test
    fun `normalization strips query string from search`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("POST", "/my-index/_search?q=foo&bar=baz")))
    }

    @Test
    fun `normalization strips query string from blocked path still blocked`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.BLOCKED_READ_ONLY, guard.check(profile, ParsedRequest("POST", "/my-index/_doc?refresh=true")))
    }

    // ------------------------------------------------------------------
    // Path normalization: URL-decode
    // ------------------------------------------------------------------

    @Test
    fun `normalization url-decodes underscore path`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("GET", "/%5Fsearch")))
    }

    @Test
    fun `normalization url-decodes blocked path still blocked`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.BLOCKED_READ_ONLY, guard.check(profile, ParsedRequest("DELETE", "/%5Fdoc%2F1")))
    }

    // ------------------------------------------------------------------
    // Path normalization: collapse //
    // ------------------------------------------------------------------

    @Test
    fun `normalization collapses double slash`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("GET", "//_cluster/health")))
    }

    @Test
    fun `normalization collapses double slash in blocked path`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.BLOCKED_READ_ONLY, guard.check(profile, ParsedRequest("POST", "//my-index/_doc")))
    }

    @Test
    fun `normalization bypass attempt double-slash-bulk is blocked`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.BLOCKED_READ_ONLY, guard.check(profile, ParsedRequest("POST", "//_bulk")))
    }

    // ------------------------------------------------------------------
    // Path normalization: lowercase method
    // ------------------------------------------------------------------

    @Test
    fun `normalization lowercases method get`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("get", "/_cluster/health")))
    }

    @Test
    fun `normalization lowercases method post`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("post", "/my-index/_search")))
    }

    @Test
    fun `normalization lowercases method delete blocked`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.BLOCKED_READ_ONLY, guard.check(profile, ParsedRequest("DeLeTe", "/my-index/_doc/1")))
    }

    // ------------------------------------------------------------------
    // Bypass attempts
    // ------------------------------------------------------------------

    @Test
    fun `bypass path trick idx_doc_1_query_search is blocked`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.BLOCKED_READ_ONLY, guard.check(profile, ParsedRequest("POST", "/idx/_doc/1?x=_search")))
    }

    @Test
    fun `bypass trailing slash on delete is blocked`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.BLOCKED_READ_ONLY, guard.check(profile, ParsedRequest("DELETE", "/my-index/_doc/1/")))
    }

    @Test
    fun `bypass mixed case path on blocked op`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.BLOCKED_READ_ONLY, guard.check(profile, ParsedRequest("PoSt", "/My-Index/_Doc")))
    }

    // ------------------------------------------------------------------
    // Empty/malformed requests -> BLOCKED_NOT_ALLOWLISTED
    // ------------------------------------------------------------------

    @Test
    fun `empty method is blocked not allowlisted`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.BLOCKED_NOT_ALLOWLISTED, guard.check(profile, ParsedRequest(method = "", path = "/_search")))
    }

    @Test
    fun `empty path is blocked not allowlisted`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.BLOCKED_NOT_ALLOWLISTED, guard.check(profile, ParsedRequest(method = "GET", path = "")))
    }

    // ------------------------------------------------------------------
    // Index-level read-only endpoints
    // ------------------------------------------------------------------

    @Test
    fun `read-only allows index-level _search`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("POST", "/logs-*/_search")))
    }

    @Test
    fun `read-only allows index-level _count`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.ALLOWED, guard.check(profile, ParsedRequest("GET", "/logs-*/_count")))
    }

    @Test
    fun `read-only blocks POST index-level _mapping (not in allowlist)`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.BLOCKED_READ_ONLY, guard.check(profile, ParsedRequest("POST", "/my-index/_mapping")))
    }

    @Test
    fun `read-only blocks POST index-level _settings (not in allowlist)`() {
        val profile = ConnectionProfile(readOnly = true)
        assertEquals(RequestGuardResult.BLOCKED_READ_ONLY, guard.check(profile, ParsedRequest("POST", "/my-index/_settings")))
    }

    // ------------------------------------------------------------------
    // isDestructive
    // ------------------------------------------------------------------

    @Test
    fun `isDestructive detects DELETE`() {
        assertTrue(guard.isDestructive(ParsedRequest("DELETE", "/my-index/_doc/1")))
    }

    @Test
    fun `isDestructive detects POST _delete_by_query`() {
        assertTrue(guard.isDestructive(ParsedRequest("POST", "/my-index/_delete_by_query")))
    }

    @Test
    fun `isDestructive detects PUT`() {
        assertTrue(guard.isDestructive(ParsedRequest("PUT", "/my-index")))
    }

    @Test
    fun `isDestructive does not flag GET`() {
        assertFalse(guard.isDestructive(ParsedRequest("GET", "/my-index/_search")))
    }

    @Test
    fun `isDestructive does not flag POST _search`() {
        assertFalse(guard.isDestructive(ParsedRequest("POST", "/my-index/_search")))
    }

    @Test
    fun `isDestructive detects POST _bulk`() {
        assertTrue(guard.isDestructive(ParsedRequest("POST", "/my-index/_bulk")))
    }

    // ------------------------------------------------------------------
    // getBlockReason
    // ------------------------------------------------------------------

    @Test
    fun `getBlockReason blocked read-only`() {
        val reason = guard.getBlockReason(RequestGuardResult.BLOCKED_READ_ONLY)
        assertEquals("Request is blocked: connection is read-only and this operation is not in the allowlist.", reason)
    }

    @Test
    fun `getBlockReason blocked not allowlisted`() {
        val reason = guard.getBlockReason(RequestGuardResult.BLOCKED_NOT_ALLOWLISTED)
        assertEquals("Request is blocked: operation is not in the read-only allowlist.", reason)
    }

    @Test
    fun `getBlockReason allowed`() {
        val reason = guard.getBlockReason(RequestGuardResult.ALLOWED)
        assertEquals("Request is allowed.", reason)
    }
}
