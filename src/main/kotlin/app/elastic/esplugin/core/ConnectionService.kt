package app.elastic.esplugin.core

import app.elastic.esplugin.settings.PasswordSafeService
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import org.jdom.Element

/**
 * App-level service that holds all Elasticsearch connection profiles.
 *
 * Implements [PersistentStateComponent] so profiles survive IDE restarts.
 * Secrets are handled by [PasswordSafeService] and never appear in XML state.
 */
@State(
    name = "ElasticConnectionService",
    storages = [Storage("elastic-connections.xml")]
)
class ConnectionService : PersistentStateComponent<Element> {

    private val state = ConnectionState()

    override fun getState(): Element {
        return ConnectionStateSerializer().saveState(state)
    }

    override fun loadState(element: Element) {
        ConnectionStateSerializer().loadState(element).let { loaded ->
            state.profiles.clear()
            state.profiles.addAll(loaded.profiles)
        }
    }

    /** All known connection profile IDs. */
    val profileIds: List<String>
        get() = state.profiles.map { it.id }

    /** All known connection profiles (secrets loaded from PasswordSafe). */
    val profiles: List<ConnectionProfile>
        get() = state.profiles.map { loadSecrets(it) }

    /** Returns the first (most recently used) connection profile, or null if none exist. */
    val activeProfile: ConnectionProfile?
        get() = profiles.firstOrNull()

    /** Returns the profile with the given id, or null. Secrets are loaded from PasswordSafe. */
    fun getProfile(id: String): ConnectionProfile? {
        val profile = state.getProfile(id) ?: return null
        return loadSecrets(profile)
    }

    /** Adds or replaces a profile. Secrets must be stored separately via PasswordSafeService. */
    fun addOrUpdateProfile(profile: ConnectionProfile) {
        state.addProfile(profile)
    }

    /** Removes a profile by id and its secrets from PasswordSafe. */
    fun removeProfile(id: String) {
        state.removeProfile(id)
        PasswordSafeService.getInstance().removeProfile(id)
    }

    /** Store a secret for a profile field in PasswordSafe. */
    fun storeSecret(profileId: String, field: String, value: String) {
        PasswordSafeService.getInstance().store(profileId, field, value)
    }

    /** Retrieve a secret for a profile field from PasswordSafe. */
    fun getSecret(profileId: String, field: String): String? {
        return PasswordSafeService.getInstance().get(profileId, field)
    }

    private fun loadSecrets(profile: ConnectionProfile): ConnectionProfile {
        val ps = PasswordSafeService.getInstance()
        return profile.copy(
            password = ps.get(profile.id, "password") ?: "",
            apiKey = ps.get(profile.id, "apiKey") ?: "",
            bearerToken = ps.get(profile.id, "bearerToken") ?: ""
        )
    }

    companion object {
        @JvmStatic
        fun getInstance(): ConnectionService =
            ApplicationManager.getApplication().getService(ConnectionService::class.java)
    }
}
