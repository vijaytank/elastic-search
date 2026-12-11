package app.elastic.esplugin.settings

import com.intellij.credentialStore.CredentialAttributes
import com.intellij.credentialStore.Credentials
import com.intellij.credentialStore.generateServiceName
import com.intellij.ide.passwordSafe.PasswordSafe
import com.intellij.openapi.application.ApplicationManager
import java.util.concurrent.ConcurrentHashMap

/**
 * Service for storing and retrieving connection secrets.
 *
 * Uses IntelliJ [PasswordSafe] when running inside the IDE, with an in-memory
 * fallback for headless unit tests. Secrets never appear in plugin XML state.
 */
class PasswordSafeService {

    private val fallbackSecrets = ConcurrentHashMap<String, CharArray>()

    companion object {
        private const val SUBSYSTEM = "ElasticsearchClient"
        private const val KEY_PREFIX = "app.elastic.esplugin.connection.secrets"
        private val testInstance = PasswordSafeService()

        @JvmStatic
        fun getInstance(): PasswordSafeService {
            return ApplicationManager.getApplication()?.getService(PasswordSafeService::class.java)
                ?: testInstance
        }
    }

    private fun credentialAttributes(profileId: String, field: String): CredentialAttributes {
        val key = "$KEY_PREFIX:$profileId:$field"
        return CredentialAttributes(generateServiceName(SUBSYSTEM, key))
    }

    /** Store a secret value for a profile field. */
    fun store(profileId: String, field: String, value: String) {
        val safe = getPasswordSafeOrNull()
        if (safe != null) {
            val attrs = credentialAttributes(profileId, field)
            if (value.isEmpty()) {
                safe.set(attrs, null)
            } else {
                safe.set(attrs, Credentials(profileId, value))
            }
        } else {
            fallbackSecrets["$KEY_PREFIX:$profileId:$field"] = value.toCharArray()
        }
    }

    /** Retrieve a secret value for a profile field, or null if absent. */
    fun get(profileId: String, field: String): String? {
        val safe = getPasswordSafeOrNull()
        if (safe != null) {
            return safe.getPassword(credentialAttributes(profileId, field))
        }
        val chars = fallbackSecrets["$KEY_PREFIX:$profileId:$field"]
        return chars?.let { String(it) }
    }

    /** Remove a secret for a profile field. */
    fun remove(profileId: String, field: String) {
        val safe = getPasswordSafeOrNull()
        if (safe != null) {
            safe.set(credentialAttributes(profileId, field), null)
        } else {
            fallbackSecrets.remove("$KEY_PREFIX:$profileId:$field")
        }
    }

    /** Remove all secrets for a profile. */
    fun removeProfile(profileId: String) {
        val secretFields = listOf(
            "password",
            "apiKey",
            "bearerToken",
            "awsAccessKey",
            "awsSecretKey",
            "awsSessionToken",
            "sshPassword",
            "sshPassphrase"
        )
        for (field in secretFields) {
            remove(profileId, field)
        }
    }

    private fun getPasswordSafeOrNull(): PasswordSafe? {
        return try {
            if (ApplicationManager.getApplication() != null) PasswordSafe.instance else null
        } catch (_: Throwable) {
            null
        }
    }
}
