package app.elastic.esplugin.core

import java.util.UUID

/**
 * Auth strategy for connecting to Elasticsearch.
 */
enum class AuthType {
    NONE,
    BASIC,
    API_KEY,
    BEARER
}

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
    val environmentTag: EnvironmentTag = EnvironmentTag.DEV
) {
    /**
     * Creates a copy with the [readOnly] flag defaulted based on [environmentTag].
     * PROD connections default to read-only = true.
     */
    fun withDefaultReadOnly(): ConnectionProfile =
        if (environmentTag == EnvironmentTag.PROD) copy(readOnly = true) else this
}
