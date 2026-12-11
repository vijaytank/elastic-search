package app.elastic.esplugin.core

import java.net.ServerSocket
import java.net.URI
import java.util.concurrent.ConcurrentHashMap

/**
 * Manages local SSH port-forwarding tunnels for connections with [SshTunnelConfig.enabled].
 *
 * Uses the system `ssh` binary (`ssh -N -L <localPort>:<remoteHost>:<remotePort> ...`)
 * so no extra heavyweight SSH library is required.
 */
object SshTunnelManager {

    private data class ActiveTunnel(
        val key: String,
        val localPort: Int,
        val process: Process
    )

    private val tunnels = ConcurrentHashMap<String, ActiveTunnel>()

    /**
     * Resolves an effective [ConnectionProfile] whose URLs point to the local SSH tunnel
     * if [SshTunnelConfig.enabled] is true. Returns [profile] unchanged otherwise.
     */
    fun resolveEffectiveProfile(profile: ConnectionProfile): ConnectionProfile {
        val ssh = profile.sshTunnel
        if (!ssh.enabled || ssh.host.isBlank() || profile.urls.isEmpty()) {
            return profile
        }
        val firstUrl = profile.urls.first().trim()
        val uri = URI.create(firstUrl)
        val remoteHost = uri.host ?: return profile
        val scheme = uri.scheme?.takeIf { it.isNotEmpty() } ?: "http"
        val remotePort = uri.port.takeIf { it > 0 } ?: if (scheme == "https") 443 else 9200

        val localPort = ensureTunnel(profile.id, ssh, remoteHost, remotePort)
        val tunneledUrls = listOf("$scheme://127.0.0.1:$localPort")
        return profile.copy(urls = tunneledUrls)
    }

    /**
     * Builds the OpenSSH CLI arguments for a port-forward tunnel.
     */
    fun buildSshCommand(
        ssh: SshTunnelConfig,
        localPort: Int,
        remoteHost: String,
        remotePort: Int
    ): List<String> {
        require(ssh.host.isNotBlank() && !ssh.host.startsWith("-") && !ssh.host.any { it.isWhitespace() }) {
            "Invalid SSH host"
        }
        require(!ssh.username.startsWith("-") && !ssh.username.any { it.isWhitespace() }) {
            "Invalid SSH username"
        }
        val cmd = mutableListOf(
            "ssh",
            "-N",
            "-o", "ExitOnForwardFailure=yes",
            "-o", "StrictHostKeyChecking=accept-new",
            "-p", ssh.port.toString(),
            "-L", "$localPort:$remoteHost:$remotePort"
        )
        if (ssh.authMethod == SshAuthMethod.PRIVATE_KEY && ssh.privateKeyPath.isNotBlank()) {
            cmd.addAll(listOf("-i", ssh.privateKeyPath.trim()))
        }
        val target = if (ssh.username.isNotBlank()) "${ssh.username}@${ssh.host}" else ssh.host
        cmd.add("--")
        cmd.add(target)
        return cmd
    }

    @Synchronized
    private fun ensureTunnel(
        profileId: String,
        ssh: SshTunnelConfig,
        remoteHost: String,
        remotePort: Int
    ): Int {
        val key = "$profileId:${ssh.host}:${ssh.port}:$remoteHost:$remotePort"
        val existing = tunnels[key]
        if (existing != null && existing.process.isAlive) {
            return existing.localPort
        }
        existing?.process?.destroyForcibly()

        val localPort = ServerSocket(0).use { it.localPort }
        val cmd = buildSshCommand(ssh, localPort, remoteHost, remotePort)
        val process = ProcessBuilder(cmd)
            .redirectErrorStream(true)
            .start()

        // Give ssh a brief moment to bind or fail fast
        Thread.sleep(SSH_STARTUP_WAIT_MS)
        check(process.isAlive) {
            val output = process.inputStream.bufferedReader().readText().trim()
            "SSH tunnel failed to start: $output"
        }

        tunnels[key] = ActiveTunnel(key, localPort, process)
        return localPort
    }

    /** Closes all active SSH tunnel processes (e.g. on IDE shutdown). */
    fun closeAll() {
        tunnels.values.forEach { tunnel ->
            runCatching { tunnel.process.destroyForcibly() }
        }
        tunnels.clear()
    }

    private const val SSH_STARTUP_WAIT_MS = 300L
}
