package app.elastic.esplugin.core

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import org.jdom.Element
import java.util.UUID

/**
 * A saved Elasticsearch/OpenSearch/Kibana request or favorite.
 */
data class SavedQueryItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val folder: String = "General",
    val method: String = "GET",
    val path: String = "/_search",
    val body: String = "",
    val isFavorite: Boolean = false
)

/**
 * Named variable environment for `{{var}}` substitution in requests.
 */
data class QueryEnvironment(
    val name: String,
    val variables: MutableMap<String, String> = mutableMapOf()
)

/**
 * App-level service managing saved queries, favorites, and `{{var}}` environments.
 */
@Suppress("TooManyFunctions")
@State(
    name = "ElasticSavedQueriesService",
    storages = [Storage("elastic-saved-queries.xml")]
)
class SavedQueriesService : PersistentStateComponent<Element> {

    private val queries = mutableListOf<SavedQueryItem>()
    private val environments = mutableListOf<QueryEnvironment>()
    private var activeEnvironmentName: String? = null
    private val mapper = ObjectMapper()

    override fun getState(): Element {
        val root = Element("savedQueriesState")
        activeEnvironmentName?.let { root.setAttribute("activeEnv", it) }

        val queriesEl = Element("queries")
        for (q in queries) {
            val qEl = Element("query").apply {
                setAttribute("id", q.id)
                setAttribute("name", q.name)
                setAttribute("folder", q.folder)
                setAttribute("method", q.method)
                setAttribute("path", q.path)
                setAttribute("isFavorite", q.isFavorite.toString())
                text = q.body
            }
            queriesEl.addContent(qEl)
        }
        root.addContent(queriesEl)

        val envsEl = Element("environments")
        for (env in environments) {
            val eEl = Element("environment").apply { setAttribute("name", env.name) }
            for ((k, v) in env.variables) {
                eEl.addContent(Element("var").apply {
                    setAttribute("key", k)
                    setAttribute("value", v)
                })
            }
            envsEl.addContent(eEl)
        }
        root.addContent(envsEl)
        return root
    }

    override fun loadState(state: Element) {
        queries.clear()
        environments.clear()
        activeEnvironmentName = state.getAttributeValue("activeEnv")

        state.getChild("queries")?.getChildren("query")?.forEach { qEl ->
            val name = qEl.getAttributeValue("name")
            if (name != null) {
                val id = qEl.getAttributeValue("id") ?: UUID.randomUUID().toString()
                queries.add(
                    SavedQueryItem(
                        id = id,
                        name = name,
                        folder = qEl.getAttributeValue("folder") ?: "General",
                        method = qEl.getAttributeValue("method") ?: "GET",
                        path = qEl.getAttributeValue("path") ?: "/",
                        body = qEl.text ?: "",
                        isFavorite = qEl.getAttributeValue("isFavorite")?.toBoolean() ?: false
                    )
                )
            }
        }

        state.getChild("environments")?.getChildren("environment")?.forEach { eEl ->
            parseEnvironmentElement(eEl)?.let { environments.add(it) }
        }
    }

    private fun parseEnvironmentElement(eEl: Element): QueryEnvironment? {
        val name = eEl.getAttributeValue("name") ?: return null
        val vars = mutableMapOf<String, String>()
        eEl.getChildren("var").forEach { vEl ->
            val k = vEl.getAttributeValue("key")
            if (k != null) {
                vars[k] = vEl.getAttributeValue("value") ?: ""
            }
        }
        return QueryEnvironment(name, vars)
    }

    fun getAllQueries(): List<SavedQueryItem> = queries.toList()

    fun getFavorites(): List<SavedQueryItem> = queries.filter { it.isFavorite }

    fun saveQuery(item: SavedQueryItem) {
        queries.removeAll { it.id == item.id }
        queries.add(item)
    }

    fun deleteQuery(id: String) {
        queries.removeAll { it.id == id }
    }

    fun toggleFavorite(id: String) {
        val idx = queries.indexOfFirst { it.id == id }
        if (idx >= 0) {
            queries[idx] = queries[idx].copy(isFavorite = !queries[idx].isFavorite)
        }
    }

    fun getEnvironments(): List<QueryEnvironment> = environments.toList()

    fun getActiveEnvironment(): QueryEnvironment? =
        activeEnvironmentName?.let { name -> environments.find { it.name == name } }
            ?: environments.firstOrNull()

    fun setActiveEnvironment(name: String?) {
        activeEnvironmentName = name
    }

    fun saveEnvironment(env: QueryEnvironment) {
        environments.removeAll { it.name == env.name }
        environments.add(env)
        if (activeEnvironmentName == null) {
            activeEnvironmentName = env.name
        }
    }

    fun deleteEnvironment(name: String) {
        environments.removeAll { it.name == name }
        if (activeEnvironmentName == name) {
            activeEnvironmentName = environments.firstOrNull()?.name
        }
    }

    /**
     * Substitutes `{{var}}` placeholders using the active environment (or provided variables).
     * Unknown variables are preserved as-is.
     */
    fun substituteVariables(input: String, extraVars: Map<String, String> = emptyMap()): String {
        val vars = buildMap {
            getActiveEnvironment()?.variables?.let { putAll(it) }
            putAll(extraVars)
        }
        if (vars.isEmpty() || !input.contains("{{")) return input
        return VAR_REGEX.replace(input) { match ->
            val key = match.groupValues[1].trim()
            vars[key] ?: match.value
        }
    }

    fun exportToJson(): String = mapper.writerWithDefaultPrettyPrinter().writeValueAsString(queries)

    fun importFromJson(json: String): Int {
        val imported: List<SavedQueryItem> = mapper.readValue(json)
        imported.forEach { saveQuery(it) }
        return imported.size
    }

    companion object {
        private val VAR_REGEX = Regex("\\{\\{\\s*([a-zA-Z0-9_.-]+)\\s*}}")
        private val testInstance = SavedQueriesService()

        @JvmStatic
        fun getInstance(): SavedQueriesService {
            return ApplicationManager.getApplication()?.getService(SavedQueriesService::class.java)
                ?: testInstance
        }
    }
}
