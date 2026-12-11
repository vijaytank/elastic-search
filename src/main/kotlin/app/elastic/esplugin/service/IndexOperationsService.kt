package app.elastic.esplugin.service

import app.elastic.esplugin.core.ClientFactory
import app.elastic.esplugin.core.ConnectionProfile
import app.elastic.esplugin.core.RequestExecutor
import app.elastic.esplugin.core.RequestResult
import app.elastic.esplugin.core.RequestGuard
import app.elastic.esplugin.core.RequestGuardResult
import app.elastic.esplugin.editor.ParsedRequest
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.project.Project
import org.elasticsearch.client.Request
import org.elasticsearch.client.Response
import org.apache.http.entity.ContentType
import org.apache.http.entity.StringEntity
import org.apache.http.util.EntityUtils
import org.json.JSONObject
import java.nio.charset.StandardCharsets

/**
 * Service for index-level operations: create, delete, open, close, refresh, flush, clear cache,
 * reindex, aliases, and mapping management.
 *
 * All operations go through [RequestExecutor] which enforces read-only guards (F30).
 */
class IndexOperationsService {

    private val executor = RequestExecutor()
    private val guard = RequestGuard()
    private val mapper = ObjectMapper()

    // ==================== Index Lifecycle ====================

    /**
     * Creates a new index with optional settings and mappings.
     */
    fun createIndex(
        profile: ConnectionProfile,
        indexName: String,
        settingsJson: String? = null,
        mappingsJson: String? = null,
        indicator: ProgressIndicator? = null
    ): RequestResult {
        val body = buildCreateIndexBody(settingsJson, mappingsJson)
        return executeJson(profile, "PUT", "/$indexName", body, indicator)
    }

    /**
     * Deletes an index.
     */
    fun deleteIndex(
        profile: ConnectionProfile,
        indexName: String,
        indicator: ProgressIndicator? = null
    ): RequestResult {
        checkDestructive(profile, "DELETE", "/$indexName")
        return executeSimple(profile, "DELETE", "/$indexName", indicator)
    }

    /**
     * Opens a closed index.
     */
    fun openIndex(
        profile: ConnectionProfile,
        indexName: String,
        indicator: ProgressIndicator? = null
    ): RequestResult {
        checkDestructive(profile, "POST", "/$indexName/_open")
        return executeSimple(profile, "POST", "/$indexName/_open", indicator)
    }

    /**
     * Closes an open index.
     */
    fun closeIndex(
        profile: ConnectionProfile,
        indexName: String,
        indicator: ProgressIndicator? = null
    ): RequestResult {
        checkDestructive(profile, "POST", "/$indexName/_close")
        return executeSimple(profile, "POST", "/$indexName/_close", indicator)
    }

    /**
     * Refreshes an index (makes recent changes searchable).
     */
    fun refreshIndex(
        profile: ConnectionProfile,
        indexName: String,
        indicator: ProgressIndicator? = null
    ): RequestResult {
        return executeSimple(profile, "POST", "/$indexName/_refresh", indicator)
    }

    /**
     * Flushes an index (commits translog to disk).
     */
    fun flushIndex(
        profile: ConnectionProfile,
        indexName: String,
        indicator: ProgressIndicator? = null
    ): RequestResult {
        return executeSimple(profile, "POST", "/$indexName/_flush", indicator)
    }

    /**
     * Clears index caches.
     */
    fun clearCache(
        profile: ConnectionProfile,
        indexName: String,
        indicator: ProgressIndicator? = null
    ): RequestResult {
        return executeSimple(profile, "POST", "/$indexName/_cache/clear", indicator)
    }

    // ==================== Index Settings & Mappings ====================

    /**
     * Gets index settings.
     */
    fun getSettings(
        profile: ConnectionProfile,
        indexName: String,
        indicator: ProgressIndicator? = null
    ): RequestResult {
        return executeSimple(profile, "GET", "/$indexName/_settings", indicator)
    }

    /**
     * Updates index settings (only dynamic settings allowed).
     */
    fun updateSettings(
        profile: ConnectionProfile,
        indexName: String,
        settingsJson: String,
        indicator: ProgressIndicator? = null
    ): RequestResult {
        checkDestructive(profile, "PUT", "/$indexName/_settings")
        return executeJson(profile, "PUT", "/$indexName/_settings", settingsJson, indicator)
    }

    /**
     * Gets index mappings.
     */
    fun getMappings(
        profile: ConnectionProfile,
        indexName: String,
        indicator: ProgressIndicator? = null
    ): RequestResult {
        return executeSimple(profile, "GET", "/$indexName/_mapping", indicator)
    }

    /**
     * Adds/updates a field mapping.
     */
    fun putMapping(
        profile: ConnectionProfile,
        indexName: String,
        mappingJson: String,
        indicator: ProgressIndicator? = null
    ): RequestResult {
        checkDestructive(profile, "PUT", "/$indexName/_mapping")
        return executeJson(profile, "PUT", "/$indexName/_mapping", mappingJson, indicator)
    }

    // ==================== Aliases ====================

    /**
     * Adds an alias to an index.
     */
    fun addAlias(
        profile: ConnectionProfile,
        indexName: String,
        aliasName: String,
        filterJson: String? = null,
        indicator: ProgressIndicator? = null
    ): RequestResult {
        val body = mapper.createObjectNode().apply {
            put("index", indexName)
            put("alias", aliasName)
            filterJson?.let { put("filter", mapper.readTree(it)) }
        }
        checkDestructive(profile, "POST", "/_aliases")
        return executeJson(profile, "POST", "/_aliases", mapper.writeValueAsString(mapper.createObjectNode().apply {
            put("actions", mapper.createArrayNode().add(mapper.createObjectNode().apply {
                put("add", mapper.createObjectNode().apply {
                    put("index", indexName)
                    put("alias", aliasName)
                    filterJson?.let { put("filter", mapper.readTree(it)) }
                })
            }))
        }), indicator)
    }

    /**
     * Removes an alias from an index.
     */
    fun removeAlias(
        profile: ConnectionProfile,
        indexName: String,
        aliasName: String,
        indicator: ProgressIndicator? = null
    ): RequestResult {
        checkDestructive(profile, "POST", "/_aliases")
        return executeJson(profile, "POST", "/_aliases", mapper.writeValueAsString(mapper.createObjectNode().apply {
            put("actions", mapper.createArrayNode().add(mapper.createObjectNode().apply {
                put("remove", mapper.createObjectNode().apply {
                    put("index", indexName)
                    put("alias", aliasName)
                })
            }))
        }), indicator)
    }

    /**
     * Gets all aliases.
     */
    fun getAliases(
        profile: ConnectionProfile,
        indicator: ProgressIndicator? = null
    ): RequestResult {
        return executeSimple(profile, "GET", "/_alias", indicator)
    }

    // ==================== Reindex ====================

    /**
     * Reindexes from source to destination index.
     */
    fun reindex(
        profile: ConnectionProfile,
        sourceIndex: String,
        destIndex: String,
        queryJson: String? = null,
        scriptJson: String? = null,
        indicator: ProgressIndicator? = null,
        onProgress: ((Long, Long) -> Unit)? = null
    ): RequestResult {
        checkDestructive(profile, "POST", "/_reindex")

        val body = mapper.createObjectNode().apply {
            put("source", mapper.createObjectNode().apply {
                put("index", sourceIndex)
                queryJson?.let { put("query", mapper.readTree(it)) }
            })
            put("dest", mapper.createObjectNode().apply {
                put("index", destIndex)
            })
            scriptJson?.let { put("script", mapper.readTree(it)) }
        }

        val request = ParsedRequest("POST", "/_reindex", mapper.writeValueAsString(body))
        val guardResult = guard.check(profile, request)
        if (guardResult != RequestGuardResult.ALLOWED) {
            throw IllegalStateException("Request blocked: ${guard.getBlockReason(guardResult)}")
        }

        // For reindex, we need to use wait_for_completion=false and poll for progress
        val requestWithWait = ParsedRequest("POST", "/_reindex?wait_for_completion=false", mapper.writeValueAsString(body))
        val startResult = executor.execute(profile, requestWithWait, indicator = indicator)

        if (!startResult.isSuccess) {
            return startResult
        }

        // Parse task ID from response
        val taskId = try {
            val taskNode = mapper.readTree(startResult.body).get("task")
            taskNode?.asText() ?: return RequestResult(error = "No task ID returned")
        } catch (e: Exception) {
            return RequestResult(error = "Failed to parse task ID: ${e.message}")
        }

        // Poll for completion
        return pollReindexTask(profile, taskId, indicator, onProgress)
    }

    private fun pollReindexTask(
        profile: ConnectionProfile,
        taskId: String,
        indicator: ProgressIndicator?,
        onProgress: ((Long, Long) -> Unit)?
    ): RequestResult {
        while (true) {
            indicator?.checkCanceled()
            Thread.sleep(1000)

            val taskResult = executeSimple(profile, "GET", "/_tasks/$taskId", indicator)
            if (!taskResult.isSuccess) {
                return taskResult
            }

            val taskNode = try {
                mapper.readTree(taskResult.body)
            } catch (e: Exception) {
                return RequestResult(error = "Failed to parse task response: ${e.message}")
            }

            val completed = taskNode.path("completed").asBoolean(false)
            val taskStatus = taskNode.path("task").path("status")

            val created = taskStatus.path("created").asLong()
            val total = taskStatus.path("total").asLong()
            onProgress?.invoke(created, total)

            if (completed) {
                val responseBody = taskNode.path("response").toString()
                return RequestResult(
                    statusCode = 200,
                    body = responseBody,
                    durationMs = taskResult.durationMs
                )
            }
        }
    }

    // ==================== Templates ====================

    /**
     * Gets index templates.
     */
    fun getTemplates(
        profile: ConnectionProfile,
        indicator: ProgressIndicator? = null
    ): RequestResult {
        return executeSimple(profile, "GET", "/_index_template", indicator)
    }

    /**
     * Creates/updates an index template.
     */
    fun putTemplate(
        profile: ConnectionProfile,
        templateName: String,
        templateJson: String,
        indicator: ProgressIndicator? = null
    ): RequestResult {
        checkDestructive(profile, "PUT", "/_index_template/$templateName")
        return executeJson(profile, "PUT", "/_index_template/$templateName", templateJson, indicator)
    }

    /**
     * Deletes an index template.
     */
    fun deleteTemplate(
        profile: ConnectionProfile,
        templateName: String,
        indicator: ProgressIndicator? = null
    ): RequestResult {
        checkDestructive(profile, "DELETE", "/_index_template/$templateName")
        return executeSimple(profile, "DELETE", "/_index_template/$templateName", indicator)
    }

    // ==================== Component Templates ====================

    fun getComponentTemplates(
        profile: ConnectionProfile,
        indicator: ProgressIndicator? = null
    ): RequestResult {
        return executeSimple(profile, "GET", "/_component_template", indicator)
    }

    fun putComponentTemplate(
        profile: ConnectionProfile,
        name: String,
        templateJson: String,
        indicator: ProgressIndicator? = null
    ): RequestResult {
        checkDestructive(profile, "PUT", "/_component_template/$name")
        return executeJson(profile, "PUT", "/_component_template/$name", templateJson, indicator)
    }

    // ==================== ILM ====================

    fun getIlmPolicies(
        profile: ConnectionProfile,
        indicator: ProgressIndicator? = null
    ): RequestResult {
        return executeSimple(profile, "GET", "/_ilm/policy", indicator)
    }

    fun putIlmPolicy(
        profile: ConnectionProfile,
        policyName: String,
        policyJson: String,
        indicator: ProgressIndicator? = null
    ): RequestResult {
        checkDestructive(profile, "PUT", "/_ilm/policy/$policyName")
        return executeJson(profile, "PUT", "/_ilm/policy/$policyName", policyJson, indicator)
    }

    // ==================== Ingest Pipelines ====================

    fun getPipelines(
        profile: ConnectionProfile,
        indicator: ProgressIndicator? = null
    ): RequestResult {
        return executeSimple(profile, "GET", "/_ingest/pipeline", indicator)
    }

    fun putPipeline(
        profile: ConnectionProfile,
        pipelineId: String,
        pipelineJson: String,
        indicator: ProgressIndicator? = null
    ): RequestResult {
        checkDestructive(profile, "PUT", "/_ingest/pipeline/$pipelineId")
        return executeJson(profile, "PUT", "/_ingest/pipeline/$pipelineId", pipelineJson, indicator)
    }

    // ==================== Helpers ====================

    private fun checkDestructive(profile: ConnectionProfile, method: String, path: String) {
        val request = ParsedRequest(method, path)
        val guardResult = guard.check(profile, request)
        if (guardResult != RequestGuardResult.ALLOWED) {
            throw IllegalStateException("Request blocked: ${guard.getBlockReason(guardResult)}")
        }
    }

    private fun executeSimple(
        profile: ConnectionProfile,
        method: String,
        path: String,
        indicator: ProgressIndicator?
    ): RequestResult {
        val request = ParsedRequest(method, path)
        val guardResult = guard.check(profile, request)
        if (guardResult != RequestGuardResult.ALLOWED) {
            return RequestResult(error = "Request blocked: ${guard.getBlockReason(guardResult)}")
        }
        return executor.execute(profile, request, indicator = indicator)
    }

    private fun executeJson(
        profile: ConnectionProfile,
        method: String,
        path: String,
        body: String,
        indicator: ProgressIndicator?
    ): RequestResult {
        val request = ParsedRequest(method, path, body)
        val guardResult = guard.check(profile, request)
        if (guardResult != RequestGuardResult.ALLOWED) {
            return RequestResult(error = "Request blocked: ${guard.getBlockReason(guardResult)}")
        }
        return executor.execute(profile, request, indicator = indicator)
    }

    private fun buildCreateIndexBody(settingsJson: String?, mappingsJson: String?): String {
        val root = JSONObject()
        if (settingsJson != null) {
            root.put("settings", JSONObject(settingsJson))
        }
        if (mappingsJson != null) {
            root.put("mappings", JSONObject(mappingsJson))
        }
        return if (root.length() == 0) "{}" else root.toString()
    }
}
