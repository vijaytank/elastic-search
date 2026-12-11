package app.elastic.esplugin.settings

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import org.jdom.Element

/**
 * Global plugin settings (not per-connection).
 *
 * Stored in `elastic-settings.xml`. Applied to new clients.
 */
@State(
    name = "ElasticConnectionSettings",
    storages = [Storage("elastic-settings.xml")]
)
class ConnectionSettings : PersistentStateComponent<Element> {

    var connectTimeoutMs: Int = 10_000
    var socketTimeoutMs: Int = 30_000
    var defaultPageSize: Int = 50
    var maxResultWindow: Int = 10_000
    var hideSystemIndices: Boolean = true

    override fun getState(): Element {
        val element = Element("settings")
        element.setAttribute("connectTimeoutMs", connectTimeoutMs.toString())
        element.setAttribute("socketTimeoutMs", socketTimeoutMs.toString())
        element.setAttribute("defaultPageSize", defaultPageSize.toString())
        element.setAttribute("maxResultWindow", maxResultWindow.toString())
        element.setAttribute("hideSystemIndices", hideSystemIndices.toString())
        return element
    }

    override fun loadState(element: Element) {
        connectTimeoutMs = element.getAttributeValue("connectTimeoutMs")?.toIntOrNull() ?: 10_000
        socketTimeoutMs = element.getAttributeValue("socketTimeoutMs")?.toIntOrNull() ?: 30_000
        defaultPageSize = element.getAttributeValue("defaultPageSize")?.toIntOrNull() ?: 50
        maxResultWindow = element.getAttributeValue("maxResultWindow")?.toIntOrNull() ?: 10_000
        hideSystemIndices = element.getAttributeValue("hideSystemIndices")?.toBoolean() ?: true
    }

    companion object {
        private val fallbackInstance = ConnectionSettings()

        @JvmStatic
        fun getInstance(): ConnectionSettings =
            ApplicationManager.getApplication()?.getService(ConnectionSettings::class.java)
                ?: fallbackInstance
    }
}
