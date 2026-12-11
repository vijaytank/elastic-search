package app.elastic.esplugin.service

import app.elastic.esplugin.core.ClientFactory
import app.elastic.esplugin.core.ConnectionProfile
import app.elastic.esplugin.core.ClusterHealth
import app.elastic.esplugin.core.IndexDetails
import app.elastic.esplugin.core.IndexInfo
import app.elastic.esplugin.core.NodeInfo
import app.elastic.esplugin.core.AliasInfo
import app.elastic.esplugin.core.DataStreamInfo
import app.elastic.esplugin.core.TemplateInfo
import app.elastic.esplugin.core.VersionDetector
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import org.elasticsearch.client.Request
import org.elasticsearch.client.Response
import org.elasticsearch.client.RestClient
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import java.util.concurrent.ConcurrentHashMap

/**
 * Result of loading cluster data.
 */
data class ClusterData(
    val health: ClusterHealth?,
    val indices: List<IndexInfo>,
    val nodes: List<NodeInfo>,
    val aliases: List<AliasInfo>,
    val dataStreams: List<DataStreamInfo>,
    val templates: List<TemplateInfo> = emptyList()
)

/**
 * Service that loads cluster data (health, indices, nodes, aliases, data streams, templates)
 * in the background. Never blocks the EDT.
 */
class ExplorerService {

    private val mapper = ObjectMapper()
    private val clusterDataCache = ConcurrentHashMap<String, ClusterData>()

    /** Returns the last loaded [ClusterData] for a profile, or null if not yet loaded. */
    fun getCachedClusterData(profileId: String): ClusterData? = clusterDataCache[profileId]

    /**
     * Loads all cluster data for the given profile in the background.
     * Calls [onSuccess] with the result or [onError] with the exception.
     */
    fun loadClusterData(
        project: Project,
        profile: ConnectionProfile,
        onSuccess: (ClusterData) -> Unit,
        onError: (Throwable) -> Unit
    ) {
        ProgressManager.getInstance().run(
            object : Task.Backgroundable(project, "Loading cluster data for '${profile.name}'", true) {
                override fun run(indicator: ProgressIndicator) {
                    try {
                        val restClient = ClientFactory.createRestClient(profile)
                        try {
                            detectVersion(restClient)
                            indicator.checkCanceled()
                            val health = loadHealth(restClient)
                            indicator.checkCanceled()
                            val indices = loadIndices(restClient)
                            indicator.checkCanceled()
                            val nodes = loadNodes(restClient)
                            val aliases = loadAliases(restClient)
                            val dataStreams = loadDataStreams(restClient)
                            val templates = loadTemplates(restClient)

                            val data = ClusterData(health, indices, nodes, aliases, dataStreams, templates)
                            clusterDataCache[profile.id] = data

                            ApplicationManager.getApplication().invokeLater {
                                onSuccess(data)
                            }
                        } finally {
                            restClient.close()
                        }
                    } catch (ex: Exception) {
                        ApplicationManager.getApplication().invokeLater {
                            onError(ex)
                        }
                    }
                }
            }
        )
    }

    private fun detectVersion(restClient: RestClient) {
        try {
            val response = executeGet(restClient, "/")
            val root = parseJson(response)
            val versionStr = root.path("version").path("number").asText()
            if (versionStr.isNotEmpty()) {
                val vd = ApplicationManager.getApplication()?.getService(VersionDetector::class.java)
                val parsed = vd?.parseVersion(versionStr)
                if (parsed != null) {
                    vd.setVersion(parsed)
                }
            }
        } catch (_: Exception) {
            // Non-fatal: version detection is best-effort here
        }
    }

    private fun executeGet(restClient: RestClient, path: String): Response {
        return restClient.performRequest(Request("GET", path))
    }

    private fun parseJson(response: Response): JsonNode {
        val entity = response.entity
        return if (entity != null) {
            mapper.readTree(entity.content)
        } else {
            mapper.createObjectNode()
        }
    }

    private fun loadHealth(restClient: RestClient): ClusterHealth {
        return try {
            val response = executeGet(restClient, "/_cluster/health")
            val root = parseJson(response)
            ClusterHealth(
                clusterName = root.get("cluster_name")?.asText() ?: "unknown",
                status = root.get("status")?.asText() ?: "unknown",
                timedOut = root.get("timed_out")?.asBoolean() ?: false,
                numberOfNodes = root.get("number_of_nodes")?.asInt() ?: 0,
                numberOfDataNodes = root.get("number_of_data_nodes")?.asInt() ?: 0,
                activePrimaryShards = root.get("active_primary_shards")?.asInt() ?: 0,
                activeShards = root.get("active_shards")?.asInt() ?: 0,
                relocatingShards = root.get("relocating_shards")?.asInt() ?: 0,
                initializingShards = root.get("initializing_shards")?.asInt() ?: 0,
                unassignedShards = root.get("unassigned_shards")?.asInt() ?: 0
            )
        } catch (_: Exception) {
            // Serverless OpenSearch / Kibana may not expose _cluster/health
            ClusterHealth(
                clusterName = "serverless",
                status = "green",
                timedOut = false,
                numberOfNodes = 0,
                numberOfDataNodes = 0,
                activePrimaryShards = 0,
                activeShards = 0,
                relocatingShards = 0,
                initializingShards = 0,
                unassignedShards = 0
            )
        }
    }

    private fun loadIndices(restClient: RestClient): List<IndexInfo> {
        val response = executeGet(restClient, "/_cat/indices?format=json&s=index")
        val root = parseJson(response)
        val results = mutableListOf<IndexInfo>()
        for (node in root) {
            results.add(IndexInfo(
                health = node.get("health")?.asText() ?: "unknown",
                status = node.get("status")?.asText() ?: "unknown",
                index = node.get("index")?.asText() ?: "unknown",
                uuid = node.get("uuid")?.asText() ?: "unknown",
                pri = node.get("pri")?.asText() ?: "0",
                rep = node.get("rep")?.asText() ?: "0",
                docsCount = node.get("docs.count")?.asText() ?: "0",
                docsDeleted = node.get("docs.deleted")?.asText() ?: "0",
                storeSize = node.get("store.size")?.asText() ?: "0b",
                priStoreSize = node.get("pri.store.size")?.asText() ?: "0b"
            ))
        }
        return results
    }

    private fun loadNodes(restClient: RestClient): List<NodeInfo> {
        return try {
            val response = executeGet(
                restClient,
                "/_cat/nodes?format=json&h=id,host,ip,port,node.role,role,name,version,heap.percent,cpu"
            )
            val root = parseJson(response)
            val results = mutableListOf<NodeInfo>()
            for (node in root) {
                results.add(NodeInfo(
                    id = node.get("id")?.asText() ?: "unknown",
                    host = node.get("host")?.asText() ?: "unknown",
                    ip = node.get("ip")?.asText() ?: "unknown",
                    port = node.get("port")?.asText() ?: "0",
                    role = node.get("node.role")?.asText() ?: node.get("role")?.asText() ?: "unknown",
                    name = node.get("name")?.asText() ?: "unknown",
                    version = node.get("version")?.asText() ?: "",
                    heapPercent = node.get("heap.percent")?.asText() ?: "",
                    cpu = node.get("cpu")?.asText() ?: ""
                ))
            }
            results
        } catch (ex: Exception) {
            emptyList()
        }
    }

    private fun loadAliases(restClient: RestClient): List<AliasInfo> {
        return try {
            val response = executeGet(restClient, "/_cat/aliases?format=json")
            val root = parseJson(response)
            val results = mutableListOf<AliasInfo>()
            for (node in root) {
                results.add(AliasInfo(
                    index = node.get("index")?.asText() ?: "unknown",
                    alias = node.get("alias")?.asText() ?: "unknown"
                ))
            }
            results
        } catch (ex: Exception) {
            emptyList()
        }
    }

    private fun loadDataStreams(restClient: RestClient): List<DataStreamInfo> {
        return try {
            val response = executeGet(restClient, "/_cat/data_streams?format=json")
            val root = parseJson(response)
            val results = mutableListOf<DataStreamInfo>()
            for (node in root) {
                results.add(DataStreamInfo(
                    name = node.get("data_stream")?.asText() ?: node.get("ds")?.asText() ?: "unknown",
                    timestampField = node.get("ts")?.asText(),
                    indicesCount = node.get("ci")?.asInt() ?: 0
                ))
            }
            results
        } catch (ex: Exception) {
            emptyList()
        }
    }

    private fun loadTemplates(restClient: RestClient): List<TemplateInfo> {
        return try {
            val response = executeGet(restClient, "/_cat/templates?format=json&s=name")
            val root = parseJson(response)
            val results = mutableListOf<TemplateInfo>()
            for (node in root) {
                results.add(TemplateInfo(
                    name = node.get("name")?.asText() ?: "unknown",
                    indexPatterns = node.get("index_patterns")?.asText() ?: "",
                    order = node.get("order")?.asText() ?: "0"
                ))
            }
            results
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Fetches index details: settings, mappings, and stats.
     */
    fun fetchIndexDetails(restClient: RestClient, indexName: String): IndexDetails {
        return IndexDetails(
            name = indexName,
            settings = fetchJson(restClient, "/$indexName/_settings"),
            mappings = fetchJson(restClient, "/$indexName/_mapping"),
            stats = fetchJson(restClient, "/$indexName/_stats")
        )
    }

    private fun fetchJson(restClient: RestClient, path: String): JsonNode? {
        return try {
            val response = executeGet(restClient, path)
            parseJson(response).takeIf { it.size() > 0 }
        } catch (ex: Exception) {
            null
        }
    }

    companion object {
        @JvmStatic
        fun getInstance(): ExplorerService {
            return ApplicationManager.getApplication()?.getService(ExplorerService::class.java)
                ?: ExplorerService()
        }
    }
}
