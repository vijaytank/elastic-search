package app.elastic.esplugin.core

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * A single entry in the query history.
 *
 * @property id unique identifier
 * @property profileId the connection profile this query was run against
 * @property method HTTP method
 * @property path the request path
 * @property body the request body (secrets redacted)
 * @property timestamp when the query was executed
 * @property statusCode the HTTP status code of the response (0 if blocked/not executed)
 * @property responseBody the response body (may be truncated)
 * @property blocked whether the request was blocked by the read-only guard (F30)
 */
data class HistoryEntry(
    val id: String = java.util.UUID.randomUUID().toString(),
    val profileId: String,
    val method: String,
    val path: String,
    val body: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val statusCode: Int = 0,
    val responseBody: String? = null,
    val blocked: Boolean = false
) {
    /** Returns a display-friendly summary of this entry. */
    val summary: String get() = "$method $path"

    /** Returns true if this entry has a response body. */
    val hasResponse: Boolean get() = responseBody != null && responseBody.isNotEmpty()
}

/**
 * Bounded query history store per connection profile.
 *
 * History is stored in memory and capped at [maxEntries] (default 500).
 * When the cap is reached, the oldest entries are evicted.
 * Secret values (passwords, API keys, bearer tokens) in headers/bodies are redacted.
 */
class QueryHistoryService {

    private val maxEntries: Int
    private val history: ConcurrentLinkedQueue<HistoryEntry> = ConcurrentLinkedQueue()
    private val objectMapper = ObjectMapper()

    constructor() : this(DEFAULT_MAX_ENTRIES)

    constructor(maxEntries: Int) {
        this.maxEntries = maxEntries
    }

    /**
     * Adds a history entry. Evicts oldest entries if over capacity.
     *
     * @param profileId the connection profile ID
     * @param method HTTP method
     * @param path the request path
     * @param body the request body (secrets will be redacted)
     * @param statusCode the HTTP response status code
     * @param responseBody the response body (may be truncated)
     * @param blocked whether the request was blocked by the read-only guard (F30)
     */
    fun add(
        profileId: String,
        method: String,
        path: String,
        body: String? = null,
        statusCode: Int = 0,
        responseBody: String? = null,
        blocked: Boolean = false
    ) {
        val redactedBody = redactSecrets(body)
        val redactedResponse = redactSecrets(responseBody)

        val entry = HistoryEntry(
            profileId = profileId,
            method = method,
            path = path,
            body = redactedBody,
            timestamp = System.currentTimeMillis(),
            statusCode = statusCode,
            responseBody = redactedResponse,
            blocked = blocked
        )

        history.add(entry)

        // Evict oldest entries if over capacity
        while (history.size > maxEntries) {
            history.poll()
        }
    }

    /** Returns all history entries for a given profile, newest first. */
    fun getHistoryForProfile(profileId: String): List<HistoryEntry> {
        return history
            .asSequence()
            .filter { it.profileId == profileId }
            .sortedByDescending { it.timestamp }
            .toList()
    }

    /** Returns all history entries across all profiles, newest first. */
    fun getAllHistory(): List<HistoryEntry> {
        return history.asSequence().sortedByDescending { it.timestamp }.toList()
    }

    /** Searches history entries containing the given text (in method, path, or body). */
    fun searchHistory(query: String, profileId: String? = null): List<HistoryEntry> {
        val q = query.lowercase()
        return history.asSequence()
            .filter { profileId == null || it.profileId == profileId }
            .filter { entry ->
                entry.method.lowercase().contains(q) ||
                    entry.path.lowercase().contains(q) ||
                    entry.body?.lowercase()?.contains(q) == true
            }
            .sortedByDescending { it.timestamp }
            .toList()
    }

    /** Clears all history for a given profile. */
    fun clearHistoryForProfile(profileId: String) {
        history.removeIf { it.profileId == profileId }
    }

    /** Clears all history. */
    fun clearAllHistory() {
        history.clear()
    }

    /** Returns the number of entries for a profile. */
    fun countForProfile(profileId: String): Int {
        return history.asSequence().count { it.profileId == profileId }
    }

    // ---- Private helpers ----

    /**
     * Redacts secret values from a JSON body string.
     * Looks for fields named "password", "apiKey", "api_key", "bearerToken", "authorization", "secret".
     */
    private fun redactSecrets(json: String?): String? {
        if (json == null || json.isEmpty()) return json

        val secretFields = setOf(
            "password", "apiKey", "api_key", "apikey",
            "bearerToken", "bearer_token", "accesstoken", "access_token", "token",
            "authorization", "auth", "secret", "clientSecret", "client_secret"
        )

        try {
            val tree = objectMapper.readTree(json)
            redactNode(tree, secretFields)
            return objectMapper.writeValueAsString(tree)
        } catch (e: Exception) {
            // Not valid JSON - return as-is (can't safely redact)
            return json
        }
    }

    private fun redactNode(node: com.fasterxml.jackson.databind.JsonNode, secretFields: Set<String>) {
        if (node is com.fasterxml.jackson.databind.node.ObjectNode) {
            val fields = node.fieldNames()
            while (fields.hasNext()) {
                val fieldName = fields.next()
                if (secretFields.contains(fieldName.lowercase())) {
                    node.put(fieldName, "***REDACTED***")
                } else {
                    redactNode(node.get(fieldName), secretFields)
                }
            }
        } else if (node is com.fasterxml.jackson.databind.node.ArrayNode) {
            for (element in node) {
                redactNode(element, secretFields)
            }
        }
    }

    companion object {
        private const val DEFAULT_MAX_ENTRIES = 500
        private val fallbackInstance = QueryHistoryService()

        @JvmStatic
        fun getInstance(): QueryHistoryService {
            return com.intellij.openapi.application.ApplicationManager.getApplication()
                ?.getService(QueryHistoryService::class.java)
                ?: fallbackInstance
        }
    }
}
