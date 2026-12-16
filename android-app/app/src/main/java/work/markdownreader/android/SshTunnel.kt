package work.markdownreader.android

import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.UserInfo
import java.io.IOException
import java.util.Base64

internal class HostKeyConfirmation(val actual: String, val expected: String) :
    IOException(if (expected.isEmpty()) "请核对 SSH 主机指纹。" else "SSH 主机指纹已改变，请先核对服务器。")

internal class SshTunnel {
    fun <T> withForward(settings: ServerSettings, operation: (Int) -> T): T {
        var presentedFingerprint: String? = null
        val jsch = JSch()
        jsch.setHostKeyRepository(object : HostKeyRepository {
            override fun check(host: String, key: ByteArray): Int {
                val fingerprint = "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(sha256(key))
                presentedFingerprint = fingerprint
                return if (fingerprint == settings.fingerprint) HostKeyRepository.OK else HostKeyRepository.CHANGED
            }

            override fun add(hostkey: HostKey, ui: UserInfo?) = Unit
            override fun remove(host: String?, type: String?) = Unit
            override fun remove(host: String?, type: String?, key: ByteArray?) = Unit
            override fun getKnownHostsRepositoryID() = "Pinned SSH host key"
            override fun getHostKey(): Array<HostKey> = emptyArray()
            override fun getHostKey(host: String?, type: String?): Array<HostKey> = emptyArray()
        })
        val session = jsch.getSession(settings.sshUser, settings.sshHost, settings.sshPort.toInt())
        session.setConfig("StrictHostKeyChecking", "yes")
        session.setConfig("PreferredAuthentications", "publickey,password")
        // Explicit BC implementations support modern OpenSSH keys on Android's Java runtime.
        session.setConfig("keypairgen.eddsa", "com.jcraft.jsch.bc.KeyPairGenEdDSA")
        session.setConfig("ssh-ed25519", "com.jcraft.jsch.bc.SignatureEd25519")
        session.setConfig("ssh-ed448", "com.jcraft.jsch.bc.SignatureEd448")
        session.setConfig("xdh", "com.jcraft.jsch.bc.XDH")
        try {
            if (settings.privateKey.isNotBlank()) {
                val privateKey = (settings.privateKey.trim() + "\n").toByteArray()
                val passphrase = settings.keyPassphrase.takeIf { it.isNotEmpty() }?.toByteArray()
                try {
                    jsch.addIdentity("markdown-reader", privateKey, null, passphrase)
                } finally {
                    privateKey.fill(0)
                    passphrase?.fill(0)
                }
            }
            if (settings.sshPassword.isNotEmpty()) session.setPassword(settings.sshPassword)
            session.setServerAliveInterval(15_000)
            session.setServerAliveCountMax(3)
            session.connect(12_000)
            val assignedPort = session.setPortForwardingL(
                "127.0.0.1", 0, settings.targetHost, settings.targetPort.toInt(), null, 10_000,
            )
            return operation(assignedPort)
        } catch (failure: JSchException) {
            val actual = presentedFingerprint
            if (actual != null && actual != settings.fingerprint) {
                throw HostKeyConfirmation(actual, settings.fingerprint)
            }
            throw IOException("SSH 连接失败。 ${failure.message.orEmpty()}", failure)
        } finally {
            session.disconnect()
            jsch.removeAllIdentity()
        }
    }
}
