package app.elastic.esplugin.core

import com.intellij.notification.NotificationType

/**
 * Friendly error classification for Elasticsearch connection failures.
 */
enum class EsErrorKind(
    val message: String,
    val notificationType: NotificationType
) {
    AUTH("Authentication failed", NotificationType.ERROR),
    NETWORK("Network error", NotificationType.ERROR),
    TIMEOUT("Connection timed out", NotificationType.ERROR),
    NOT_FOUND("Cluster not found", NotificationType.ERROR),
    SERVER("Server error", NotificationType.ERROR),
    PARSE("Invalid response", NotificationType.ERROR),
    UNKNOWN("Unknown error", NotificationType.ERROR);

    companion object {
        fun fromException(ex: Exception): EsErrorKind {
            val msg = ex.message?.lowercase() ?: ""
            return when {
                msg.contains("401") || msg.contains("unauthorized") || msg.contains("auth") -> AUTH
                msg.contains("connect") || msg.contains("refused") || msg.contains("unreachable") -> NETWORK
                msg.contains("timeout") || msg.contains("timed out") -> TIMEOUT
                msg.contains("404") || msg.contains("not found") -> NOT_FOUND
                msg.contains("500") || msg.contains("502") || msg.contains("503") -> SERVER
                msg.contains("parse") || msg.contains("json") -> PARSE
                else -> UNKNOWN
            }
        }
    }
}
