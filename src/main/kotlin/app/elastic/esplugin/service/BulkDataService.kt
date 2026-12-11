package app.elastic.esplugin.service

import app.elastic.esplugin.core.ConnectionProfile
import app.elastic.esplugin.core.RequestExecutor
import app.elastic.esplugin.editor.ParsedRequest
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import com.intellij.openapi.progress.ProgressIndicator
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileReader
import java.io.FileWriter
import java.nio.charset.StandardCharsets

/**
 * Format for streamed export and import.
 */
enum class DataFormat {
    JSON,
    CSV,
    DUMP_NDJSON
}

/**
 * Summary of a bulk import run.
 */
data class ImportReport(
    val totalDocs: Int,
    val succeeded: Int,
    val failed: Int,
    val errors: List<String> = emptyList()
)

/**
 * Streamed index export (scroll) and bulk import (NDJSON Dump, JSON, CSV).
 * All HTTP traffic routes through [RequestExecutor] so read-only mode (F30) is strictly enforced.
 */
@Suppress(
    "MagicNumber",
    "LongParameterList",
    "LongMethod",
    "CyclomaticComplexMethod",
    "NestedBlockDepth",
    "LoopWithTooManyJumpStatements"
)
class BulkDataService(
    private val executor: RequestExecutor = RequestExecutor()
) {
    private val mapper = ObjectMapper()

    /**
     * Exports all documents from [index] using scroll API into [outputFile].
     */
    fun exportIndex(
        profile: ConnectionProfile,
        index: String,
        format: DataFormat,
        outputFile: File,
        batchSize: Int = 500,
        indicator: ProgressIndicator? = null
    ): Int {
        var totalExported = 0
        val initBody = """{"size":$batchSize,"query":{"match_all":{}}}"""
        val initRes = executor.execute(
            profile,
            ParsedRequest("POST", "/$index/_search?scroll=2m", rawBody = initBody),
            indicator = indicator
        )
        if (!initRes.isSuccess) {
            throw IllegalStateException(initRes.error ?: "Export failed (${initRes.statusCode})")
        }

        var root = mapper.readTree(initRes.body)
        var scrollId = root.path("_scroll_id").asText("")
        var hits = root.path("hits").path("hits")
        val allCsvKeys = linkedSetOf<String>()
        val collectedCsvRows = mutableListOf<Pair<String, JsonNode>>()

        BufferedWriter(FileWriter(outputFile, StandardCharsets.UTF_8)).use { writer ->
            if (format == DataFormat.JSON) writer.write("[\n")
            var firstJson = true

            try {
                while (hits.isArray && hits.size() > 0) {
                    indicator?.checkCanceled()
                    for (hit in hits) {
                        val id = hit.path("_id").asText("")
                        val src = hit.path("_source")
                        when (format) {
                            DataFormat.DUMP_NDJSON -> {
                                val meta = mapper.writeValueAsString(
                                    mapOf("index" to mapOf("_index" to index, "_id" to id))
                                )
                                writer.write(meta)
                                writer.newLine()
                                writer.write(mapper.writeValueAsString(src))
                                writer.newLine()
                            }
                            DataFormat.JSON -> {
                                if (!firstJson) writer.write(",\n")
                                firstJson = false
                                val obj = mapper.createObjectNode().apply {
                                    put("_id", id)
                                    set<JsonNode>("_source", src)
                                }
                                writer.write(mapper.writeValueAsString(obj))
                            }
                            DataFormat.CSV -> {
                                if (src.isObject) {
                                    src.fieldNames().forEach { allCsvKeys.add(it) }
                                }
                                collectedCsvRows.add(id to src)
                            }
                        }
                        totalExported++
                    }

                    if (scrollId.isBlank()) break
                    val nextBody = mapper.writeValueAsString(mapOf("scroll" to "2m", "scroll_id" to scrollId))
                    val nextRes = executor.execute(
                        profile,
                        ParsedRequest("POST", "/_search/scroll", rawBody = nextBody),
                        indicator = indicator
                    )
                    if (!nextRes.isSuccess) break
                    root = mapper.readTree(nextRes.body)
                    scrollId = root.path("_scroll_id").asText(scrollId)
                    hits = root.path("hits").path("hits")
                }

                if (format == DataFormat.JSON) {
                    writer.write("\n]\n")
                } else if (format == DataFormat.CSV) {
                    val cols = listOf("_id") + allCsvKeys.toList()
                    writer.write(cols.joinToString(",") { escapeCsv(it) })
                    writer.newLine()
                    for ((id, src) in collectedCsvRows) {
                        val row = cols.map { col ->
                            if (col == "_id") {
                                escapeCsv(id)
                            } else {
                                val cell = src.get(col)
                                val cellStr = cell?.let { if (it.isValueNode) it.asText() else it.toString() } ?: ""
                                escapeCsv(cellStr)
                            }
                        }
                        writer.write(row.joinToString(","))
                        writer.newLine()
                    }
                }
            } finally {
                if (scrollId.isNotBlank()) {
                    val clearBody = mapper.writeValueAsString(mapOf("scroll_id" to scrollId))
                    runCatching {
                        executor.execute(profile, ParsedRequest("DELETE", "/_search/scroll", rawBody = clearBody))
                    }
                }
            }
        }
        return totalExported
    }

    /**
     * Imports documents from [inputFile] (NDJSON Dump, JSON array, or CSV) into [targetIndex]
     * using `_bulk` in chunks of [batchSize].
     */
    fun importFile(
        profile: ConnectionProfile,
        targetIndex: String,
        format: DataFormat,
        inputFile: File,
        batchSize: Int = 500,
        indicator: ProgressIndicator? = null
    ): ImportReport {
        val docs = when (format) {
            DataFormat.DUMP_NDJSON -> parseNdjsonDump(inputFile)
            DataFormat.JSON -> parseJsonArray(inputFile)
            DataFormat.CSV -> parseCsv(inputFile)
        }

        var succeeded = 0
        var failed = 0
        val errors = mutableListOf<String>()

        for (chunk in docs.chunked(batchSize)) {
            indicator?.checkCanceled()
            val bulkPayload = buildString {
                for ((id, docJson) in chunk) {
                    val action = if (id != null) {
                        mapOf("index" to mapOf("_index" to targetIndex, "_id" to id))
                    } else {
                        mapOf("index" to mapOf("_index" to targetIndex))
                    }
                    append(mapper.writeValueAsString(action)).append("\n")
                    append(docJson).append("\n")
                }
            }
            val res = executor.execute(
                profile,
                ParsedRequest("POST", "/_bulk", rawBody = bulkPayload),
                indicator = indicator
            )
            if (!res.isSuccess) {
                throw IllegalStateException(res.error ?: "Bulk import failed (${res.statusCode})")
            }
            val root = mapper.readTree(res.body)
            val items = root.path("items")
            for (item in items) {
                val op = item.fields().next().value
                val status = op.path("status").asInt(500)
                if (status in 200..299) {
                    succeeded++
                } else {
                    failed++
                    if (errors.size < 20) {
                        errors.add(op.path("error").path("reason").asText("HTTP $status"))
                    }
                }
            }
        }
        return ImportReport(totalDocs = docs.size, succeeded = succeeded, failed = failed, errors = errors)
    }

    internal fun parseNdjsonDump(file: File): List<Pair<String?, String>> {
        val lines = BufferedReader(FileReader(file, StandardCharsets.UTF_8)).readLines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val docs = mutableListOf<Pair<String?, String>>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val node = mapper.readTree(line)
            if (node.has("index") || node.has("create")) {
                val op = node.get("index") ?: node.get("create")
                val id = op.path("_id").asText("").takeIf { it.isNotEmpty() }
                if (i + 1 < lines.size) {
                    docs.add(id to lines[i + 1])
                    i += 2
                    continue
                }
            }
            val id = node.get("_id")?.asText()?.takeIf { it.isNotEmpty() }
            val source = if (node.has("_source")) mapper.writeValueAsString(node.get("_source")) else line
            docs.add(id to source)
            i++
        }
        return docs
    }

    internal fun parseJsonArray(file: File): List<Pair<String?, String>> {
        val root = mapper.readTree(file)
        require(root.isArray) { "JSON import expects a top-level JSON array" }
        return root.map { node ->
            val id = node.get("_id")?.asText()?.takeIf { it.isNotEmpty() }
            val source = if (node.has("_source")) {
                mapper.writeValueAsString(node.get("_source"))
            } else {
                mapper.writeValueAsString(node)
            }
            id to source
        }
    }

    internal fun parseCsv(file: File): List<Pair<String?, String>> {
        val lines = BufferedReader(FileReader(file, StandardCharsets.UTF_8)).readLines()
            .filter { it.isNotBlank() }
        if (lines.size < 2) return emptyList()
        val headers = splitCsvLine(lines.first())
        val docs = mutableListOf<Pair<String?, String>>()
        for (line in lines.drop(1)) {
            val values = splitCsvLine(line)
            var id: String? = null
            val obj: ObjectNode = mapper.createObjectNode()
            headers.forEachIndexed { idx, header ->
                val valStr = values.getOrElse(idx) { "" }
                if (header == "_id") {
                    id = valStr.takeIf { it.isNotEmpty() }
                } else {
                    obj.put(header, valStr)
                }
            }
            docs.add(id to mapper.writeValueAsString(obj))
        }
        return docs
    }

    private fun splitCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' && inQuotes && i + 1 < line.length && line[i + 1] == '"' -> {
                    current.append('"')
                    i++
                }
                c == '"' -> inQuotes = !inQuotes
                c == ',' && !inQuotes -> {
                    result.add(current.toString())
                    current.clear()
                }
                else -> current.append(c)
            }
            i++
        }
        result.add(current.toString())
        return result
    }

    private fun escapeCsv(value: String): String {
        return if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }
}
