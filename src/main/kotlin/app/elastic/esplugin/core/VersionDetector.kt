package app.elastic.esplugin.core

/**
 * Parses and caches the Elasticsearch server version.
 * Provides feature-gating methods based on version.
 *
 * Version string format: "8.16.2" or "7.17.0"
 */
data class EsVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val raw: String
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
class VersionDetector {

    private var cachedVersion: EsVersion? = null

    /**
     * Parses a version string like "8.16.2" into an [EsVersion].
     * Returns null if the version cannot be parsed.
     */
    fun parseVersion(version: String?): EsVersion? {
        if (version == null || version.isBlank()) return null
        val parts = version.split(".")
        if (parts.size < 2) return null
        try {
            val major = parts[0].toInt()
            val minor = parts[1].toInt()
            val patch = if (parts.size > 2) parts[2].toInt() else 0
            return EsVersion(major, minor, patch, version)
        } catch (_: NumberFormatException) {
            return null
        }
    }

    /**
     * Sets the detected version (called after connecting to a cluster).
     */
    fun setVersion(version: EsVersion) {
        cachedVersion = version
    }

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

    /** ES|QL requires server >= 8.11 */
    fun isEsqlSupported(): Boolean = isAtLeast(8, 11)

    /** Data streams require server >= 7.9 */
    fun isDataStreamsSupported(): Boolean = isAtLeast(7, 9)

    /** Index lifecycle management requires server >= 6.6 (but full features in 7.x) */
    fun isIlmSupported(): Boolean = isAtLeast(7, 0)

    /** Ingest pipelines require server >= 5.0 */
    fun isIngestPipelinesSupported(): Boolean = isAtLeast(5, 0)

    /** Snapshot/restore requires server >= 2.0 */
    fun isSnapshotRestoreSupported(): Boolean = isAtLeast(2, 0)

    /** Cross-cluster replication requires server >= 6.7 */
    fun isCcrSupported(): Boolean = isAtLeast(6, 7)

    /** Security features require server >= 6.8 (basic) / 7.x (full) */
    fun isSecuritySupported(): Boolean = isAtLeast(6, 8)

    /** SQL endpoint requires server >= 6.3 */
    fun isSqlSupported(): Boolean = isAtLeast(6, 3)

    /** _cat APIs require server >= 5.0 */
    fun isCatApisSupported(): Boolean = isAtLeast(5, 0)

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
