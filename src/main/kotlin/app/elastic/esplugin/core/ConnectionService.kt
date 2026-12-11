package app.elastic.esplugin.core

import app.elastic.esplugin.settings.PasswordSafeService
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import org.jdom.Element
import java.util.concurrent.CopyOnWriteArrayList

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

    /** Currently active connection profile ID (set when user selects a connection in the UI). */
    private var activeProfileId: String? = null

    /** Listeners notified when the active profile changes. */
    private val activeProfileListeners = CopyOnWriteArrayList<() -> Unit>()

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

    /**
     * Returns the active connection profile, or null if none is set.
     * Falls back to the first profile if no explicit selection exists.
     */
    val activeProfile: ConnectionProfile?
        get() {
            activeProfileId?.let { id ->
                return state.getProfile(id)?.let { loadSecrets(it) }
            }
            return profiles.firstOrNull()
        }

    /** Returns the profile with the given id, or null. Secrets are loaded from PasswordSafe. */
    fun getProfile(id: String): ConnectionProfile? {
        val profile = state.getProfile(id) ?: return null
        return loadSecrets(profile)
    }

    /**
     * Sets the active connection profile and notifies listeners.
     * Pass null to clear the selection.
     */
    fun setActiveProfile(id: String?) {
        activeProfileId = id
        for (listener in activeProfileListeners) {
            listener()
        }
    }

    /** Registers a callback to be invoked when the active profile changes. */
    fun addActiveProfileListener(callback: () -> Unit) {
        activeProfileListeners.add(callback)
    }

    /** Unregisters a previously registered active profile listener. */
    fun removeActiveProfileListener(callback: () -> Unit) {
        activeProfileListeners.remove(callback)
    }

    /** Adds or replaces a profile. Secrets must be stored separately via PasswordSafeService. */
    fun addOrUpdateProfile(profile: ConnectionProfile) {
        state.addProfile(profile)
    }

    /** Removes a profile by id and its secrets from PasswordSafe. */
    fun removeProfile(id: String) {
        state.removeProfile(id)
        PasswordSafeService.getInstance().removeProfile(id)
        if (activeProfileId == id) {
            activeProfileId = null
            for (listener in activeProfileListeners) {
                listener()
            }
        }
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
            bearerToken = ps.get(profile.id, "bearerToken") ?: "",
            awsConfig = profile.awsConfig.copy(
                accessKey = ps.get(profile.id, "awsAccessKey") ?: "",
                secretKey = ps.get(profile.id, "awsSecretKey") ?: "",
                sessionToken = ps.get(profile.id, "awsSessionToken") ?: ""
            ),
            sshTunnel = profile.sshTunnel.copy(
                password = ps.get(profile.id, "sshPassword") ?: "",
                passphrase = ps.get(profile.id, "sshPassphrase") ?: ""
            )
        )
    }

    companion object {
        @JvmStatic
        fun getInstance(): ConnectionService =
            ApplicationManager.getApplication().getService(ConnectionService::class.java)
    }
}
