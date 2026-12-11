package app.elastic.esplugin.core

/**
 * Parses and caches the Elasticsearch / OpenSearch server version and engine type.
 * Provides feature-gating methods based on version and engine.
 *
 * Version string format: "8.16.2", "7.17.0", "2.11.0"
 */
data class EsVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val raw: String,
    val engine: EngineType = EngineType.ELASTICSEARCH
) {
    fun isAtLeast(major: Int, minor: Int = 0, patch: Int = 0): Boolean {
        if (this.major != major) return this.major > major
        if (this.minor != minor) return this.minor > minor
        return this.patch >= patch
    }

    override fun toString(): String = raw
}

/**
 * Detects and caches the Elasticsearch server version.
 * Provides feature gating based on version thresholds.
 */
@Suppress("TooManyFunctions")
class VersionDetector {

    private var cachedVersion: EsVersion? = null
    private var cachedEngine: EngineType = EngineType.ELASTICSEARCH

    /**
     * Parses a version string like "8.16.2" or "2.11.0" into an [EsVersion].
     * Returns null if the version cannot be parsed.
     */
    fun parseVersion(version: String?, engine: EngineType = EngineType.ELASTICSEARCH): EsVersion? {
        if (version == null || version.isBlank()) return null
        val clean = version.substringBefore('-')
        val parts = clean.split(".")
        if (parts.size < 2) return null
        try {
            val major = parts[0].toInt()
            val minor = parts[1].toInt()
            val patch = if (parts.size > 2) parts[2].toInt() else 0
            return EsVersion(major, minor, patch, version, engine)
        } catch (_: NumberFormatException) {
            return null
        }
    }

    /**
     * Sets the detected version and engine (called after connecting to a cluster).
     */
    fun setVersion(version: EsVersion) {
        cachedVersion = version
        cachedEngine = version.engine
    }

    fun setEngine(engine: EngineType) {
        cachedEngine = engine
    }

    fun getEngine(): EngineType = cachedEngine

    /**
     * Returns the cached version, or null if not yet detected.
     */
    fun getVersion(): EsVersion? = cachedVersion

    /**
     * Returns true if the server version is at least the given threshold.
     * Returns false if version is unknown (fail-safe).
     */
    fun isAtLeast(major: Int, minor: Int = 0, patch: Int = 0): Boolean {
        return cachedVersion?.isAtLeast(major, minor, patch) ?: false
    }

    // --- Feature gating ---

    /** ES|QL requires Elasticsearch server >= 8.11 */
    fun isEsqlSupported(): Boolean = cachedEngine == EngineType.ELASTICSEARCH && isAtLeast(8, 11)

    /** Data streams require ES >= 7.9 or OpenSearch >= 2.0 */
    fun isDataStreamsSupported(): Boolean =
        (cachedEngine == EngineType.OPENSEARCH && isAtLeast(2, 0)) || isAtLeast(7, 9)

    /** Index lifecycle management requires ES >= 7.0 (OpenSearch uses ISM) */
    fun isIlmSupported(): Boolean =
        cachedEngine == EngineType.ELASTICSEARCH && isAtLeast(7, 0)

    /** Ingest pipelines require server >= 5.0 (or OpenSearch >= 1.0) */
    fun isIngestPipelinesSupported(): Boolean =
        cachedEngine == EngineType.OPENSEARCH || isAtLeast(5, 0)

    /** Snapshot/restore requires server >= 2.0 (or OpenSearch >= 1.0) */
    fun isSnapshotRestoreSupported(): Boolean =
        cachedEngine == EngineType.OPENSEARCH || isAtLeast(2, 0)

    /** Cross-cluster replication requires server >= 6.7 */
    fun isCcrSupported(): Boolean = cachedEngine == EngineType.ELASTICSEARCH && isAtLeast(6, 7)

    /** Security features require server >= 6.8 (or OpenSearch >= 1.0) */
    fun isSecuritySupported(): Boolean =
        cachedEngine == EngineType.OPENSEARCH || isAtLeast(6, 8)

    /** SQL endpoint requires ES >= 6.3 or OpenSearch >= 1.0 */
    fun isSqlSupported(): Boolean =
        cachedEngine == EngineType.OPENSEARCH || isAtLeast(6, 3)

    /** _cat APIs require ES >= 5.0 or OpenSearch >= 1.0 (not supported on Serverless/Kibana) */
    fun isCatApisSupported(): Boolean =
        cachedEngine != EngineType.OPENSEARCH_SERVERLESS &&
            cachedEngine != EngineType.KIBANA &&
            (cachedEngine == EngineType.OPENSEARCH || isAtLeast(5, 0))

    /**
     * Returns a human-readable description of why a feature is not available,
     * or null if the feature is supported.
     */
    fun featureNotAvailableReason(feature: String, requiredMajor: Int, requiredMinor: Int): String? {
        return if (!isAtLeast(requiredMajor, requiredMinor)) {
            val current = cachedVersion?.raw ?: "unknown"
            "$feature requires Elasticsearch $requiredMajor.$requiredMinor+ (current: $current)"
        } else {
            null
        }
    }
}
