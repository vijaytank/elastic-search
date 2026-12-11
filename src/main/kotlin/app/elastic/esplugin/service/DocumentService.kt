package app.elastic.esplugin.service

import app.elastic.esplugin.core.ClientFactory
import app.elastic.esplugin.core.ConnectionProfile
import app.elastic.esplugin.core.DocumentHit
import app.elastic.esplugin.core.DocumentSearchParams
import app.elastic.esplugin.core.DocumentSearchResult
import app.elastic.esplugin.core.QueryHistoryService
import app.elastic.esplugin.core.RequestExecutor
import app.elastic.esplugin.core.RequestGuard
import app.elastic.esplugin.core.RequestGuardResult
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import org.apache.http.entity.ContentType
import org.apache.http.entity.StringEntity
import org.elasticsearch.client.Request
import org.elasticsearch.client.Response
import org.apache.http.util.EntityUtils
import java.nio.charset.StandardCharsets

/**
 * Service for document-level Elasticsearch operations: search, get, create, update, delete.
 *
 * All operations go through [RequestExecutor], which enforces read-only guards (F30).
 * Write operations (create/update/delete) are blocked on read-only connections.
 */
class DocumentService {

    private val executor = RequestExecutor()
    private val guard = RequestGuard()
    private val history = QueryHistoryService()
    private val objectMapper = ObjectMapper()

    /**
     * Search documents in an index.
     *
     * @param profile the connection profile
     * @param params search parameters
     * @param indicator optional progress indicator for cancellation
     * @return [DocumentSearchResult]
     * @throws Exception if the request is blocked or fails
     */
    fun searchDocuments(
        profile: ConnectionProfile,
        params: DocumentSearchParams,
        indicator: com.intellij.openapi.progress.ProgressIndicator? = null
    ): DocumentSearchResult {
        // Read-only guard: search is read-only, but still check
        val guardResult = guard.check(
            profile,
            app.elastic.esplugin.editor.ParsedRequest(
                method = "POST",
                path = "/${params.index}/_search"
            )
        )
        if (guardResult != app.elastic.esplugin.core.RequestGuardResult.ALLOWED) {
            throw IllegalStateException("Request blocked: connection is read-only")
        }

        // Build the search body
        val body = buildSearchBody(params)

        val request = Request("POST", "/${params.index}/_search")
        request.setEntity(StringEntity(body, ContentType.APPLICATION_JSON))

        val response = executeRequest(profile, request, indicator)

        // Record in history
        try {
            val responseBody = if (response.entity != null) {
                org.apache.http.util.EntityUtils.toString(response.entity, java.nio.charset.StandardCharsets.UTF_8)
            } else ""
            history.add(
                profileId = profile.id,
                method = "POST",
                path = "/${params.index}/_search",
                body = body,
                statusCode = response.statusLine.statusCode,
                responseBody = responseBody.take(10000) // truncate large responses
            )
        } catch (e: Exception) {
            // History recording failure shouldn't break the search
        }

        return parseSearchResponse(response, params.index)
    }

    /**
     * Get a single document by id.
     */
    fun getDocument(
        profile: ConnectionProfile,
        index: String,
        id: String,
        indicator: com.intellij.openapi.progress.ProgressIndicator? = null
    ): DocumentHit? {
        val guardResult = guard.check(
            profile,
            app.elastic.esplugin.editor.ParsedRequest(method = "GET", path = "/$index/_doc/$id")
        )
        if (guardResult != app.elastic.esplugin.core.RequestGuardResult.ALLOWED) {
            throw IllegalStateException("Request blocked: connection is read-only")
        }

        val request = Request("GET", "/$index/_doc/$id")
        val response = executeRequest(profile, request, indicator)

        if (response.statusLine.statusCode == 404) {
            return null
        }

        val mapper = ObjectMapper()
        val root = mapper.readTree(EntityUtils.toString(response.entity, StandardCharsets.UTF_8))
        val found = root.get("found")?.asBoolean() ?: false

        if (!found) return null

        val source = root.get("_source")
        val version = root.get("_version")?.asLong()
        val seqNo = root.get("_seq_no")?.asLong()
        val primaryTerm = root.get("_primary_term")?.asLong()

        return DocumentHit(
            index = index,
            id = id,
            source = source,
            version = version,
            seqNo = seqNo,
            primaryTerm = primaryTerm,
            found = true
        )
    }

    /**
     * Create a new document.
     * Uses optimistic concurrency: if the document already exists, returns 409.
     */
    fun createDocument(
        profile: ConnectionProfile,
        index: String,
        id: String,
        source: Map<String, Any?>,
        indicator: com.intellij.openapi.progress.ProgressIndicator? = null
    ): Response {
        // Write operation - check read-only guard
        val guardResult = guard.check(
            profile,
            app.elastic.esplugin.editor.ParsedRequest(method = "PUT", path = "/$index/_doc/$id")
        )
        if (guardResult != app.elastic.esplugin.core.RequestGuardResult.ALLOWED) {
            throw IllegalStateException("Request blocked: connection is read-only")
        }

        val body = objectMapper.writeValueAsString(source)
        val request = Request("PUT", "/$index/_doc/$id?op_type=create")
        request.setEntity(StringEntity(body, ContentType.APPLICATION_JSON))

        return executeRequest(profile, request, indicator)
    }

    /**
     * Update an existing document with optimistic concurrency.
     *
     * @param ifSeqNo the sequence number (required for optimistic concurrency)
     * @param ifPrimaryTerm the primary term (required for optimistic concurrency)
     */
    fun updateDocument(
        profile: ConnectionProfile,
        index: String,
        id: String,
        source: Map<String, Any?>,
        ifSeqNo: Long,
        ifPrimaryTerm: Long,
        indicator: com.intellij.openapi.progress.ProgressIndicator? = null
    ): Response {
        val guardResult = guard.check(
            profile,
            app.elastic.esplugin.editor.ParsedRequest(method = "POST", path = "/$index/_update/$id")
        )
        if (guardResult != app.elastic.esplugin.core.RequestGuardResult.ALLOWED) {
            throw IllegalStateException("Request blocked: connection is read-only")
        }

        val body = objectMapper.writeValueAsString(mapOf("doc" to source))
        val request = Request("POST", "/$index/_update/$id?if_seq_no=$ifSeqNo&if_primary_term=$ifPrimaryTerm")
        request.setEntity(StringEntity(body, ContentType.APPLICATION_JSON))

        return executeRequest(profile, request, indicator)
    }

    /**
     * Delete a document by id.
     */
    fun deleteDocument(
        profile: ConnectionProfile,
        index: String,
        id: String,
        indicator: com.intellij.openapi.progress.ProgressIndicator? = null
    ): Response {
        val guardResult = guard.check(
            profile,
            app.elastic.esplugin.editor.ParsedRequest(method = "DELETE", path = "/$index/_doc/$id")
        )
        if (guardResult != app.elastic.esplugin.core.RequestGuardResult.ALLOWED) {
            throw IllegalStateException("Request blocked: connection is read-only")
        }

        val request = Request("DELETE", "/$index/_doc/$id")
        return executeRequest(profile, request, indicator)
    }

    // ---- Internal helpers ----

    private fun buildSearchBody(params: DocumentSearchParams): String {
        val sb = StringBuilder()
        sb.append("{")

        // Query
        sb.append("\"query\":{")
        if (params.queryString != null && params.queryString.isNotEmpty()) {
            sb.append("\"query_string\":{\"query\":\"")
            sb.append(params.queryString.replace("\"", "\\\""))
            sb.append("\"}}")
        } else {
            sb.append("\"match_all\":{}")
        }
        sb.append("}")

        // Size
        sb.append(",\"size\":").append(params.size)

        // Sort
        if (params.sort != null && params.sort.isNotEmpty()) {
            val sortParts = params.sort.split(":")
            val field = sortParts[0]
            val order = if (sortParts.size > 1) sortParts[1] else "desc"
            sb.append(",\"sort\":[{\"").append(field).append("\":{\"order\":\"").append(order).append("\"}}]")
        }

        // search_after
        if (params.searchAfter != null && params.searchAfter.isNotEmpty()) {
            sb.append(",\"search_after\":[")
            sb.append(params.searchAfter.joinToString { "\"$it\"" })
            sb.append("]")
        }

        sb.append("}")
        return sb.toString()
    }

    private fun executeRequest(
        profile: ConnectionProfile,
        request: Request,
        indicator: com.intellij.openapi.progress.ProgressIndicator?
    ): Response {
        val client = ClientFactory.createClient(profile)
        return try {
            val transport = client._transport() as co.elastic.clients.transport.rest_client.RestClientTransport
            val restClient = transport.restClient()
            restClient.performRequest(request)
        } finally {
            client.close()
        }
    }

    private fun parseSearchResponse(response: Response, index: String): DocumentSearchResult {
        val entity = response.entity
        val body = if (entity != null) {
            EntityUtils.toString(entity, StandardCharsets.UTF_8)
        } else "{}"

        val mapper = ObjectMapper()
        val root = mapper.readTree(body)

        val hitsNode = root.get("hits")
        val totalNode = hitsNode?.get("total")
        val total = if (totalNode != null) {
            totalNode.get("value")?.asLong() ?: totalNode.asLong()
        } else 0L

        val took = root.get("took")?.asLong() ?: 0L
        val timedOut = root.get("timed_out")?.asBoolean() ?: false

        val hitNodes = hitsNode?.get("hits") ?: objectMapper.createArrayNode()
        val hits = mutableListOf<DocumentHit>()

        for (hitNode in hitNodes) {
            val docIndex = hitNode.get("_index")?.asText() ?: index
            val docId = hitNode.get("_id")?.asText() ?: ""
            val source = hitNode.get("_source")
            val version = hitNode.get("_version")?.asLong()
            val seqNo = hitNode.get("_seq_no")?.asLong()
            val primaryTerm = hitNode.get("_primary_term")?.asLong()

            hits.add(
                DocumentHit(
                    index = docIndex,
                    id = docId,
                    source = source,
                    version = version,
                    seqNo = seqNo,
                    primaryTerm = primaryTerm,
                    found = true
                )
            )
        }

        return DocumentSearchResult(
            hits = hits,
            total = total,
            took = took,
            timedOut = timedOut
        )
    }

    /**
     * Exports search results to JSON format.
     *
     * @param result the search result to export
     * @param includeAllPages whether to fetch all pages (uses search_after paging)
     * @param indicator optional progress indicator
     * @return JSON string of all exported documents
     */
    fun exportToJson(
        result: DocumentSearchResult,
        includeAllPages: Boolean = false,
        indicator: com.intellij.openapi.progress.ProgressIndicator? = null
    ): String {
        val sb = StringBuilder()
        sb.append("[\n")
        for ((i, hit) in result.hits.withIndex()) {
            sb.append("  {\n")
            sb.append("    \"_index\": \"").append(hit.index).append("\",\n")
            sb.append("    \"_id\": \"").append(hit.id).append("\",\n")
            if (hit.source != null) {
                sb.append("    \"_source\": ")
                val sourcePretty = hit.sourcePretty
                // Indent the source
                sb.append(sourcePretty.lines().joinToString("\n") { "      " + it })
                sb.append("\n")
            } else {
                sb.append("    \"_source\": null\n")
            }
            sb.append("  }")
            if (i < result.hits.size - 1) sb.append(",")
            sb.append("\n")
        }
        sb.append("]")
        return sb.toString()
    }

    /**
     * Exports search results to CSV format.
     *
     * @param result the search result to export
     * @return CSV string with _id, _index, and flattened _source fields
     */
    fun exportToCsv(result: DocumentSearchResult): String {
        val sb = StringBuilder()

        if (result.hits.isEmpty()) return ""

        // Collect all field names from all sources
        val fieldNames = mutableSetOf<String>()
        for (hit in result.hits) {
            hit.source?.fields()?.forEachRemaining { fieldNames.add(it.key) }
        }
        val sortedFields = fieldNames.sorted()

        // Header
        sb.append("_id,_index,")
        sb.append(sortedFields.joinToString(","))
        sb.append("\n")

        // Rows
        for (hit in result.hits) {
            sb.append("\"${hit.id}\",\"${hit.index}\",")
            for (field in sortedFields) {
                val value = hit.source?.get(field)?.asText() ?: ""
                sb.append("\"${value.replace("\"", "\"\"")}\",")
            }
            sb.append("\n")
        }

        return sb.toString()
    }
}
