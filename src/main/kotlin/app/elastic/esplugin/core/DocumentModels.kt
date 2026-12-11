package app.elastic.esplugin.core

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ObjectNode
import java.time.Instant

/**
 * A single Elasticsearch document hit from a search response.
 *
 * @property index the index name
 * @property id the document id
 * @property source the _source JSON content
 * @property version the document version (for optimistic concurrency)
 * @property seqNo the sequence number (for optimistic concurrency)
 * @property primaryTerm the primary term (for optimistic concurrency)
 * @property found whether the document was found
 */
data class DocumentHit(
    val index: String,
    val id: String,
    val source: JsonNode?,
    val version: Long? = null,
    val seqNo: Long? = null,
    val primaryTerm: Long? = null,
    val found: Boolean = true,
    val sortValues: List<Any>? = null
) {
    /** Pretty-printed source JSON for display. */
    val sourcePretty: String
        get() {
            if (source == null) return "null"
            return com.fasterxml.jackson.databind.ObjectMapper()
                .writerWithDefaultPrettyPrinter()
                .writeValueAsString(source)
        }
}

/**
 * Result of a document search query.
 *
 * @property hits the document hits
 * @property total total number of matching documents
 * @property took milliseconds the query took
 * @property timedOut whether the query timed out
 */
data class DocumentSearchResult(
    val hits: List<DocumentHit>,
    val total: Long,
    val took: Long,
    val timedOut: Boolean
) {
    val hasMore: Boolean get() = hits.size < total
}

/**
 * Parameters for searching documents in an index.
 *
 * @property index the index name
 * @property queryString optional query_string query
 * @property sort optional sort field (e.g. "@timestamp:desc")
 * @property size number of results per page
 * @property searchAfter optional search_after value for deep paging
 */
data class DocumentSearchParams(
    val index: String,
    val queryString: String? = null,
    val sort: String? = null,
    val size: Int = 25,
    val from: Int = 0,
    val searchAfter: List<Any>? = null,
    val useKql: Boolean = false
)
