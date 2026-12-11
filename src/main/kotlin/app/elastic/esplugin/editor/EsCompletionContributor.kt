package app.elastic.esplugin.editor

import app.elastic.esplugin.core.ConnectionProfile
import app.elastic.esplugin.core.ConnectionService
import app.elastic.esplugin.core.FieldInfo
import app.elastic.esplugin.core.MappingCacheService
import app.elastic.esplugin.service.ExplorerService
import app.elastic.esplugin.service.IndexOperationsService
import com.intellij.codeInsight.completion.CompletionContributor
import com.intellij.codeInsight.completion.CompletionParameters
import com.intellij.codeInsight.completion.CompletionResultSet
import com.intellij.codeInsight.completion.CompletionType
import com.intellij.codeInsight.completion.CompletionProvider
import com.intellij.codeInsight.lookup.LookupElementBuilder
import com.intellij.openapi.editor.Document
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.patterns.PlatformPatterns
import com.intellij.psi.PsiFile
import com.intellij.util.ProcessingContext
import org.elasticsearch.client.Request
import org.elasticsearch.client.Response
import org.apache.http.entity.ContentType
import org.apache.http.entity.StringEntity
import org.apache.http.util.EntityUtils
import java.nio.charset.StandardCharsets

/**
 * Provides completion for Elasticsearch DSL keywords in `.es` files.
 *
 * Completes:
 * - HTTP methods: GET, POST, PUT, DELETE, HEAD, PATCH, OPTIONS
 * - Common endpoints: _search, _mapping, _settings, _cat/indices, _cat/nodes, etc.
 * - Index patterns and common paths
 * - Field names from index mappings (when in query context)
 */
class EsCompletionContributor : CompletionContributor() {

    private val httpMethods = listOf(
        "GET", "POST", "PUT", "DELETE", "HEAD", "PATCH", "OPTIONS"
    )

    private val commonEndpoints = listOf(
        "_search",
        "_mapping",
        "_settings",
        "_aliases",
        "_doc",
        "_bulk",
        "_reindex",
        "_update",
        "_delete_by_query",
        "_count",
        "_validate",
        "_explain",
        "_cluster/health",
        "_cluster/stats",
        "_cluster/settings",
        "_nodes",
        "_cat/indices",
        "_cat/nodes",
        "_cat/aliases",
        "_cat/data_streams",
        "_cat/templates",
        "_cat/shards",
        "_cat/recovery",
        "_cat/pending_tasks",
        "_cat/thread_pool",
        "_cat/plugins",
        "_cat/fielddata",
        "_cat/segments",
        "_cat/allocation",
        "_index_template",
        "_component_template",
        "_data_stream",
        "_ilm/policy",
        "_snapshot",
        "_restore",
        "_security/user",
        "_security/role",
        "_sql",
        "_esql"
    )

    private val indexPatterns = listOf(
        "logs-*",
        "metrics-*",
        "events-*",
        "traces-*",
        "my-index",
        "test-*"
    )

    private val queryDslKeywords = listOf(
        "match", "match_phrase", "match_all", "multi_match", "term", "terms", "range",
        "bool", "filter", "must", "should", "must_not", "exists", "missing",
        "prefix", "wildcard", "regexp", "fuzzy", "query_string", "simple_query_string",
        "aggs", "aggregations", "terms", "date_histogram", "histogram", "sum", "avg",
        "min", "max", "cardinality", "value_count", "percentiles", "stats",
        "sort", "from", "size", "track_total_hits", "_source", "highlight",
        "suggest", "collapse", "inner_hits", "knn", "vector"
    )

    private val painlessKeywords = listOf(
        "ctx._source", "params", "doc", "def", "if", "else", "for", "while", "return",
        "Math", "Instant", "ZonedDateTime", "StringBuilder", "Pattern", "Matcher",
        "emit", "painless", "Debug.explain", "Collection", "List", "Map", "Set"
    )

    private val esLanguage = EsLanguage
    private val mappingCache = MappingCacheService()

    init {
        extend(
            CompletionType.BASIC,
            PlatformPatterns.psiElement().withLanguage(esLanguage),
            object : CompletionProvider<CompletionParameters>() {
                @Suppress("LongMethod")
                override fun addCompletions(
                    parameters: CompletionParameters,
                    context: ProcessingContext,
                    result: CompletionResultSet
                ) {
                    val file = parameters.originalFile
                    if (file.fileType.name != "Elasticsearch Request") return

                    val virtualFile = file.virtualFile
                    val document = FileDocumentManager.getInstance().getDocument(virtualFile)
                    if (document == null) return

                    val text = document.getText()
                    val offset = parameters.offset
                    val start = text.substring(0, Math.min(offset, text.length))
                    val trimmedStart = start.trimEnd()

                    // At the beginning of a line -> suggest HTTP methods
                    if (isAtLineStart(trimmedStart) || trimmedStart.isEmpty()) {
                        httpMethods.forEach { method ->
                            result.addElement(LookupElementBuilder.create(method))
                        }
                        commonEndpoints.forEach { endpoint ->
                            result.addElement(LookupElementBuilder.create(endpoint))
                        }
                        indexPatterns.forEach { pattern ->
                            result.addElement(LookupElementBuilder.create(pattern))
                        }
                        return
                    }

                    // After an HTTP method -> suggest endpoints
                    val lastWord = getLastWord(trimmedStart)
                    if (httpMethods.contains(lastWord.uppercase())) {
                        commonEndpoints.forEach { endpoint ->
                            result.addElement(LookupElementBuilder.create("/$endpoint"))
                        }
                        indexPatterns.forEach { pattern ->
                            result.addElement(LookupElementBuilder.create("/$pattern"))
                        }
                        return
                    }

                    // After a path -> suggest path segments
                    val pathSegments = trimmedStart.split("/")
                    if (pathSegments.size >= 2) {
                        val lastSegment = pathSegments.last().trim()
                        if (lastSegment.isNotEmpty() && lastSegment != "###") {
                            listOf("_search", "_mapping", "_settings", "_doc", "_bulk", "_count")
                                .filter { it.startsWith(lastSegment.lowercase()) }
                                .forEach { segment ->
                                    result.addElement(LookupElementBuilder.create(segment))
                                }
                        }
                    }

                    // Inside JSON body -> suggest query DSL keywords & Painless keywords
                    if (isInsideJsonBody(start)) {
                        val lastJsonWord = getLastJsonWord(start)
                        if (isInsideScriptContext(start)) {
                            painlessKeywords
                                .filter { it.lowercase().startsWith(lastJsonWord.lowercase()) }
                                .forEach { kw ->
                                    result.addElement(LookupElementBuilder.create(kw).withTypeText("painless", true))
                                }
                        }
                        queryDslKeywords
                            .filter { it.startsWith(lastJsonWord.lowercase()) }
                            .forEach { keyword ->
                                result.addElement(LookupElementBuilder.create(keyword))
                            }

                        // Also try to suggest field names from mappings
                        suggestFieldNames(parameters, result, lastJsonWord)
                    }
                }
            }
        )
    }

    private fun isAtLineStart(text: String): Boolean {
        val trimmed = text.trim()
        return trimmed.isEmpty() ||
            trimmed.endsWith("\n") ||
            trimmed.endsWith("###")
    }

    private fun getLastWord(text: String): String {
        val trimmed = text.trimEnd()
        val lastSpace = trimmed.lastIndexOfAny(charArrayOf(' ', '\t', '/', '\n'))
        return if (lastSpace < 0) trimmed else trimmed.substring(lastSpace + 1)
    }

    private fun isInsideJsonBody(text: String): Boolean {
        val openBraces = text.count { it == '{' }
        val closeBraces = text.count { it == '}' }
        return openBraces > closeBraces
    }

    private fun isInsideScriptContext(text: String): Boolean {
        val recent = text.takeLast(300).lowercase()
        return recent.contains("\"script\"") || recent.contains("\"source\"") || recent.contains("\"painless\"")
    }

    private fun getLastJsonWord(text: String): String {
        val trimmed = text.trimEnd()
        // Look for the last key or value
        val lastSpecial = trimmed.lastIndexOfAny(charArrayOf('{', '}', ':', ',', '"', '\n', '\t', ' '))
        return if (lastSpecial < 0) trimmed else trimmed.substring(lastSpecial + 1).trim { it == '"' }
    }

    private fun suggestFieldNames(
        parameters: CompletionParameters,
        result: CompletionResultSet,
        prefix: String
    ) {
        // Get project and active connection
        val project = parameters.originalFile.project
        val profile = ConnectionService.getInstance().activeProfile
            ?: return

        // Try to extract index name from the current file/request
        val fileText = parameters.originalFile.text
        val indexName = extractIndexFromRequest(fileText)
            ?: return

        // Fetch field names asynchronously (use cached if available)
        val fields = mappingCache.getFieldNames(profile, indexName) { prof, idx ->
            fetchFieldNamesFromES(prof, idx)
        }

        if (fields.isEmpty()) return

        val lowerPrefix = prefix.lowercase()
        fields.forEach { field ->
            field.collectPaths().forEach { path ->
                if (path.lowercase().startsWith(lowerPrefix)) {
                    val element = LookupElementBuilder.create(path)
                        .withTypeText(field.type, true)
                    if (field.format != null) {
                        element.withTailText(" (${field.format})", true)
                    }
                    result.addElement(element)
                }
            }
        }
    }

    private fun extractIndexFromRequest(text: String): String? {
        // Try to find index in path like /index/_search
        val lines = text.lines()
        val pattern = Regex("""(GET|POST|PUT|DELETE|HEAD)\s+/([^/\s]+)/""")
        for (line in lines) {
            val trimmed = line.trim()
            val match = pattern.matchEntire(trimmed)
            if (match != null) {
                return match.groupValues[2]
            }
        }
        return null
    }

    private fun fetchFieldNamesFromES(profile: ConnectionProfile, indexName: String): List<FieldInfo>? {
        try {
            val client = app.elastic.esplugin.core.ClientFactory.createClient(profile)
            val transport = client._transport() as co.elastic.clients.transport.rest_client.RestClientTransport
            val restClient = transport.restClient()

            val request = Request("GET", "/$indexName/_mapping")
            val response = restClient.performRequest(request)
            val body = EntityUtils.toString(response.entity, StandardCharsets.UTF_8)
            client.close()

            return MappingCacheService.parseMapping(body)
        } catch (e: Exception) {
            return null
        }
    }

    companion object {
        const val CONTRIBUTOR_ID = "ElasticsearchCompletion"
    }
}
