package app.elastic.esplugin.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SshTunnelManagerTest {

    @Test
    fun `builds OpenSSH port-forward command with key`() {
        val ssh = SshTunnelConfig(
            enabled = true,
            host = "bastion.example.com",
            port = 2222,
            username = "ec2-user",
            authMethod = SshAuthMethod.PRIVATE_KEY,
            privateKeyPath = "/home/user/.ssh/id_ed25519"
        )
        val cmd = SshTunnelManager.buildSshCommand(ssh, 54321, "internal-es.vpc", 9200)
        assertEquals("ssh", cmd[0])
        assertTrue(cmd.contains("-N"))
        assertTrue(cmd.contains("54321:internal-es.vpc:9200"))
        assertTrue(cmd.contains("-p"))
        assertTrue(cmd.contains("2222"))
        assertTrue(cmd.contains("-i"))
        assertTrue(cmd.contains("/home/user/.ssh/id_ed25519"))
        assertEquals("--", cmd[cmd.size - 2])
        assertEquals("ec2-user@bastion.example.com", cmd.last())
    }

    @Test
    fun `rejects SSH host or username starting with dash`() {
        val badHost = SshTunnelConfig(enabled = true, host = "-oProxyCommand=calc", username = "user")
        assertThrows(IllegalArgumentException::class.java) {
            SshTunnelManager.buildSshCommand(badHost, 54321, "localhost", 9200)
        }
        val badUser = SshTunnelConfig(enabled = true, host = "bastion.example.com", username = "-oOption=1")
        assertThrows(IllegalArgumentException::class.java) {
            SshTunnelManager.buildSshCommand(badUser, 54321, "localhost", 9200)
        }
    }

    @Test
    fun `returns profile unchanged when SSH tunnel is disabled`() {
        val profile = ConnectionProfile(
            name = "local",
            urls = listOf("http://localhost:9200"),
            sshTunnel = SshTunnelConfig(enabled = false)
        )
        assertEquals(profile, SshTunnelManager.resolveEffectiveProfile(profile))
    }
}
