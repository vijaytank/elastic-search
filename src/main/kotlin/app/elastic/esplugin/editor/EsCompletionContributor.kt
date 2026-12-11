package app.elastic.esplugin.editor

import com.intellij.codeInsight.completion.CompletionContributor
import com.intellij.codeInsight.completion.CompletionParameters
import com.intellij.codeInsight.completion.CompletionResultSet
import com.intellij.codeInsight.completion.CompletionType
import com.intellij.codeInsight.completion.CompletionProvider
import com.intellij.codeInsight.lookup.LookupElementBuilder
import com.intellij.openapi.editor.Document
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.patterns.PlatformPatterns
import com.intellij.psi.PsiFile
import com.intellij.util.ProcessingContext

/**
 * Provides static completion for Elasticsearch DSL keywords in `.es` files.
 *
 * Completes:
 * - HTTP methods: GET, POST, PUT, DELETE, HEAD, PATCH, OPTIONS
 * - Common endpoints: _search, _mapping, _settings, _cat/indices, _cat/nodes, etc.
 * - Index patterns and common paths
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

    private val esLanguage = EsLanguage

    init {
        extend(
            CompletionType.BASIC,
            PlatformPatterns.psiElement().withLanguage(esLanguage),
            object : CompletionProvider<CompletionParameters>() {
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

                    // Determine completion type based on context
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

                    // After a path -> suggest more path segments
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

    companion object {
        const val CONTRIBUTOR_ID = "ElasticsearchCompletion"
    }
}
