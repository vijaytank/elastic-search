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
import java.net.URLEncoder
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
    private val history: QueryHistoryService
        get() = QueryHistoryService.getInstance()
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
        val safeIndex = encodeIndex(params.index)
        val searchPath = "/$safeIndex/_search?seq_no_primary_term=true"
        // Read-only guard: search is read-only, but still check
        val guardResult = guard.check(
            profile,
            app.elastic.esplugin.editor.ParsedRequest(
                method = "POST",
                path = searchPath
            )
        )
        if (guardResult != app.elastic.esplugin.core.RequestGuardResult.ALLOWED) {
            throw IllegalStateException("Request blocked: connection is read-only")
        }

        // Build the search body
        val body = buildSearchBody(params)

        val request = Request("POST", searchPath)
        request.setEntity(StringEntity(body, ContentType.APPLICATION_JSON))

        val response = executeRequest(profile, request, indicator)
        val responseBody = if (response.entity != null) {
            EntityUtils.toString(response.entity, StandardCharsets.UTF_8)
        } else "{}"

        // Record in history and update ResponseViewer
        try {
            history.add(
                profileId = profile.id,
                method = "POST",
                path = "/${params.index}/_search",
                body = body,
                statusCode = response.statusLine.statusCode,
                responseBody = responseBody.take(10000)
            )
            if (com.intellij.openapi.application.ApplicationManager.getApplication() != null) {
                app.elastic.esplugin.editor.LastResponseHolder.set(
                    responseBody,
                    "POST /${params.index}/_search",
                    response.statusLine.statusCode.toString(),
                    0L
                )
            }
        } catch (_: Exception) {
            // History recording failure shouldn't break the search
        }

        return parseSearchResponseBody(responseBody, params.index)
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
        val safeIndex = encodeIndex(index)
        val safeId = encodeId(id)
        val guardResult = guard.check(
            profile,
            app.elastic.esplugin.editor.ParsedRequest(method = "GET", path = "/$safeIndex/_doc/$safeId")
        )
        if (guardResult != app.elastic.esplugin.core.RequestGuardResult.ALLOWED) {
            throw IllegalStateException("Request blocked: connection is read-only")
        }

        val request = Request("GET", "/$safeIndex/_doc/$safeId")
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
        val safeIndex = encodeIndex(index)
        val safeId = encodeId(id)
        // Write operation - check read-only guard
        val guardResult = guard.check(
            profile,
            app.elastic.esplugin.editor.ParsedRequest(method = "PUT", path = "/$safeIndex/_doc/$safeId")
        )
        if (guardResult != app.elastic.esplugin.core.RequestGuardResult.ALLOWED) {
            throw IllegalStateException("Request blocked: connection is read-only")
        }

        val body = objectMapper.writeValueAsString(source)
        val request = Request("PUT", "/$safeIndex/_doc/$safeId?op_type=create")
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
        val safeIndex = encodeIndex(index)
        val safeId = encodeId(id)
        val guardResult = guard.check(
            profile,
            app.elastic.esplugin.editor.ParsedRequest(method = "POST", path = "/$safeIndex/_update/$safeId")
        )
        if (guardResult != app.elastic.esplugin.core.RequestGuardResult.ALLOWED) {
            throw IllegalStateException("Request blocked: connection is read-only")
        }

        val body = objectMapper.writeValueAsString(mapOf("doc" to source))
        val request = Request("POST", "/$safeIndex/_update/$safeId?if_seq_no=$ifSeqNo&if_primary_term=$ifPrimaryTerm")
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
        val safeIndex = encodeIndex(index)
        val safeId = encodeId(id)
        val guardResult = guard.check(
            profile,
            app.elastic.esplugin.editor.ParsedRequest(method = "DELETE", path = "/$safeIndex/_doc/$safeId")
        )
        if (guardResult != app.elastic.esplugin.core.RequestGuardResult.ALLOWED) {
            throw IllegalStateException("Request blocked: connection is read-only")
        }

        val request = Request("DELETE", "/$safeIndex/_doc/$safeId")
        return executeRequest(profile, request, indicator)
    }

    // ---- Internal helpers ----

    private fun encodeId(id: String): String =
        URLEncoder.encode(id, StandardCharsets.UTF_8.name()).replace("+", "%20")

    private fun encodeIndex(index: String): String =
        index.split(",").joinToString(",") { part ->
            part.trim().split("*").joinToString("*") { seg ->
                URLEncoder.encode(seg, StandardCharsets.UTF_8.name()).replace("+", "%20")
            }
        }

    private fun buildSearchBody(params: DocumentSearchParams): String {
        val root = objectMapper.createObjectNode()
        if (!params.queryString.isNullOrBlank()) {
            if (params.useKql) {
                root.set<JsonNode>("query", app.elastic.esplugin.core.KqlTranslator.toQueryDsl(params.queryString))
            } else {
                root.putObject("query").putObject("query_string").put("query", params.queryString)
            }
        } else {
            root.putObject("query").putObject("match_all")
        }
        root.put("size", params.size)
        if (params.searchAfter != null && params.searchAfter.isNotEmpty()) {
            val saArray = root.putArray("search_after")
            for (v in params.searchAfter) {
                when (v) {
                    is Number -> saArray.add(v.toLong())
                    is Boolean -> saArray.add(v)
                    else -> saArray.add(v.toString())
                }
            }
        } else if (params.from > 0) {
            root.put("from", params.from)
        }
        if (!params.sort.isNullOrBlank()) {
            val sortParts = params.sort.split(":")
            val field = sortParts[0].trim()
            val order = if (sortParts.size > 1) sortParts[1].trim() else "desc"
            val sortArray = root.putArray("sort")
            sortArray.addObject().putObject(field).put("order", order)
        }
        return objectMapper.writeValueAsString(root)
    }

    private fun executeRequest(
        profile: ConnectionProfile,
        request: Request,
        indicator: com.intellij.openapi.progress.ProgressIndicator?
    ): Response {
        indicator?.checkCanceled()
        val restClient = ClientFactory.createRestClient(profile)
        return try {
            indicator?.checkCanceled()
            restClient.performRequest(request)
        } finally {
            restClient.close()
        }
    }

    private fun parseSearchResponseBody(body: String, index: String): DocumentSearchResult {
        val root = objectMapper.readTree(body.ifBlank { "{}" })

        val hitsNode = root.get("hits")
        val totalNode = hitsNode?.get("total")
        val total = if (totalNode != null) {
            totalNode.get("value")?.asLong() ?: totalNode.asLong()
        } else 0L

        val took = root.get("took")?.asLong() ?: 0L
        val timedOut = root.get("timed_out")?.asBoolean() ?: false

        val hitNodes = hitsNode?.get("hits") ?: objectMapper.createArrayNode()
        val hits = hitNodes.map { parseHit(it, index) }

        return DocumentSearchResult(
            hits = hits,
            total = total,
            took = took,
            timedOut = timedOut
        )
    }

    private fun parseHit(hitNode: JsonNode, defaultIndex: String): DocumentHit {
        val docIndex = hitNode.get("_index")?.asText() ?: defaultIndex
        val docId = hitNode.get("_id")?.asText() ?: ""
        val source = hitNode.get("_source")
        val version = hitNode.get("_version")?.asLong()
        val seqNo = hitNode.get("_seq_no")?.asLong()
        val primaryTerm = hitNode.get("_primary_term")?.asLong()
        val sortNode = hitNode.get("sort")
        val sortValues = if (sortNode != null && sortNode.isArray) {
            sortNode.map { elem ->
                when {
                    elem.isIntegralNumber -> elem.asLong()
                    elem.isFloatingPointNumber -> elem.asDouble()
                    elem.isBoolean -> elem.asBoolean()
                    else -> elem.asText()
                }
            }
        } else null

        return DocumentHit(
            index = docIndex,
            id = docId,
            source = source,
            version = version,
            seqNo = seqNo,
            primaryTerm = primaryTerm,
            found = true,
            sortValues = sortValues
        )
    }

    companion object {
        @JvmStatic
        fun getInstance(): DocumentService {
            return com.intellij.openapi.application.ApplicationManager.getApplication()
                ?.getService(DocumentService::class.java)
                ?: DocumentService()
        }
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
