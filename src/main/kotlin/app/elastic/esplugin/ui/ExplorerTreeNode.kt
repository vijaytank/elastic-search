package app.elastic.esplugin.ui

import app.elastic.esplugin.core.AliasInfo
import app.elastic.esplugin.core.ClusterHealth
import app.elastic.esplugin.core.DataStreamInfo
import app.elastic.esplugin.core.IndexInfo
import app.elastic.esplugin.core.NodeInfo
import app.elastic.esplugin.core.TemplateInfo
import javax.swing.tree.DefaultMutableTreeNode
import java.util.Enumeration

/**
 * Types of nodes in the explorer tree.
 */
enum class ExplorerNodeType {
    CLUSTER,
    INDICES_GROUP,
    INDEX,
    ALIASES_GROUP,
    ALIAS,
    NODES_GROUP,
    NODE,
    DATA_STREAMS_GROUP,
    DATA_STREAM,
    TEMPLATES_GROUP,
    TEMPLATE
}

/**
 * A node in the Elasticsearch explorer tree.
 */
class ExplorerTreeNode private constructor(
    type: ExplorerNodeType,
    name: String
) : DefaultMutableTreeNode() {

    var type: ExplorerNodeType = type
        private set

    var name: String = name
        private set

    var clusterHealth: ClusterHealth? = null
        private set

    var indexInfo: IndexInfo? = null
        private set

    var aliasInfo: AliasInfo? = null
        private set

    var dataStreamInfo: DataStreamInfo? = null
        private set

    var templateInfo: TemplateInfo? = null
        private set

    var nodeInfo: NodeInfo? = null
        private set

    fun setClusterHealth(health: ClusterHealth) {
        clusterHealth = health
    }

    fun setIndexInfo(info: IndexInfo) {
        indexInfo = info
    }

    fun setAliasInfo(info: AliasInfo) {
        aliasInfo = info
    }

    fun setDataStreamInfo(info: DataStreamInfo) {
        dataStreamInfo = info
    }

    override fun toString(): String = when (type) {
        ExplorerNodeType.CLUSTER -> "Cluster: $name"
        ExplorerNodeType.INDICES_GROUP -> "Indices"
        ExplorerNodeType.INDEX -> name
        ExplorerNodeType.ALIASES_GROUP -> "Aliases"
        ExplorerNodeType.ALIAS -> "$name"
        ExplorerNodeType.NODES_GROUP -> "Nodes"
        ExplorerNodeType.NODE -> name
        ExplorerNodeType.DATA_STREAMS_GROUP -> "Data Streams"
        ExplorerNodeType.DATA_STREAM -> name
        ExplorerNodeType.TEMPLATES_GROUP -> "Templates"
        ExplorerNodeType.TEMPLATE -> name
    }

    /** Returns the child index nodes. */
    fun getIndexNodes(): List<ExplorerTreeNode> {
        val result = mutableListOf<ExplorerTreeNode>()
        val enumeration: Enumeration<*> = children.elements()
        while (enumeration.hasMoreElements()) {
            val element = enumeration.nextElement()
            if (element is ExplorerTreeNode && element.type == ExplorerNodeType.INDEX) {
                result.add(element)
            }
        }
        return result
    }

    companion object {
        fun createClusterRoot(clusterName: String, health: ClusterHealth?): ExplorerTreeNode {
            val root = ExplorerTreeNode(ExplorerNodeType.CLUSTER, clusterName)
            health?.let { root.setClusterHealth(it) }
            return root
        }

        fun createIndicesGroup(): ExplorerTreeNode {
            return ExplorerTreeNode(ExplorerNodeType.INDICES_GROUP, "Indices")
        }

        fun createIndexNode(info: IndexInfo): ExplorerTreeNode {
            val node = ExplorerTreeNode(ExplorerNodeType.INDEX, info.index)
            node.setIndexInfo(info)
            return node
        }

        fun createAliasesGroup(): ExplorerTreeNode {
            return ExplorerTreeNode(ExplorerNodeType.ALIASES_GROUP, "Aliases")
        }

        fun createAliasNode(info: AliasInfo): ExplorerTreeNode {
            val node = ExplorerTreeNode(ExplorerNodeType.ALIAS, info.alias)
            node.setAliasInfo(info)
            return node
        }

        fun createNodesGroup(): ExplorerTreeNode =
            ExplorerTreeNode(ExplorerNodeType.NODES_GROUP, "Nodes")

        fun createNodeInfoNode(info: NodeInfo): ExplorerTreeNode {
            val node = ExplorerTreeNode(ExplorerNodeType.NODE, info.name)
            node.nodeInfo = info
            return node
        }

        fun createDataStreamsGroup(): ExplorerTreeNode {
            return ExplorerTreeNode(ExplorerNodeType.DATA_STREAMS_GROUP, "Data Streams")
        }

        fun createDataStreamNode(info: DataStreamInfo): ExplorerTreeNode {
            val node = ExplorerTreeNode(ExplorerNodeType.DATA_STREAM, info.name)
            node.setDataStreamInfo(info)
            return node
        }

        fun createTemplatesGroup(): ExplorerTreeNode {
            return ExplorerTreeNode(ExplorerNodeType.TEMPLATES_GROUP, "Templates")
        }

        fun createTemplateNode(info: TemplateInfo): ExplorerTreeNode {
            val node = ExplorerTreeNode(ExplorerNodeType.TEMPLATE, info.name)
            node.templateInfo = info
            return node
        }
    }
}
