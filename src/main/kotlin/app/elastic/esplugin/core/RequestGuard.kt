package app.elastic.esplugin.core

import app.elastic.esplugin.editor.ParsedRequest
import java.util.regex.Pattern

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
 * All other requests are blocked before reaching the server.
 *
 * This is a client-side safety net, not a security boundary. For real enforcement,
 * use a read-only Elasticsearch role or API key.
 */
class RequestGuard {

    /** Patterns that are always allowed (read-only operations). */
    private val allowlistPatterns = listOf(
        // Cluster info
        Pattern.compile("""^GET\s+/_cluster/health$"""),
        Pattern.compile("""^GET\s+/_cluster/stats$"""),
        Pattern.compile("""^GET\s+/_cluster/settings$"""),
        Pattern.compile("""^GET\s+/_cluster/nodes$"""),
        Pattern.compile("""^GET\s+/_nodes$"""),
        // Cat APIs
        Pattern.compile("""^GET\s+/_cat/.*"""),
        // Index-level read operations
        Pattern.compile("""^GET\s+/[^/]+/_search$"""),
        Pattern.compile("""^GET\s+/[^/]+/_mapping$"""),
        Pattern.compile("""^GET\s+/[^/]+/_settings$"""),
        Pattern.compile("""^GET\s+/[^/]+/_aliases$"""),
        Pattern.compile("""^GET\s+/[^/]+/_count$"""),
        Pattern.compile("""^GET\s+/[^/]+/_validate/query$"""),
        Pattern.compile("""^GET\s+/[^/]+/_explain$"""),
        // Document read
        Pattern.compile("""^GET\s+/[^/]+/_doc/[^/]+$"""),
        Pattern.compile("""^GET\s+/[^/]+/_source/[^/]+$"""),
        // Index existence
        Pattern.compile("""^HEAD\s+/[^/]+$"""),
        // Info
        Pattern.compile("""^GET\s+/$"""),
    )

    /** Patterns that are explicitly destructive (always require confirmation even on non-read-only). */
    private val destructivePatterns = listOf(
        Pattern.compile("""^DELETE\s+.*"""),
        Pattern.compile("""^POST\s+/.*/_delete_by_query$"""),
        Pattern.compile("""^POST\s+/[^/]+/_delete_by_query$"""),
        Pattern.compile("""^DELETE\s+/[^/]+/_doc/[^/]+$"""),
        Pattern.compile("""^POST\s+/[^/]+/_doc/[^/]+/_delete$"""),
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

        // Read-only connection: check against allowlist
        val requestLine = "${request.method} ${request.path}"

        if (allowlistPatterns.any { it.matcher(requestLine).matches() }) {
            return RequestGuardResult.ALLOWED
        }

        return RequestGuardResult.BLOCKED_READ_ONLY
    }

    /**
     * Checks whether a request is destructive and requires confirmation.
     *
     * @param request the parsed request to check
     * @return true if the request is destructive
     */
    fun isDestructive(request: ParsedRequest): Boolean {
        val requestLine = "${request.method} ${request.path}"
        return destructivePatterns.any { it.matcher(requestLine).matches() }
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
