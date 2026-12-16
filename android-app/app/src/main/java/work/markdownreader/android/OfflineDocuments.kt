package work.markdownreader.android

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.safety.Cleaner
import org.jsoup.safety.Safelist
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.UUID

@Entity(tableName = "offline_documents", primaryKeys = ["serverId", "path"])
internal data class OfflineDocument(
    val serverId: String,
    val path: String,
    val title: String,
    val snapshot: String,
    val cachedAt: Long,
)

@Dao
internal interface OfflineDao {
    @Query("SELECT * FROM offline_documents ORDER BY cachedAt DESC, title")
    fun observe(): Flow<List<OfflineDocument>>

    @Query("SELECT * FROM offline_documents WHERE serverId = :serverId AND path = :path LIMIT 1")
    fun find(serverId: String, path: String): OfflineDocument?

    @Query("SELECT snapshot FROM offline_documents")
    fun snapshots(): List<String>

    @Upsert
    fun save(document: OfflineDocument)
}

@Database(entities = [OfflineDocument::class], version = 1, exportSchema = false)
internal abstract class OfflineDatabase : RoomDatabase() {
    abstract fun documents(): OfflineDao
}

internal class OfflineDocuments(context: Context, private val api: ReaderApi = ReaderApi()) {
    private val dao = Room.databaseBuilder(context, OfflineDatabase::class.java, "offline-library.db")
        .build().documents()
    val root = File(context.filesDir, "reader-documents")

    val documents: Flow<List<OfflineDocument>> = dao.observe()

    suspend fun tidy() = withContext(Dispatchers.IO) {
        val active = dao.snapshots().toSet()
        root.listFiles()?.filter { it.name !in active }?.forEach { it.deleteRecursively() }
    }

    suspend fun list(settings: ServerSettings, path: String) = withContext(Dispatchers.IO) {
        api.withSession(settings) { it.list(path) }
    }

    suspend fun find(serverId: String, path: String) = withContext(Dispatchers.IO) {
        dao.find(serverId, path)?.takeIf { File(root, "${it.snapshot}/index.html").isFile }
    }

    suspend fun download(settings: ServerSettings, path: String, title: String) = withContext(Dispatchers.IO) {
        require(isDocumentPath(path)) { "文档路径无效。" }
        val snapshot = UUID.randomUUID().toString()
        val working = File(root, ".$snapshot")
        val finalized = File(root, snapshot)
        check(working.mkdirs()) { "无法准备离线目录，请检查设备存储空间。" }
        var published = false
        try {
            api.withSession(settings) { session ->
                // If a session expires during image download, the authenticated retry starts clean.
                working.listFiles()?.forEach { it.deleteRecursively() }
                val html = session.markdown(path)
                var remaining = MAX_IMAGE_BYTES_PER_DOCUMENT
                var imageNumber = 0
                val body = prepareReaderBody(html, path) { source ->
                    val number = ++imageNumber
                    val temporaryImage = File(working, "image-$number.part")
                    val extension = session.storeImage(source, path, temporaryImage, minOf(remaining, MAX_IMAGE_BYTES))
                    remaining -= temporaryImage.length()
                    val imageFile = File(working, "image-$number.$extension")
                    check(temporaryImage.renameTo(imageFile)) { "离线图片保存失败。" }
                    imageFile.name
                }
                File(working, "index.html").bufferedWriter().use { writer ->
                    writer.write(READER_HEAD)
                    writer.write(body)
                    writer.write("</main></body></html>")
                }
            }
            check(working.renameTo(finalized)) { "离线文档保存失败。" }
            val document = OfflineDocument(settings.id, path, title, snapshot, System.currentTimeMillis())
            dao.save(document)
            published = true
            document
        } finally {
            working.deleteRecursively()
            if (!published) finalized.deleteRecursively()
        }
    }

    companion object {
        private const val MAX_IMAGE_BYTES = 30L * 1024 * 1024
        private const val MAX_IMAGE_BYTES_PER_DOCUMENT = 120L * 1024 * 1024
    }
}

private val readerTags = Safelist.relaxed()
    .addTags("article", "section", "details", "summary", "del", "ins", "mark", "kbd", "samp", "sup", "sub", "caption", "colgroup", "col", "dt", "dd", "dl")
    .addAttributes(":all", "id", "class", "title", "aria-label")
    .addAttributes("a", "href")
    .addAttributes("details", "open")
    .addAttributes("th", "scope", "align")
    .addAttributes("img", "width", "height")
    .removeProtocols("a", "href", "http", "https", "ftp", "mailto")
    .removeProtocols("img", "src", "http", "https")

internal fun prepareReaderBody(html: String, documentPath: String, cacheImage: (String) -> String): String {
    val raw = Jsoup.parseBodyFragment(html)
    raw.select("script, style, link, base, iframe, object, embed, form, template, input, svg").remove()
    val clean = Cleaner(readerTags).clean(raw)
    clean.outputSettings().prettyPrint(false)
    val files = mutableMapOf<String, String>()
    for (image in clean.select("img[src]")) {
        val address = image.attr("src")
        val localPath = try {
            files.getOrPut(address) { cacheImage(address) }
        } catch (error: LoginRequired) {
            throw error
        } catch (error: IOException) {
            throw IOException("图片「${imageName(image.attr("alt"), address)}」保存失败。 ${error.message}", error)
        } catch (error: IllegalArgumentException) {
            throw IOException("图片「${imageName(image.attr("alt"), address)}」保存失败。 ${error.message}", error)
        }
        image.attr("src", localPath)
        image.attr("loading", "lazy")
    }
    for (link in clean.select("a[href]")) {
        val target = readerLink(link.attr("href"), documentPath)
        if (target == null) link.removeAttr("href") else link.attr("href", target)
    }
    clean.select("table").forEach { it.wrap("<div class=\"table-scroll\"></div>") }
    return clean.body().html()
}

private fun imageName(alt: String, address: String) =
    alt.ifBlank { if (address.startsWith("data:")) "内嵌图片" else address.substringAfterLast('/') }.take(70)

private fun readerLink(href: String, documentPath: String): String? {
    val address = href.trim()
    if (address.startsWith('#')) return address
    if (address.startsWith("https://", true) || address.startsWith("http://", true)) return address
    if (address.isEmpty() || address.startsWith("//") || ':' in address.substringBefore('/')) return null
    val target = runCatching {
        (imageReference(address, documentPath) as ImageReference.Local).path
    }.getOrNull() ?: return null
    if (!target.endsWith(".md", true) && !target.endsWith(".markdown", true)) return null
    return "/document-link?path=" + URLEncoder.encode(target, "UTF-8")
}

private const val READER_HEAD = """
<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="color-scheme" content="light dark">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self'; font-src 'self'; base-uri 'none'; form-action 'none'">
<link rel="stylesheet" href="/assets/reader/reader.css">
<script defer src="/assets/reader/reader.js"></script>
<script defer src="/assets/reader/vendor/mathjax.min.js"></script>
</head>
<body><main>
"""
