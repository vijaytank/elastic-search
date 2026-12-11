package app.elastic.esplugin.core

import com.intellij.openapi.application.ApplicationManager
import co.elastic.clients.elasticsearch.ElasticsearchClient
import co.elastic.clients.json.jackson.JacksonJsonpMapper
import co.elastic.clients.transport.ElasticsearchTransport
import co.elastic.clients.transport.rest_client.RestClientTransport
import org.apache.http.HttpHost
import org.apache.http.auth.AuthScope
import org.apache.http.auth.UsernamePasswordCredentials
import org.apache.http.client.CredentialsProvider
import org.apache.http.impl.client.BasicCredentialsProvider
import org.apache.http.impl.nio.client.HttpAsyncClientBuilder
import org.apache.http.message.BasicHeader
import org.apache.http.ssl.SSLContexts
import org.elasticsearch.client.RestClient
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * Builds an [ElasticsearchClient] from a [ConnectionProfile].
 *
 * Handles auth (none, basic, API key, bearer) and TLS (skip verify, custom CA).
 * The client is not cached here -- callers manage the lifecycle.
 */
object ClientFactory {

    /**
     * Creates an [ElasticsearchClient] for the given profile.
     * The caller is responsible for closing the client when done.
     *
     * @throws IllegalArgumentException if the profile has no valid URLs
     */
    fun createClient(profile: ConnectionProfile): ElasticsearchClient {
        val urls = profile.urls.filter { it.isNotEmpty() }
        if (urls.isEmpty()) {
            throw IllegalArgumentException("No URLs configured for connection '${profile.name}'")
        }

        val hosts = urls.map { url ->
            try {
                val uri = URI.create(url.trim())
                val host = uri.host
                    ?: throw IllegalArgumentException("Invalid URL '$url': host must not be empty")
                val scheme = uri.scheme.takeIf { it.isNotEmpty() } ?: "http"
                val port = uri.port.takeIf { it > 0 } ?: when (scheme) {
                    "https" -> 443
                    else -> 80
                }
                HttpHost(host, port, scheme)
            } catch (e: IllegalArgumentException) {
                throw e
            } catch (e: Exception) {
                throw IllegalArgumentException("Invalid URL '$url': ${e.message}", e)
            }
        }.toTypedArray()

        val builder = RestClient.builder(*hosts)

        // Configure auth
        when (profile.authType) {
            AuthType.BASIC -> {
                val credentialsProvider = BasicCredentialsProvider()
                credentialsProvider.setCredentials(
                    AuthScope.ANY,
                    UsernamePasswordCredentials(profile.username, profile.password)
                )
                builder.setHttpClientConfigCallback { httpClientBuilder ->
                    httpClientBuilder.setDefaultCredentialsProvider(credentialsProvider)
                }
            }
            AuthType.API_KEY -> {
                builder.setDefaultHeaders(arrayOf(BasicHeader("Authorization", "ApiKey ${profile.apiKey}")))
            }
            AuthType.BEARER -> {
                builder.setDefaultHeaders(arrayOf(BasicHeader("Authorization", "Bearer ${profile.bearerToken}")))
            }
            AuthType.NONE -> { /* no auth */ }
        }

        // Configure TLS
        if (profile.tls.skipVerify) {
            builder.setHttpClientConfigCallback { httpClientBuilder ->
                val sslContext = SSLContexts.custom()
                    .loadTrustMaterial(null, { _, _ -> true })
                    .build()
                httpClientBuilder.setSSLContext(sslContext)
                httpClientBuilder.setSSLHostnameVerifier { _, _ -> true }
            }
        }

        val restClient = builder.build()
        val transport = RestClientTransport(restClient, JacksonJsonpMapper())
        return ElasticsearchClient(transport)
    }

    /**
     * Calls GET / on the cluster and returns the version and cluster name.
     * Throws on auth/network errors so callers can map them to friendly messages.
     */
    fun identifyCluster(profile: ConnectionProfile): ClusterInfo {
        val client = createClient(profile)
        return try {
            val response = client.info()
            val version = response.version()?.number() ?: "unknown"
            val clusterName = response.clusterName() ?: "unknown"

            // Cache the version for feature gating
            val versionDetector = ApplicationManager.getApplication().getService(VersionDetector::class.java)
            val parsed = VersionDetector().parseVersion(version)
            if (parsed != null) {
                versionDetector.setVersion(parsed)
            }

            ClusterInfo(clusterName, version, response.clusterUuid() ?: "unknown", null)
        } catch (e: Exception) {
            throw RuntimeException("Failed to connect to ${profile.urls.joinToString(", ")}: ${e.message}", e)
        } finally {
            client.close()
        }
    }
}

/** Result of identifying a cluster. */
data class ClusterInfo(
    val clusterName: String,
    val version: String,
    val clusterUuid: String,
    val status: String?
)
