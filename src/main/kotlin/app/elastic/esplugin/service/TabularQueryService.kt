package app.elastic.esplugin.service

import app.elastic.esplugin.core.ConnectionProfile
import app.elastic.esplugin.core.RequestExecutor
import app.elastic.esplugin.editor.ParsedRequest
import com.fasterxml.jackson.databind.ObjectMapper
import com.intellij.openapi.progress.ProgressIndicator

/**
 * Result of an ES|QL or SQL query in tabular format.
 */
data class TabularQueryResult(
    val columns: List<String>,
    val rows: List<List<String>>,
    val cursor: String? = null,
    val tookMs: Long = 0L
)

/**
 * Executes ES|QL (`POST /_query`) and SQL (`POST /_sql`) queries via [RequestExecutor]
 * (honoring read-only guards and recording in query history).
 */
class TabularQueryService(
    private val executor: RequestExecutor = RequestExecutor()
) {
    private val mapper = ObjectMapper()

    /**
     * Executes an ES|QL query (`POST /_query?format=json`).
     */
    fun executeEsql(
        profile: ConnectionProfile,
        query: String,
        indicator: ProgressIndicator? = null
    ): TabularQueryResult {
        val body = mapper.writeValueAsString(mapOf("query" to query))
        val result = executor.execute(
            profile,
            ParsedRequest(method = "POST", path = "/_query?format=json", rawBody = body),
            indicator = indicator
        )
        if (!result.isSuccess) {
            throw IllegalStateException(result.error ?: "ES|QL failed (${result.statusCode}): ${result.body}")
        }
        return parseTabularResponse(result.body, result.durationMs)
    }

    /**
     * Executes a SQL query (`POST /_sql?format=json`), optionally continuing from [cursor].
     */
    fun executeSql(
        profile: ConnectionProfile,
        query: String? = null,
        cursor: String? = null,
        fetchSize: Int = 100,
        indicator: ProgressIndicator? = null
    ): TabularQueryResult {
        val payload = if (!cursor.isNullOrBlank()) {
            mapOf("cursor" to cursor)
        } else {
            mapOf("query" to (query ?: ""), "fetch_size" to fetchSize)
        }
        val body = mapper.writeValueAsString(payload)
        val result = executor.execute(
            profile,
            ParsedRequest(method = "POST", path = "/_sql?format=json", rawBody = body),
            indicator = indicator
        )
        if (!result.isSuccess) {
            throw IllegalStateException(result.error ?: "SQL failed (${result.statusCode}): ${result.body}")
        }
        return parseTabularResponse(result.body, result.durationMs)
    }

    /**
     * Parses Elasticsearch ES|QL (`columns` + `values`) or SQL (`columns` + `rows` + `cursor`) JSON.
     */
    fun parseTabularResponse(json: String, tookMs: Long = 0L): TabularQueryResult {
        val root = mapper.readTree(json)
        val columns = root.path("columns").map { it.path("name").asText("") }
        val dataArray = if (root.has("values")) root.path("values") else root.path("rows")
        val rows = dataArray.map { rowNode ->
            rowNode.map { cell ->
                if (cell.isNull) "" else if (cell.isValueNode) cell.asText() else cell.toString()
            }
        }
        val cursor = root.path("cursor").takeIf { !it.isMissingNode && !it.isNull }?.asText()
        return TabularQueryResult(columns = columns, rows = rows, cursor = cursor, tookMs = tookMs)
    }
}
