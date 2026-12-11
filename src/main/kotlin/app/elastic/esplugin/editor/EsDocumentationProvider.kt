package app.elastic.esplugin.editor

import com.intellij.lang.documentation.AbstractDocumentationProvider
import com.intellij.psi.PsiElement

/**
 * Provides Quick Documentation (`Ctrl+Q` / hover) for Elasticsearch & OpenSearch
 * REST API endpoints and Query DSL keywords inside `.es` files.
 */
class EsDocumentationProvider : AbstractDocumentationProvider() {

    override fun generateDoc(element: PsiElement?, originalElement: PsiElement?): String? {
        val rawText = (originalElement ?: element)?.text?.trim()?.trim('"', '\'', '/') ?: return null
        if (rawText.isEmpty()) return null

        val entry = DOCS[rawText] ?: DOCS[rawText.lowercase()] ?: return null
        return buildString {
            append("<html><body>")
            append("<h3><code>").append(rawText).append("</code></h3>")
            append("<p>").append(entry.summary).append("</p>")
            if (entry.example.isNotEmpty()) {
                append("<pre><code>").append(entry.example).append("</code></pre>")
            }
            append("<p><a href=\"").append(entry.url).append("\">Official Documentation</a></p>")
            append("</body></html>")
        }
    }

    private data class DocEntry(val summary: String, val example: String = "", val url: String)

    companion object {
        private const val ES_BASE = "https://www.elastic.co/guide/en/elasticsearch/reference/current"

        private val DOCS = mapOf(
            "_search" to DocEntry(
                "Execute a search query and return matching hits, aggregations, and total counts.",
                "POST /my-index/_search\n{\n  \"query\": { \"match_all\": {} }\n}",
                "$ES_BASE/search-search.html"
            ),
            "_bulk" to DocEntry(
                "Perform multiple index, create, update, or delete operations in a single NDJSON request.",
                "POST /_bulk\n{\"index\":{\"_index\":\"idx\",\"_id\":\"1\"}}\n{\"field\":\"value\"}",
                "$ES_BASE/docs-bulk.html"
            ),
            "_reindex" to DocEntry(
                "Copy documents from a source index to a destination index, " +
                    "optionally filtering or transforming via Painless script.",
                "POST /_reindex\n{\"source\":{\"index\":\"src\"},\"dest\":{\"index\":\"dst\"}}",
                "$ES_BASE/docs-reindex.html"
            ),
            "_query" to DocEntry(
                "Execute an ES|QL (Elasticsearch Piped Query Language) query (Elasticsearch 8.11+).",
                "POST /_query?format=json\n{\"query\":\"FROM logs-* | LIMIT 25\"}",
                "$ES_BASE/esql-rest.html"
            ),
            "_sql" to DocEntry(
                "Execute a SQL query against Elasticsearch or OpenSearch indices.",
                "POST /_sql?format=json\n{\"query\":\"SELECT * FROM logs-* LIMIT 25\"}",
                "$ES_BASE/sql-rest.html"
            ),
            "_cat/indices" to DocEntry(
                "List indices with health, status, primary/replica shard counts, document counts, and store size.",
                "GET /_cat/indices?v&s=index",
                "$ES_BASE/cat-indices.html"
            ),
            "_cat/nodes" to DocEntry(
                "List cluster nodes with roles, version, heap usage, CPU, and network address.",
                "GET /_cat/nodes?v",
                "$ES_BASE/cat-nodes.html"
            ),
            "bool" to DocEntry(
                "Compound query that matches documents matching boolean combinations of " +
                    "<code>must</code>, <code>filter</code>, <code>should</code>, and <code>must_not</code> clauses.",
                "\"bool\": { \"must\": [...], \"filter\": [...] }",
                "$ES_BASE/query-dsl-bool-query.html"
            ),
            "match" to DocEntry(
                "Full-text query that analyzes the input text and searches for matching terms.",
                "\"match\": { \"message\": \"timeout error\" }",
                "$ES_BASE/query-dsl-match-query.html"
            ),
            "term" to DocEntry(
                "Exact-value query on unanalyzed keyword, numeric, boolean, or date fields.",
                "\"term\": { \"status\": \"200\" }",
                "$ES_BASE/query-dsl-term-query.html"
            ),
            "range" to DocEntry(
                "Matches documents with field values within a specified lower/upper bound " +
                    "(<code>gt</code>, <code>gte</code>, <code>lt</code>, <code>lte</code>).",
                "\"range\": { \"@timestamp\": { \"gte\": \"now-1h\" } }",
                "$ES_BASE/query-dsl-range-query.html"
            ),
            "aggs" to DocEntry(
                "Compute metrics, buckets, and histograms over matching documents.",
                "\"aggs\": { \"by_status\": { \"terms\": { \"field\": \"status\" } } }",
                "$ES_BASE/search-aggregations.html"
            ),
            "script" to DocEntry(
                "Execute a Painless script for custom scoring, runtime fields, or document updates.",
                "\"script\": { \"lang\": \"painless\", \"source\": \"ctx._source.count += params.inc\" }",
                "$ES_BASE/modules-scripting-painless.html"
            )
        )
    }
}
