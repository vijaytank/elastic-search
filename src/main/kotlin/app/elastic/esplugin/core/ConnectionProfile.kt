package app.elastic.esplugin.core

import java.util.UUID

/**
 * Auth strategy for connecting to Elasticsearch / OpenSearch / Kibana.
 */
enum class AuthType {
    NONE,
    BASIC,
    API_KEY,
    BEARER,
    AWS_SIGV4
}

/**
 * Target search/analytics engine type.
 */
enum class EngineType {
    AUTO,
    ELASTICSEARCH,
    OPENSEARCH,
    OPENSEARCH_SERVERLESS,
    KIBANA
}

/**
 * Authentication method for SSH tunneling.
 */
enum class SshAuthMethod {
    PRIVATE_KEY,
    PASSWORD
}

/**
 * AWS Signature V4 configuration for AWS Managed / Serverless OpenSearch.
 * Secret fields ([accessKey], [secretKey], [sessionToken]) are stored in PasswordSafe.
 */
data class AwsSigV4Config(
    val accessKey: String = "",
    val secretKey: String = "",
    val sessionToken: String = "",
    val region: String = "us-east-1",
    val service: String = "es"
)

/**
 * SSH tunnel configuration for port-forwarding to private clusters.
 * Secret fields ([password], [passphrase]) are stored in PasswordSafe.
 */
data class SshTunnelConfig(
    val enabled: Boolean = false,
    val host: String = "",
    val port: Int = 22,
    val username: String = "",
    val authMethod: SshAuthMethod = SshAuthMethod.PRIVATE_KEY,
    val privateKeyPath: String = "",
    val password: String = "",
    val passphrase: String = ""
)

/**
 * Environment tag for a connection, used for safety badges and read-only defaults.
 */
enum class EnvironmentTag {
    DEV,
    STAGE,
    PROD
}

/**
 * TLS configuration for a connection.
 */
data class TlsConfig(
    /** Whether to skip certificate verification (unsafe, with warning). */
    val skipVerify: Boolean = false,
    /** Optional path to a custom CA certificate PEM file. */
    val caCertPath: String? = null
)

/**
 * A single Elasticsearch connection profile.
 *
 * @property id unique identifier, generated on creation
 * @property name user-facing display name
 * @property urls one or more Elasticsearch endpoint URLs
 * @property authType authentication strategy
 * @property username for BASIC auth (secret stored in PasswordSafe)
 * @property password for BASIC auth (secret stored in PasswordSafe)
 * @property apiKey for API_KEY auth (secret stored in PasswordSafe)
 * @property bearerToken for BEARER auth (secret stored in PasswordSafe)
 * @property tls TLS configuration
 * @property defaultHeaders extra headers sent with every request
 * @property readOnly when true, all non-allowlisted requests are blocked (F30)
 * @property environmentTag env tag; PROD defaults readOnly to true
 */
data class ConnectionProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val urls: List<String> = emptyList(),
    val authType: AuthType = AuthType.NONE,
    val username: String = "",
    val password: String = "",
    val apiKey: String = "",
    val bearerToken: String = "",
    val tls: TlsConfig = TlsConfig(),
    val defaultHeaders: Map<String, String> = emptyMap(),
    val readOnly: Boolean = false,
    val environmentTag: EnvironmentTag = EnvironmentTag.DEV,
    val engineType: EngineType = EngineType.AUTO,
    val cloudId: String? = null,
    val awsConfig: AwsSigV4Config = AwsSigV4Config(),
    val sshTunnel: SshTunnelConfig = SshTunnelConfig()
) {
    /**
     * Creates a copy with the [readOnly] flag defaulted based on [environmentTag].
     * PROD connections default to read-only = true.
     */
    fun withDefaultReadOnly(): ConnectionProfile =
        if (environmentTag == EnvironmentTag.PROD) copy(readOnly = true) else this
}
