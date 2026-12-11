package app.elastic.esplugin.core

/**
 * Cluster health information from _cluster/health.
 */
data class ClusterHealth(
    val clusterName: String,
    val status: String, // green, yellow, red
    val timedOut: Boolean,
    val numberOfNodes: Int,
    val numberOfDataNodes: Int,
    val activePrimaryShards: Int,
    val activeShards: Int,
    val relocatingShards: Int,
    val initializingShards: Int,
    val unassignedShards: Int
)

/**
 * Index information from _cat/indices.
 */
data class IndexInfo(
    val health: String,
    val status: String,
    val index: String,
    val uuid: String,
    val pri: String,
    val rep: String,
    val docsCount: String,
    val docsDeleted: String,
    val storeSize: String,
    val priStoreSize: String
)

/**
 * Node information from _cat/nodes.
 */
data class NodeInfo(
    val id: String,
    val host: String,
    val ip: String,
    val port: String,
    val role: String,
    val name: String
)

/**
 * Alias information.
 */
data class AliasInfo(
    val index: String,
    val alias: String
)

/**
 * Data stream information.
 */
data class DataStreamInfo(
    val name: String,
    val timestampField: String?,
    val indicesCount: Int
)
