package work.markdownreader.android

import okhttp3.CacheControl
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.Proxy
import java.net.URLDecoder
import java.security.KeyFactory
import java.security.spec.MGF1ParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource

internal data class RemoteItem(val name: String, val path: String, val directory: Boolean)

internal class ReaderApi(private val tunnel: SshTunnel = SshTunnel()) {
    private val sessions = mutableMapOf<String, SessionCookies>()
    private val localHttp = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .followRedirects(false)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        .build()
    private val externalHttp = OkHttpClient.Builder()
        .followSslRedirects(false)
        .connectTimeout(10, TimeUnit.SECONDS)
        .callTimeout(35, TimeUnit.SECONDS)
        .build()

    fun <T> withSession(settings: ServerSettings, operation: (ReaderApiSession) -> T): T =
        tunnel.withForward(settings) { port ->
            val cookies = sessions.getOrPut("${settings.id}/${settings.fingerprint}") { SessionCookies() }
            val session = ReaderApiSession(port, localHttp.newBuilder().cookieJar(cookies).build(), externalHttp)
            try {
                operation(session)
            } catch (_: LoginRequired) {
                if (settings.readerPassword.isEmpty()) {
                    throw IOException("请在连接设置里填写 Markdown 服务密码。")
                }
                cookies.clear()
                session.login(settings.readerPassword)
                try {
                    operation(session)
                } catch (_: LoginRequired) {
                    throw IOException("Markdown 服务会话已失效，请检查阅读服务设置。")
                }
            }
        }
}

internal class ReaderApiSession(
    port: Int,
    private val http: OkHttpClient,
    private val externalHttp: OkHttpClient,
) {
    private val base = "http://127.0.0.1:$port/".toHttpUrl()

    fun login(password: String) {
        // Existing Flask deployments expose the RSA public key in the login form.
        val form = http.newCall(request(url("login"))).execute().use { response ->
            val body = checkedBody(response)
            readText(body, 512 * 1024)
        }
        val encrypted = encryptReaderPassword(form, password)
        val body = JSONObject().put("encrypted_password", encrypted)
            .put("remember_me", true)
            .toString()
            .toRequestBody("application/json".toMediaType())
        val result = fetchJson(request(url("api/login")).newBuilder().post(body).build())
        if (!result.optBoolean("success")) {
            throw IOException(result.optString("error", "Markdown 服务密码验证失败。"))
        }
    }

    fun list(path: String): List<RemoteItem> {
        val result = fetchJson(request(url("api/files", "path" to path)))
        val items = result.getJSONArray("items")
        return (0 until items.length()).mapNotNull { index ->
            val item = items.getJSONObject(index)
            val name = item.getString("name")
            val itemPath = item.getString("path")
            if (!isDocumentPath(itemPath)) return@mapNotNull null
            when (item.getString("type")) {
                "folder" -> RemoteItem(name, itemPath, directory = true)
                "markdown" -> RemoteItem(name, itemPath, directory = false)
                else -> null
            }
        }
    }

    fun markdown(path: String): String =
        fetchJson(request(url("api/markdown", "file" to path))).getString("html")

    fun storeImage(source: String, documentPath: String, output: File, limit: Long): String {
        val reference = imageReference(source, documentPath)
        if (reference is ImageReference.Inline) {
            val type = imageExtension(reference.mimeType)
            val decoded = if (reference.base64) {
                try {
                    Base64.getMimeDecoder().decode(reference.payload)
                } catch (error: IllegalArgumentException) {
                    throw IOException("图片的内嵌数据无法解码。", error)
                }
            } else {
                decodePath(reference.payload).toByteArray()
            }
            require(decoded.size.toLong() in 1..limit) { "图片大小超出离线保存限制。" }
            output.writeBytes(decoded)
            return type
        }

        val (client, address) = when (reference) {
            is ImageReference.Local -> http to url("api/image", "path" to reference.path)
            is ImageReference.External -> externalHttp to reference.url
            is ImageReference.Inline -> error("Inline images are handled before network access")
        }
        return client.newCall(request(address)).execute().use { response ->
            val body = checkedBody(response, authenticate = reference is ImageReference.Local)
            val type = imageExtension(body.contentType()?.let { "${it.type}/${it.subtype}" }.orEmpty())
            require(body.contentLength() <= limit) { "图片大小超出离线保存限制。" }
            output.outputStream().buffered().use { stream ->
                val bytes = body.byteStream().copyLimited(limit, stream::write)
                require(bytes > 0) { "图片内容为空。" }
            }
            type
        }
    }

    private fun fetchJson(request: Request): JSONObject =
        http.newCall(request).execute().use { response ->
            val body = checkedBody(response)
            if (body.contentType()?.subtype != "json") throw IOException("阅读服务返回了非 JSON 响应。")
            val json = JSONObject(readText(body, 24L * 1024 * 1024))
            if (json.has("error") && !json.has("success")) throw IOException(json.getString("error"))
            json
        }

    private fun url(route: String, parameter: Pair<String, String>? = null): HttpUrl =
        base.newBuilder().addPathSegments(route).apply {
            parameter?.let { (key, value) -> addQueryParameter(key, value) }
        }.build()

    private fun request(url: HttpUrl) = Request.Builder().url(url).cacheControl(CacheControl.FORCE_NETWORK).build()
}

internal class LoginRequired : IOException()

private class SessionCookies : CookieJar {
    private val cookies = linkedMapOf<Triple<String, String, String>, Cookie>()

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        for (cookie in cookies) this.cookies[Triple(cookie.name, cookie.domain, cookie.path)] = cookie
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        cookies.values.removeAll { it.expiresAt <= now }
        return cookies.values.filter { it.matches(url) }
    }

    @Synchronized
    fun clear() = cookies.clear()
}

private fun checkedBody(response: Response, authenticate: Boolean = true): ResponseBody {
    val redirectsToLogin = response.isRedirect &&
        response.header("Location")?.let { response.request.url.resolve(it)?.encodedPath } == "/login"
    if (authenticate && (response.code == 401 || redirectsToLogin)) throw LoginRequired()
    if (!response.isSuccessful) throw IOException("服务返回 HTTP ${response.code}。")
    return response.body ?: throw IOException("服务返回了空响应。")
}

private fun readText(body: ResponseBody, limit: Long): String {
    require(body.contentLength() <= limit) { "文档响应超出大小限制。" }
    val result = java.io.ByteArrayOutputStream()
    body.byteStream().copyLimited(limit, result::write)
    return result.toString(Charsets.UTF_8.name())
}

private fun InputStream.copyLimited(limit: Long, write: (ByteArray, Int, Int) -> Unit): Long {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var size = 0L
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        size += count
        if (size > limit) throw IOException("下载内容超出离线保存限制。")
        write(buffer, 0, count)
    }
    return size
}

internal fun encryptReaderPassword(loginHtml: String, password: String): String {
    val pem = Regex("-----BEGIN PUBLIC KEY-----([\\sA-Za-z0-9+/=]+)-----END PUBLIC KEY-----")
        .find(loginHtml)?.groupValues?.get(1)
        ?: throw IOException("Markdown 登录页没有提供 RSA 公钥，请检查服务地址。")
    val publicKey = KeyFactory.getInstance("RSA").generatePublic(
        X509EncodedKeySpec(Base64.getMimeDecoder().decode(pem)),
    )
    val cipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
    cipher.init(
        Cipher.ENCRYPT_MODE,
        publicKey,
        OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT),
    )
    return Base64.getEncoder().encodeToString(cipher.doFinal(password.toByteArray()))
}

internal sealed interface ImageReference {
    data class Local(val path: String) : ImageReference
    data class External(val url: HttpUrl) : ImageReference
    data class Inline(val mimeType: String, val base64: Boolean, val payload: String) : ImageReference
}

internal fun imageReference(source: String, documentPath: String): ImageReference {
    val src = source.trim()
    if (src.startsWith("/api/image?path=")) {
        // The existing renderer includes the document directory in this query value.
        return ImageReference.Local(normalizePath(decodePath(src.substringAfter("?path="))))
    }
    if (src.startsWith("data:", ignoreCase = true)) {
        val metadata = src.substringAfter(':').substringBefore(',')
        require(',' in src) { "图片地址格式错误。" }
        return ImageReference.Inline(metadata.substringBefore(';'), metadata.endsWith(";base64", true), src.substringAfter(','))
    }
    if (src.startsWith("//") || ':' in src.substringBefore('/')) {
        val url = (if (src.startsWith("//")) "https:$src" else src).toHttpUrlOrNull()
        require(url != null && url.isHttps && url.username.isEmpty() && url.password.isEmpty()) {
            "外链图片需要可访问的 HTTPS 地址。"
        }
        return ImageReference.External(url)
    }
    require(src.isNotEmpty()) { "文档包含空图片地址。" }
    val relative = decodePath(src.substringBefore('#').substringBefore('?'))
    val path = if (relative.startsWith('/')) relative else {
        val directory = documentPath.substringBeforeLast('/', "")
        listOf(directory, relative).filter(String::isNotEmpty).joinToString("/")
    }
    return ImageReference.Local(normalizePath(path))
}

private fun decodePath(path: String) = URLDecoder.decode(path.replace("+", "%2B"), Charsets.UTF_8.name())

internal fun isDocumentPath(path: String): Boolean =
    path.isNotEmpty() && !path.startsWith('/') && '\\' !in path &&
        path.split('/').all { it.isNotEmpty() && it != "." && it != ".." }

private fun normalizePath(path: String): String {
    val parts = mutableListOf<String>()
    for (part in path.split('/')) {
        when (part) {
            "", "." -> Unit
            ".." -> {
                require(parts.isNotEmpty()) { "图片路径超出文档根目录。" }
                parts.removeAt(parts.lastIndex)
            }
            else -> parts.add(part)
        }
    }
    return parts.joinToString("/").also {
        require(isDocumentPath(it) && '\u0000' !in it) { "图片路径无效。" }
    }
}

private fun imageExtension(mime: String): String = when (mime.lowercase()) {
    "image/jpeg", "image/jpg" -> "jpg"
    "image/png" -> "png"
    "image/gif" -> "gif"
    "image/webp" -> "webp"
    "image/bmp", "image/x-ms-bmp" -> "bmp"
    "image/svg+xml" -> "svg"
    "image/x-icon", "image/vnd.microsoft.icon" -> "ico"
    "image/avif" -> "avif"
    else -> throw IOException("图片格式不受支持（${mime.ifBlank { "未知类型" }}）。")
}
