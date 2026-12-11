package app.elastic.esplugin.core

import app.elastic.esplugin.settings.ConnectionSettings
import com.intellij.openapi.application.ApplicationManager
import co.elastic.clients.elasticsearch.ElasticsearchClient
import co.elastic.clients.json.jackson.JacksonJsonpMapper
import co.elastic.clients.transport.rest_client.RestClientTransport
import com.fasterxml.jackson.databind.ObjectMapper
import org.apache.http.Header
import org.apache.http.HttpHost
import org.apache.http.message.BasicHeader
import org.apache.http.ssl.SSLContexts
import org.apache.http.util.EntityUtils
import org.elasticsearch.client.Request
import org.elasticsearch.client.RestClient
import java.io.FileInputStream
import java.net.URI
import java.nio.charset.StandardCharsets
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
        val effectiveProfile = SshTunnelManager.resolveEffectiveProfile(profile)
        val urls = effectiveProfile.urls.map { it.trim() }.filter { it.isNotEmpty() }
        if (urls.isEmpty()) {
            throw IllegalArgumentException("No URLs configured for connection '${profile.name}'")
        }

        val hosts = urls.map { url -> parseHttpHost(url) }.toTypedArray()
        val builder = RestClient.builder(*hosts)

        // Configure auth + default headers
        val headers = buildHeaders(effectiveProfile)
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

        // Configure TLS + AWS SigV4 in a single HttpClientConfigCallback
        val sslContext = buildSslContext(effectiveProfile)
        val useSigV4 = effectiveProfile.authType == AuthType.AWS_SIGV4
        val originalHost = URI.create(profile.urls.first().trim()).let { uri ->
            if (uri.port > 0) "${uri.host}:${uri.port}" else (uri.host ?: "localhost")
        }
        if (sslContext != null || effectiveProfile.tls.skipVerify || useSigV4) {
            builder.setHttpClientConfigCallback { httpClientBuilder ->
                if (sslContext != null) {
                    httpClientBuilder.setSSLContext(sslContext)
                }
                if (effectiveProfile.tls.skipVerify) {
                    httpClientBuilder.setSSLHostnameVerifier { _, _ -> true }
                }
                if (useSigV4) {
                    httpClientBuilder.addInterceptorLast(
                        AwsSigV4Signer(effectiveProfile.awsConfig, originalHost)
                    )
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
            AuthType.AWS_SIGV4, AuthType.NONE -> { /* SigV4 handled by interceptor */ }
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
     * Calls GET / (or /api/status for Kibana) on the cluster and returns version, engine, and cluster name.
     * Uses raw [RestClient] so it works across all ES (5.x-9.x), OpenSearch (1.x-2.x),
     * AWS Managed / Serverless OpenSearch, and Kibana without client-version deserialization errors.
     */
    fun identifyCluster(profile: ConnectionProfile): ClusterInfo {
        val restClient = createRestClient(profile)
        val mapper = ObjectMapper()
        return try {
            if (profile.engineType == EngineType.KIBANA) {
                val response = restClient.performRequest(Request("GET", "/api/status"))
                val body = response.entity?.let { EntityUtils.toString(it, StandardCharsets.UTF_8) } ?: "{}"
                val root = mapper.readTree(body)
                val version = root.path("version").path("number").asText("unknown")
                val name = root.path("name").asText(profile.name.ifBlank { "Kibana" })
                updateVersionDetector(version, EngineType.KIBANA)
                return ClusterInfo(name, version, "kibana", "green", EngineType.KIBANA)
            }

            if (profile.engineType == EngineType.OPENSEARCH_SERVERLESS ||
                (profile.authType == AuthType.AWS_SIGV4 && profile.awsConfig.service == "aoss")
            ) {
                // AOSS does not support GET / cluster info; verify connectivity via _cat/indices
                restClient.performRequest(Request("GET", "/_cat/indices?format=json"))
                updateVersionDetector("2.0.0", EngineType.OPENSEARCH_SERVERLESS)
                return ClusterInfo(
                    profile.name.ifBlank { "OpenSearch Serverless" },
                    "serverless",
                    "aoss",
                    "green",
                    EngineType.OPENSEARCH_SERVERLESS
                )
            }

            val response = restClient.performRequest(Request("GET", "/"))
            val body = response.entity?.let { EntityUtils.toString(it, StandardCharsets.UTF_8) } ?: "{}"
            val root = mapper.readTree(body)
            val versionNode = root.path("version")
            val version = versionNode.path("number").asText("unknown")
            val distribution = versionNode.path("distribution").asText("")
            val engine = when {
                profile.engineType != EngineType.AUTO -> profile.engineType
                distribution.equals("opensearch", ignoreCase = true) -> EngineType.OPENSEARCH
                else -> EngineType.ELASTICSEARCH
            }
            val clusterName = root.path("cluster_name").asText("unknown")
            val clusterUuid = root.path("cluster_uuid").asText("unknown")

            updateVersionDetector(version, engine)
            ClusterInfo(clusterName, version, clusterUuid, null, engine)
        } catch (e: Exception) {
            throw RuntimeException("Failed to connect to ${profile.urls.joinToString(", ")}: ${e.message}", e)
        } finally {
            restClient.close()
        }
    }

    private fun updateVersionDetector(version: String, engine: EngineType) {
        val vd = ApplicationManager.getApplication()?.getService(VersionDetector::class.java) ?: return
        vd.setEngine(engine)
        vd.parseVersion(version, engine)?.let { vd.setVersion(it) }
    }
}

/** Result of identifying a cluster. */
data class ClusterInfo(
    val clusterName: String,
    val version: String,
    val clusterUuid: String,
    val status: String?,
    val engineType: EngineType = EngineType.ELASTICSEARCH
)
