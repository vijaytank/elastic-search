package app.elastic.esplugin.core

import app.elastic.esplugin.settings.ConnectionSettings
import com.intellij.openapi.application.ApplicationManager
import co.elastic.clients.elasticsearch.ElasticsearchClient
import co.elastic.clients.json.jackson.JacksonJsonpMapper
import co.elastic.clients.transport.rest_client.RestClientTransport
import org.apache.http.Header
import org.apache.http.HttpHost
import org.apache.http.message.BasicHeader
import org.apache.http.ssl.SSLContexts
import org.elasticsearch.client.RestClient
import java.io.FileInputStream
import java.net.URI
import java.security.KeyStore
import java.security.cert.CertificateFactory
import javax.net.ssl.SSLContext

/**
 * Builds an [ElasticsearchClient] or raw [RestClient] from a [ConnectionProfile].
 *
 * Handles auth (none, basic, API key, bearer), TLS (skip verify, custom CA),
 * default headers, and timeouts from [ConnectionSettings].
 * The client is not cached here -- callers manage the lifecycle.
 */
object ClientFactory {

    /**
     * Creates a low-level [RestClient] for the given profile.
     * The caller is responsible for closing the client when done.
     *
     * @throws IllegalArgumentException if the profile has no valid URLs or invalid CA cert
     */
    fun createRestClient(profile: ConnectionProfile): RestClient {
        val urls = profile.urls.map { it.trim() }.filter { it.isNotEmpty() }
        if (urls.isEmpty()) {
            throw IllegalArgumentException("No URLs configured for connection '${profile.name}'")
        }

        val hosts = urls.map { url -> parseHttpHost(url) }.toTypedArray()
        val builder = RestClient.builder(*hosts)

        // Configure auth + default headers
        val headers = buildHeaders(profile)
        if (headers.isNotEmpty()) {
            builder.setDefaultHeaders(headers.toTypedArray())
        }

        // Configure timeouts from settings (safe when Application is null in unit tests)
        val settings = ApplicationManager.getApplication()?.getService(ConnectionSettings::class.java)
        val connectTimeout = settings?.connectTimeoutMs ?: 10_000
        val socketTimeout = settings?.socketTimeoutMs ?: 30_000
        builder.setRequestConfigCallback { requestConfigBuilder ->
            requestConfigBuilder
                .setConnectTimeout(connectTimeout)
                .setSocketTimeout(socketTimeout)
        }

        // Configure TLS in a single HttpClientConfigCallback
        val sslContext = buildSslContext(profile)
        if (sslContext != null || profile.tls.skipVerify) {
            builder.setHttpClientConfigCallback { httpClientBuilder ->
                if (sslContext != null) {
                    httpClientBuilder.setSSLContext(sslContext)
                }
                if (profile.tls.skipVerify) {
                    httpClientBuilder.setSSLHostnameVerifier { _, _ -> true }
                }
                httpClientBuilder
            }
        }

        return builder.build()
    }

    /**
     * Creates an [ElasticsearchClient] for the given profile.
     * The caller is responsible for closing the client when done.
     *
     * @throws IllegalArgumentException if the profile has no valid URLs
     */
    fun createClient(profile: ConnectionProfile): ElasticsearchClient {
        val restClient = createRestClient(profile)
        val transport = RestClientTransport(restClient, JacksonJsonpMapper())
        return ElasticsearchClient(transport)
    }

    private fun parseHttpHost(url: String): HttpHost {
        return try {
            val uri = URI.create(url)
            val host = uri.host
                ?: throw IllegalArgumentException("Invalid URL '$url': host must not be empty")
            val scheme = uri.scheme?.takeIf { it.isNotEmpty() } ?: "http"
            val port = uri.port.takeIf { it > 0 } ?: if (scheme == "https") 443 else 80
            HttpHost(host, port, scheme)
        } catch (e: Exception) {
            throw (e as? IllegalArgumentException)
                ?: IllegalArgumentException("Invalid URL '$url': ${e.message}", e)
        }
    }

    private fun buildHeaders(profile: ConnectionProfile): List<Header> {
        val headers = mutableListOf<Header>()
        when (profile.authType) {
            AuthType.BASIC -> {
                val credentials = "${profile.username}:${profile.password}"
                val encoded = java.util.Base64.getEncoder().encodeToString(
                    credentials.toByteArray(java.nio.charset.StandardCharsets.UTF_8)
                )
                headers.add(BasicHeader("Authorization", "Basic $encoded"))
            }
            AuthType.API_KEY -> {
                headers.add(BasicHeader("Authorization", "ApiKey ${profile.apiKey}"))
            }
            AuthType.BEARER -> {
                headers.add(BasicHeader("Authorization", "Bearer ${profile.bearerToken}"))
            }
            AuthType.NONE -> { /* no auth */ }
        }
        profile.defaultHeaders.forEach { (k, v) ->
            if (k.isNotBlank()) {
                headers.add(BasicHeader(k, v))
            }
        }
        return headers
    }

    private fun buildSslContext(profile: ConnectionProfile): SSLContext? {
        if (profile.tls.skipVerify) {
            return SSLContexts.custom()
                .loadTrustMaterial(null) { _, _ -> true }
                .build()
        }
        val caPath = profile.tls.caCertPath?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val certFactory = CertificateFactory.getInstance("X.509")
        val keyStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            FileInputStream(caPath).use { fis ->
                val certs = certFactory.generateCertificates(fis)
                certs.forEachIndexed { idx, cert ->
                    setCertificateEntry("ca-$idx", cert)
                }
            }
        }
        return SSLContexts.custom()
            .loadTrustMaterial(keyStore, null)
            .build()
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
