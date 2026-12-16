package work.markdownreader.android

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)

internal data class ServerSettings(
    val sshHost: String = "",
    val sshPort: String = "22",
    val sshUser: String = "",
    val targetHost: String = "127.0.0.1",
    val targetPort: String = "6100",
    val fingerprint: String = "",
    val sshPassword: String = "",
    val privateKey: String = "",
    val keyPassphrase: String = "",
    val readerPassword: String = "",
    val rememberCredentials: Boolean = false,
) {
    val id: String
        get() = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
            sha256(listOf(sshHost, sshPort, sshUser, targetHost, targetPort).joinToString("\n").toByteArray()),
        )

    fun validated(): ServerSettings {
        val host = sshHost.trim()
        val remote = targetHost.trim()
        val user = sshUser.trim()
        require(host.isNotEmpty() && host.none(Char::isWhitespace) && '/' !in host) { "请输入 SSH 主机名或 IP 地址。" }
        require(remote.isNotEmpty() && remote.none(Char::isWhitespace) && '/' !in remote) { "请输入阅读服务的目标主机。" }
        require(user.isNotEmpty() && user.none(Char::isWhitespace)) { "请输入 SSH 用户名。" }
        val port = sshPort.trim().toIntOrNull()
        val remotePort = targetPort.trim().toIntOrNull()
        require(port != null && port in 1..65535) { "SSH 端口应在 1 到 65535 之间。" }
        require(remotePort != null && remotePort in 1..65535) { "阅读服务端口应在 1 到 65535 之间。" }
        val expected = fingerprint.trim()
        require(expected.isEmpty() || FINGERPRINT.matches(expected)) { "主机指纹格式应为 SHA256: 后跟 43 位 Base64 字符。" }
        return copy(
            sshHost = host.removeSurrounding("[", "]"),
            sshUser = user,
            sshPort = port.toString(),
            targetHost = remote.removeSurrounding("[", "]"),
            targetPort = remotePort.toString(),
            fingerprint = expected,
        )
    }

    private companion object {
        val FINGERPRINT = Regex("SHA256:[A-Za-z0-9+/]{43}")
    }
}

internal class SettingsStore(context: Context) {
    private val preferences = context.getSharedPreferences("server", Context.MODE_PRIVATE)

    fun read(): ServerSettings {
        val saved = ServerSettings(
            sshHost = preferences.getString("host", "").orEmpty(),
            sshPort = preferences.getString("port", "22") ?: "22",
            sshUser = preferences.getString("user", "").orEmpty(),
            targetHost = preferences.getString("target", "127.0.0.1") ?: "127.0.0.1",
            targetPort = preferences.getString("target_port", "6100") ?: "6100",
            fingerprint = preferences.getString("fingerprint", "").orEmpty(),
        )
        val encrypted = preferences.getString("credentials", null) ?: return saved
        return runCatching {
            val bytes = Base64.decode(encrypted, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            cipher.updateAAD(saved.id.toByteArray())
            val json = JSONObject(cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString())
            saved.copy(
                sshPassword = json.getString("sshPassword"),
                privateKey = json.getString("privateKey"),
                keyPassphrase = json.getString("keyPassphrase"),
                readerPassword = json.getString("readerPassword"),
                rememberCredentials = true,
            )
        }.getOrDefault(saved)
    }

    fun save(settings: ServerSettings) {
        val edit = preferences.edit()
            .putString("host", settings.sshHost)
            .putString("port", settings.sshPort)
            .putString("user", settings.sshUser)
            .putString("target", settings.targetHost)
            .putString("target_port", settings.targetPort)
            .putString("fingerprint", settings.fingerprint)
        if (settings.rememberCredentials) {
            val json = JSONObject()
                .put("sshPassword", settings.sshPassword)
                .put("privateKey", settings.privateKey)
                .put("keyPassphrase", settings.keyPassphrase)
                .put("readerPassword", settings.readerPassword)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            cipher.updateAAD(settings.id.toByteArray())
            val encrypted = cipher.iv + cipher.doFinal(json.toString().toByteArray())
            edit.putString("credentials", Base64.encodeToString(encrypted, Base64.NO_WRAP))
        } else {
            edit.remove("credentials")
        }
        check(edit.commit()) { "连接设置保存失败。" }
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val alias = "markdown-reader-credentials"
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generateKey()
        }
    }
}
