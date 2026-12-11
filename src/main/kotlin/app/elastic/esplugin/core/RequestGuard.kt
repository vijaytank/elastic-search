package app.elastic.esplugin.core

import app.elastic.esplugin.editor.ParsedRequest
import java.net.URLDecoder

/**
 * Result of checking a request against the read-only allowlist.
 */
enum class RequestGuardResult {
    /** Request is allowed (read-only or connection is not read-only). */
    ALLOWED,
    /** Request is blocked because it's destructive and connection is read-only. */
    BLOCKED_READ_ONLY,
    /** Request is blocked because it doesn't match any allowlist pattern. */
    BLOCKED_NOT_ALLOWLISTED
}

/**
 * Allowlist-based request guard for read-only connections (F30).
 *
 * When a connection is readOnly=true, only requests matching the allowlist are permitted.
 * All other requests are blocked before reaching the server (fail-closed).
 *
 * Allowlist rules (per DEVELOPMENT_PLAN.md §17):
 * - GET, HEAD on any path → allowed
 * - POST or GET to read-only endpoints (_search, _count, _msearch, _mget, _validate/query,
 *   _explain, _field_caps, _analyze, _sql, _sql/translate, _query, _terms_enum, _rank_eval,
 *   _mtermvectors, _termvectors) → allowed
 * - POST _pit (open/close) and _search/scroll → allowed
 * - PUT, DELETE, other POST → blocked
 * - _bulk, _update, _delete_by_query, _update_by_query, _reindex, _doc writes → blocked
 * - Index, template, alias and settings changes → blocked
 * - Unparseable request or unknown path → blocked (fail closed)
 *
 * Path normalization: strip query string, URL-decode, collapse //, lowercase method.
 *
 * This is a client-side safety net, not a security boundary. For real enforcement,
 * use a read-only Elasticsearch role or API key.
 */
class RequestGuard {

    /** Single-segment read-only endpoints allowed for both GET and POST (at root or index level). */
    private val readOnlyEndpointsGetPost = setOf(
        "_search", "_count", "_msearch", "_mget",
        "_validate/query", "_explain", "_field_caps", "_analyze",
        "_sql", "_sql/translate", "_query", "_terms_enum",
        "_rank_eval", "_mtermvectors", "_termvectors"
    )

    /** Endpoints that support an ID suffix (e.g. /index/_explain/1, /index/_termvectors/1). */
    private val endpointsWithIdSuffix = setOf("_explain", "_termvectors")

    /** Read-only endpoints allowed via POST only (at root level). */
    private val readOnlyEndpointsPostOnly = setOf("_pit", "_search/scroll")

    /** Destructive patterns that always require confirmation even on non-read-only connections. */
    private val destructivePatterns = listOf(
        // DELETE any path
        """^DELETE\s+""",
        // PUT any path
        """^PUT\s+""",
        // POST to _bulk
        """^POST\s+/.*/_bulk\b""",
        // POST to _update
        """^POST\s+/.*/_update\b""",
        // POST to _delete_by_query
        """^POST\s+/.*/_delete_by_query\b""",
        // POST to _update_by_query
        """^POST\s+/.*/_update_by_query\b""",
        // POST to _reindex
        """^POST\s+/.*/_reindex\b""",
        // POST to /index/_doc (write)
        """^POST\s+/[^/]+/_doc\b""",
    )

    /**
     * Checks whether a request is allowed given the connection's read-only status.
     *
     * @param profile the connection profile (may have readOnly=true)
     * @param request the parsed request to check
     * @return [RequestGuardResult] indicating whether the request is allowed or blocked
     */
    fun check(profile: ConnectionProfile, request: ParsedRequest): RequestGuardResult {
        // If connection is not read-only, allow everything (destructive guard handled separately)
        if (!profile.readOnly) return RequestGuardResult.ALLOWED

        // Read-only connection: validate request structure first (fail closed)
        val method = request.method.lowercase()
        val path = normalizePath(request.path)

        if (method.isEmpty() || path.isEmpty()) {
            return RequestGuardResult.BLOCKED_NOT_ALLOWLISTED
        }

        // GET/HEAD on any path is always allowed
        if (method == "get" || method == "head") {
            return RequestGuardResult.ALLOWED
        }

        // POST or GET to read-only endpoints (both methods)
        if (method == "post" || method == "get") {
            if (isReadOnlyEndpointGetPost(path)) {
                return RequestGuardResult.ALLOWED
            }
        }

        // POST-only read-only endpoints
        if (method == "post" && isReadOnlyEndpointPostOnly(path)) {
            return RequestGuardResult.ALLOWED
        }

        return RequestGuardResult.BLOCKED_READ_ONLY
    }

    /**
     * Normalizes a request path for allowlist matching:
     * strips the query string, URL-decodes, and collapses consecutive slashes.
     */
    private fun normalizePath(path: String): String {
        // Strip query string
        val p = path.substringBefore('?')
        // URL-decode
        val decoded = try {
            URLDecoder.decode(p, "UTF-8")
        } catch (_: Exception) {
            p
        }
        // Collapse //
        var collapsed = decoded
        while (collapsed.contains("//")) {
            collapsed = collapsed.replace("//", "/")
        }
        return collapsed
    }

    /**
     * Returns true if the normalized path targets a GET/POST read-only endpoint.
     * Endpoints can appear at root level (/ _search) or index level (/index/_search).
     * Multi-segment endpoints (_sql/translate, _validate/query) must match as suffix.
     * Endpoints with ID suffixes (_explain/{id}, _termvectors/{id}) match on second-to-last segment.
     */
    private fun isReadOnlyEndpointGetPost(path: String): Boolean {
        val segments = path.split("/").filter { it.isNotEmpty() }
        if (segments.isEmpty()) return false

        // Last segment matches a read-only endpoint (e.g. /_search, /index/_search)
        val lastSegment = segments.last()
        if (lastSegment in readOnlyEndpointsGetPost) {
            return true
        }

        // Endpoint with ID suffix (e.g. /index/_explain/1, /index/_termvectors/1)
        if (segments.size >= 2 && segments[segments.size - 2] in endpointsWithIdSuffix) {
            return true
        }

        // Multi-segment endpoints (suffix match: _sql/translate, _validate/query)
        for (endpoint in readOnlyEndpointsGetPost) {
            val epSegments = endpoint.split("/").filter { it.isNotEmpty() }
            if (epSegments.size > 1 && segments.size >= epSegments.size) {
                val suffix = segments.subList(segments.size - epSegments.size, segments.size)
                if (suffix == epSegments.toList()) {
                    return true
                }
            }
        }

        return false
    }

    /**
     * Returns true if the normalized path targets a POST-only read-only endpoint at root level
     * (e.g. /_pit, /_search/scroll).
     */
    private fun isReadOnlyEndpointPostOnly(path: String): Boolean {
        val segments = path.split("/").filter { it.isNotEmpty() }
        if (segments.isEmpty()) return false

        for (endpoint in readOnlyEndpointsPostOnly) {
            val epSegments = endpoint.split("/").filter { it.isNotEmpty() }
            if (segments == epSegments.toList()) {
                return true
            }
        }

        return false
    }

    /**
     * Checks whether a request is destructive and requires confirmation.
     *
     * @param request the parsed request to check
     * @return true if the request is destructive
     */
    fun isDestructive(request: ParsedRequest): Boolean {
        val method = request.method.uppercase()
        val path = normalizePath(request.path)
        val requestLine = "$method $path"
        return destructivePatterns.any { pattern ->
            pattern.toRegex().containsMatchIn(requestLine)
        }
    }

    /**
     * Gets a human-readable reason why a request was blocked.
     */
    fun getBlockReason(result: RequestGuardResult): String {
        return when (result) {
            RequestGuardResult.BLOCKED_READ_ONLY ->
                "Request is blocked: connection is read-only and this operation is not in the allowlist."
            RequestGuardResult.BLOCKED_NOT_ALLOWLISTED ->
                "Request is blocked: operation is not in the read-only allowlist."
            RequestGuardResult.ALLOWED -> "Request is allowed."
        }
    }
}
