package app.elastic.esplugin.editor

import com.intellij.lang.Language
import com.intellij.openapi.fileTypes.LanguageFileType
import javax.swing.Icon

/**
 * Language for Elasticsearch request files (.es).
 */
object EsLanguage : Language("ES")

/**
 * File type for `.es` Elasticsearch request files.
 *
 * Content format: REST-style requests like
 *   GET /index/_search
 *   {
 *     "query": { ... }
 *   }
 */
class EsFileType : LanguageFileType(EsLanguage) {
    companion object {
        @JvmField
        val INSTANCE: EsFileType = EsFileType()
    }

    override fun getName(): String = "Elasticsearch Request"
    override fun getDescription(): String = "Elasticsearch request file (.es)"
    override fun getDefaultExtension(): String = "es"
    override fun getIcon(): Icon? = null
}

/**
 * Represents a single parsed Elasticsearch request from an `.es` file.
 *
 * @property method HTTP method (GET, POST, PUT, DELETE, HEAD, etc.)
 * @property path the request path (e.g. `/index/_search`)
 * @property rawBody the request body text (may be empty)
 * @property lineStart 1-based line number where the request starts
 * @property lineEnd 1-based line number where the request ends
 * @property isBulk whether this is a `_bulk` NDJSON request
 * @property comments any comment lines preceding the request
 */
data class ParsedRequest(
    val method: String = "",
    val path: String = "",
    val rawBody: String = "",
    val lineStart: Int = 0,
    val lineEnd: Int = 0,
    val isBulk: Boolean = false,
    val comments: List<String> = emptyList()
) {
    /** Full first line as written in the file (e.g. "GET /index/_search") */
    val requestLine: String get() = if (path.isNotEmpty()) "$method $path" else method

    /** Whether this request has a body (non-blank rawBody). */
    val hasBody: Boolean get() = rawBody.trim().isNotEmpty()
}

/**
 * Parses `.es` file content into a list of [ParsedRequest] objects.
 *
 * Format:
 *   # comment line
 *   GET /index/_search
 *   {
 *     "query": { ... }
 *   }
 *
 *   ### separator (optional)
 *   POST /index/_doc
 *   { "field": "value" }
 *
 * Requests are separated by blank lines or `###` separators.
 * Comment lines start with `#` or `//`.
 */
class RequestParser {

    private val methodRegex = Regex("""^(GET|POST|PUT|DELETE|HEAD|PATCH|OPTIONS)\s+(\S+)""")

    fun parse(content: String): List<ParsedRequest> {
        val lines = content.lines()
        val requests = mutableListOf<ParsedRequest>()

        // Local state (not captured in closures to avoid smart-cast issues)
        var currentMethod: String? = null
        var currentPath: String? = null
        var currentBody: StringBuilder? = null
        var currentComments: MutableList<String> = mutableListOf()
        var lineStart = 0
        var inBody = false
        var braceDepth = 0

        fun flush() {
            val m = currentMethod
            val p = currentPath
            val b = currentBody
            if (m != null && p != null) {
                val body = b?.toString() ?: ""
                requests.add(
                    ParsedRequest(
                        method = m,
                        path = p,
                        rawBody = body.trim(),
                        lineStart = lineStart,
                        lineEnd = lineStart,
                        isBulk = p.contains("_bulk"),
                        comments = currentComments.toList()
                    )
                )
            }
            currentMethod = null
            currentPath = null
            currentBody = null
            currentComments = mutableListOf()
            inBody = false
            braceDepth = 0
        }

        lines.withIndex().forEach { (idx, line) ->
            val lineNum = idx + 1
            val trimmed = line.trim()

            // Separator line
            if (trimmed == "###" || trimmed.startsWith("###")) {
                flush()
                return@forEach
            }

            // Comment line
            if (trimmed.startsWith("#") || trimmed.startsWith("//")) {
                currentComments.add(trimmed)
                return@forEach
            }

            // Blank line - flush current request if we have one and not in body
            if (trimmed.isEmpty()) {
                if (currentMethod != null && !inBody) {
                    flush()
                }
                return@forEach
            }

            // Method + path line
            val match = methodRegex.matchEntire(trimmed)
            if (match != null && !inBody) {
                // If we already have a request in progress, flush it first
                if (currentMethod != null) {
                    flush()
                }
                currentMethod = match.groupValues[1]
                currentPath = match.groupValues[2]
                lineStart = lineNum
                return@forEach
            }

            // Body content - starts with { or [
            if ((trimmed.startsWith("{") || trimmed.startsWith("[")) && !inBody) {
                inBody = true
                currentBody = StringBuilder()
                currentBody!!.append(trimmed)
                braceDepth = countBraces(trimmed)
                return@forEach
            }

            // Inside body
            if (inBody) {
                currentBody!!.append("\n").append(trimmed)
                braceDepth += countBraces(trimmed)
                if (braceDepth <= 0) {
                    flush()
                }
                return@forEach
            }
        }

        flush()
        return requests
    }

    private fun countBraces(s: String): Int {
        var depth = 0
        for (c in s) {
            when (c) {
                '{', '[' -> depth++
                '}', ']' -> depth--
            }
        }
        return depth
    }
}
