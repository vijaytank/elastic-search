package app.elastic.esplugin.core

import java.nio.charset.StandardCharsets
import java.util.Base64

/**
 * Parsed endpoints from an Elastic Cloud ID.
 */
data class CloudEndpoints(
    val clusterName: String,
    val elasticsearchUrl: String,
    val kibanaUrl: String? = null
)

/**
 * Parses Elastic Cloud IDs (`<name>:<base64(domain$es-uuid$kibana-uuid)>`)
 * into Elasticsearch and Kibana HTTPS URLs.
 */
object CloudIdParser {

    /**
     * Parses an Elastic Cloud ID string.
     *
     * @throws IllegalArgumentException if the Cloud ID format is invalid.
     */
    fun parse(cloudId: String): CloudEndpoints {
        val trimmed = cloudId.trim()
        val colonIdx = trimmed.indexOf(':')
        require(colonIdx > 0 && colonIdx < trimmed.lastIndex) {
            "Invalid Cloud ID format: expected '<name>:<encoded>'"
        }
        val name = trimmed.substring(0, colonIdx).trim()
        val encoded = trimmed.substring(colonIdx + 1).trim()
        val decoded = try {
            String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8)
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("Invalid Base64 payload in Cloud ID", e)
        }

        val parts = decoded.split('$')
        require(parts.size >= 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
            "Invalid decoded Cloud ID payload: expected 'domain\$es-id[\$kibana-id]'"
        }

        val domain = parts[0].trim().trimEnd('/')
        val esId = parts[1].trim()
        val kibanaId = parts.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() }

        val esUrl = "https://$esId.$domain:443"
        val kibanaUrl = kibanaId?.let { "https://$it.$domain:443" }

        return CloudEndpoints(
            clusterName = name,
            elasticsearchUrl = esUrl,
            kibanaUrl = kibanaUrl
        )
    }
}
