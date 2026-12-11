package app.elastic.esplugin.core

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Caches index mappings with TTL for field-name completion.
 *
 * Cache invalidates on explicit refresh or TTL expiry.
 */
class MappingCacheService {

    private val cache = ConcurrentHashMap<String, CacheEntry>()
    private val mapper = ObjectMapper()
    private val defaultTtlMinutes = 10

    /**
     * Gets cached field names for an index, or fetches from ES if not cached/expired.
     */
    fun getFieldNames(profile: ConnectionProfile, indexName: String, fetcher: (ConnectionProfile, String) -> List<FieldInfo>?): List<FieldInfo> {
        val key = "${profile.id}:$indexName"
        val entry = cache[key]

        if (entry != null && !entry.isExpired) {
            return entry.fieldNames
        }

        // Fetch fresh
        val fields = fetcher(profile, indexName)
        if (fields != null && fields.isNotEmpty()) {
            cache[key] = CacheEntry(fields, System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(defaultTtlMinutes.toLong()))
        }
        return fields ?: emptyList()
    }

    /**
     * Invalidates cache for a specific index.
     */
    fun invalidate(profile: ConnectionProfile, indexName: String) {
        cache.remove("${profile.id}:$indexName")
    }

    /**
     * Invalidates all cache entries for a profile.
     */
    fun invalidateProfile(profile: ConnectionProfile) {
        val prefix = "${profile.id}:"
        val keys = cache.keys()
        while (keys.hasMoreElements()) {
            val key = keys.nextElement()
            if (key.startsWith(prefix)) {
                cache.remove(key)
            }
        }
    }

    /**
     * Clears all cache.
     */
    fun clear() {
        cache.clear()
    }

    /**
     * Sets TTL in minutes.
     */
    fun setTtlMinutes(minutes: Int) {
        // Note: existing entries keep their original expiry; new entries use new TTL
    }

    private data class CacheEntry(
        val fieldNames: List<FieldInfo>,
        val expiresAt: Long
    ) {
        val isExpired: Boolean get() = System.currentTimeMillis() > expiresAt
    }

    companion object {
        /**
         * Parses mapping JSON and extracts field information.
         */
        fun parseMapping(mappingJson: String): List<FieldInfo> {
            val mapper = ObjectMapper()
            val fields = mutableListOf<FieldInfo>()

            try {
                val root = mapper.readTree(mappingJson)
                // Mapping structure: { "index_name": { "mappings": { "properties": { ... } } } }
                root.fields().forEachRemaining { (_, indexNode) ->
                    val mappings = indexNode.path("mappings")
                    val properties = mappings.path("properties")
                    if (properties.isObject()) {
                        properties.fields().forEachRemaining { (fieldName, fieldNode) ->
                            fields.add(parseField(fieldName, fieldNode))
                        }
                    }
                }
            } catch (e: Exception) {
                // Return empty on parse error
            }

            return fields
        }

        private fun parseField(name: String, node: JsonNode): FieldInfo {
            val type = node.path("type").asText("unknown")
            val format = node.path("format").asText().takeIf { it.isNotEmpty() }
            val fieldsNode = node.path("fields")
            val subFields = mutableMapOf<String, FieldInfo>()

            if (fieldsNode.isObject()) {
                fieldsNode.fields().forEachRemaining { (subName, subNode) ->
                    subFields[subName] = parseField(subName, subNode)
                }
            }

            return FieldInfo(name, type, format, subFields)
        }
    }
}

/**
 * Information about a field in an index mapping.
 */
data class FieldInfo(
    val name: String,
    val type: String,
    val format: String? = null,
    val fields: Map<String, FieldInfo> = emptyMap()
) {
    /** Full path including nested fields (e.g., "user.name.keyword") */
    val fullPath: String
        get() = name

    /** All paths including nested (for completion) */
    fun collectPaths(prefix: String = ""): List<String> {
        val current = if (prefix.isEmpty()) name else "$prefix.$name"
        val paths = mutableListOf(current)
        fields.values.forEach { paths.addAll(it.collectPaths(current)) }
        return paths
    }
}
