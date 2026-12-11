package app.elastic.esplugin.ui

import app.elastic.esplugin.core.ConnectionService
import javax.swing.*
import javax.swing.tree.DefaultTreeCellRenderer
import java.awt.*
import java.awt.Component

/**
 * Cell renderer for the explorer tree.
 * Shows status colors for cluster health and lock badges for read-only connections.
 */
class ExplorerCellRenderer : DefaultTreeCellRenderer() {

    override fun getTreeCellRendererComponent(
        tree: JTree?,
        value: Any?,
        isSelected: Boolean,
        expanded: Boolean,
        leaf: Boolean,
        row: Int,
        hasFocus: Boolean
    ): Component {
        val component = super.getTreeCellRendererComponent(tree, value, isSelected, expanded, leaf, row, hasFocus)

        if (value is ExplorerTreeNode) {
            val node = value
            val label = component as JLabel

            // Check if active connection is read-only and show lock badge on cluster root
            val isReadOnly = ConnectionService.getInstance().activeProfile?.readOnly == true
            val lockIcon = if (isReadOnly && node.type == ExplorerNodeType.CLUSTER) " 🔒" else ""

            val text = when (node.type) {
                ExplorerNodeType.CLUSTER -> {
                    val health = node.clusterHealth
                    val statusColor = when (health?.status?.lowercase()) {
                        "green" -> Color(0, 150, 0)
                        "yellow" -> Color(180, 150, 0)
                        "red" -> Color(180, 0, 0)
                        else -> Color.GRAY
                    }
                    label.foreground = statusColor
                    "Cluster: ${node.name}${lockIcon} (${health?.status ?: "unknown"})"
                }
                ExplorerNodeType.INDEX -> {
                    val info = node.indexInfo
                    if (info != null) {
                        val healthColor = when (info.health.lowercase()) {
                            "green" -> Color(0, 150, 0)
                            "yellow" -> Color(180, 150, 0)
                            "red" -> Color(180, 0, 0)
                            else -> Color.GRAY
                        }
                        label.foreground = healthColor
                    }
                    node.name
                }
                else -> node.name
            }
            label.text = text
        }

        return component
    }
}
