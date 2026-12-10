package app.elastic.esplugin.settings

import com.intellij.openapi.application.ApplicationManager

/**
 * Service for storing and retrieving connection secrets.
 *
 * Currently backed by an in-memory map keyed by profile id + field name.
 * TODO: Replace with IntelliJ [com.intellij.util.security.PasswordSafe] once the
 * bundled plugin dependency is confirmed available in the target IDE version.
 * Secrets never appear in plugin XML state.
 */
class PasswordSafeService {

    private val secrets = java.util.concurrent.ConcurrentHashMap<String, CharArray>()

    companion object {
        private const val KEY_PREFIX = "app.elastic.esplugin.connection.secrets"

        @JvmStatic
        fun getInstance(): PasswordSafeService =
            ApplicationManager.getApplication().getService(PasswordSafeService::class.java)
    }

    /** Store a secret value for a profile field. */
    fun store(profileId: String, field: String, value: String) {
        secrets[KEY_PREFIX + ":" + profileId + ":" + field] = value.toCharArray()
    }

    /** Retrieve a secret value for a profile field, or null if absent. */
    fun get(profileId: String, field: String): String? {
        val chars = secrets[KEY_PREFIX + ":" + profileId + ":" + field]
        return if (chars == null) null else String(chars)
    }

    /** Remove a secret for a profile field. */
    fun remove(profileId: String, field: String) {
        secrets.remove(KEY_PREFIX + ":" + profileId + ":" + field)
    }

    /** Remove all secrets for a profile. */
    fun removeProfile(profileId: String) {
        for (field in listOf("password", "apiKey", "bearerToken")) {
            remove(profileId, field)
        }
    }
}
