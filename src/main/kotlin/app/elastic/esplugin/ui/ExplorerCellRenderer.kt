package app.elastic.esplugin.ui

import app.elastic.esplugin.core.ConnectionService
import com.intellij.ui.JBColor
import java.awt.Color
import java.awt.Component
import javax.swing.JLabel
import javax.swing.JTree
import javax.swing.tree.DefaultTreeCellRenderer

/**
 * Cell renderer for the explorer tree.
 * Shows status colors for cluster health and lock badges for read-only connections.
 */
@Suppress("MagicNumber", "LongMethod")
class ExplorerCellRenderer : DefaultTreeCellRenderer() {

    private val greenColor = JBColor(Color(0, 140, 0), Color(98, 190, 98))
    private val yellowColor = JBColor(Color(180, 130, 0), Color(220, 180, 60))
    private val redColor = JBColor(Color(180, 0, 0), Color(230, 100, 100))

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

        if (value is ExplorerTreeNode && component is JLabel) {
            val isReadOnly = ConnectionService.getInstance().activeProfile?.readOnly == true
            val lockIcon = if (isReadOnly && value.type == ExplorerNodeType.CLUSTER) " 🔒" else ""

            val text = when (value.type) {
                ExplorerNodeType.CLUSTER -> {
                    val health = value.clusterHealth
                    if (!isSelected) {
                        component.foreground = healthColor(health?.status)
                    }
                    "Cluster: ${value.name}$lockIcon (${health?.status ?: "unknown"})"
                }
                ExplorerNodeType.INDEX -> {
                    val info = value.indexInfo
                    if (info != null) {
                        if (!isSelected) {
                            component.foreground = healthColor(info.health)
                        }
                        component.toolTipText =
                            "${info.index} | health=${info.health} | status=${info.status} | " +
                            "docs=${info.docsCount} | size=${info.storeSize}"
                        "${value.name} (${info.docsCount} docs, ${info.storeSize})"
                    } else {
                        value.name
                    }
                }
                ExplorerNodeType.ALIAS -> {
                    val info = value.aliasInfo
                    if (info != null) "${value.name} -> ${info.index}" else value.name
                }
                ExplorerNodeType.NODE -> {
                    val info = value.nodeInfo
                    if (info != null) {
                        val stats = listOfNotNull(
                            info.role.takeIf { it.isNotBlank() && it != "unknown" }?.let { "roles=$it" },
                            info.version.takeIf { it.isNotBlank() }?.let { "v$it" },
                            info.heapPercent.takeIf { it.isNotBlank() }?.let { "heap=$it%" },
                            info.cpu.takeIf { it.isNotBlank() }?.let { "cpu=$it%" }
                        ).joinToString(", ")
                        component.toolTipText = "${info.name} | ip=${info.ip}:${info.port} | $stats"
                        if (stats.isNotEmpty()) "${value.name} ($stats)" else value.name
                    } else {
                        value.name
                    }
                }
                ExplorerNodeType.TEMPLATE -> {
                    val info = value.templateInfo
                    if (info != null && info.indexPatterns.isNotEmpty()) {
                        "${value.name} (${info.indexPatterns})"
                    } else value.name
                }
                else -> {
                    val count = value.childCount
                    if (count > 0 && value.type in setOf(
                            ExplorerNodeType.INDICES_GROUP,
                            ExplorerNodeType.ALIASES_GROUP,
                            ExplorerNodeType.NODES_GROUP,
                            ExplorerNodeType.DATA_STREAMS_GROUP,
                            ExplorerNodeType.TEMPLATES_GROUP
                        )
                    ) {
                        "${value.name} ($count)"
                    } else {
                        value.name
                    }
                }
            }
            component.text = text
        }

        return component
    }

    private fun healthColor(status: String?): Color = when (status?.lowercase()) {
        "green" -> greenColor
        "yellow" -> yellowColor
        "red" -> redColor
        else -> JBColor.GRAY
    }
}
