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
    FORBIDDEN("Access forbidden", NotificationType.ERROR),
    NETWORK("Network error", NotificationType.ERROR),
    TIMEOUT("Connection timed out", NotificationType.ERROR),
    NOT_FOUND("Cluster not found", NotificationType.ERROR),
    SERVER("Server error", NotificationType.ERROR),
    RATE_LIMITED("Rate limited", NotificationType.WARNING),
    PARSE("Invalid response", NotificationType.ERROR),
    UNKNOWN("Unknown error", NotificationType.ERROR);

    companion object {
        fun fromException(ex: Exception): EsErrorKind {
            val msg = ex.message?.lowercase() ?: ""
            return when {
                msg.contains("401") || msg.contains("unauthorized") || msg.contains("auth") -> AUTH
                msg.contains("403") || msg.contains("forbidden") -> FORBIDDEN
                msg.contains("429") || msg.contains("rate limit") || msg.contains("too many requests") -> RATE_LIMITED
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
