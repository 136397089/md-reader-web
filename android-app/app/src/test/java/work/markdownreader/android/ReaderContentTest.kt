package work.markdownreader.android

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.spec.MGF1ParameterSpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource

class ReaderContentTest {
    @Test
    fun localImageLinksKeepEncodedNamesAndCannotEscapeTheDocumentRoot() {
        val path = "课程/第一课.md"
        assertEquals(
            ImageReference.Local("图片/A+B & C#1.png"),
            imageReference("/api/image?path=课程/../图片/A%2BB%20%26%20C%231.png", path),
        )
        assertEquals(ImageReference.Local("图片/a.png"), imageReference("../图片/a.png", path))
        assertThrows(IllegalArgumentException::class.java) { imageReference("../../a.png", path) }
        assertThrows(IllegalArgumentException::class.java) { imageReference("http://example.org/a.png", path) }
    }

    @Test
    fun snapshotContainsOnlyLocalImagesAndKeepsFormulaAndDiagramSource() {
        val cacheCalls = mutableListOf<String>()
        val html = prepareReaderBody(
            """
            <script>alert(1)</script><iframe src="https://example.org"></iframe>
            <h2 id="guide">目录</h2><a href="#guide">锚点</a>
            <a href="../下一课.md">下一课</a><a href="javascript:alert(1)">脚本</a>
            <span class="math-inline">${'$'}x^2${'$'}</span>
            <pre><code class="language-mermaid">graph TD; A --&gt; B</code></pre>
            <img src="/api/image?path=课程/A%20B.png" onerror="alert(1)">
            <img src="/api/image?path=课程/A%20B.png">
            """.trimIndent(),
            "课程/第一课.md",
        ) { address ->
            cacheCalls.add(address)
            "image-1.png"
        }
        val page = Jsoup.parseBodyFragment(html)
        assertEquals(listOf("/api/image?path=课程/A%20B.png"), cacheCalls)
        assertEquals(listOf("image-1.png", "image-1.png"), page.select("img").eachAttr("src"))
        assertEquals(0, page.select("script, iframe, img[onerror]").size)
        assertEquals("${'$'}x^2${'$'}", page.selectFirst(".math-inline")?.text())
        assertEquals("graph TD; A --> B", page.selectFirst("code.language-mermaid")?.text())
        assertEquals("guide", page.selectFirst("h2")?.id())
        assertEquals("#guide", page.selectFirst("a")?.attr("href"))
        assertTrue(page.select("a")[1].attr("href").startsWith("/document-link?path="))
        assertFalse(page.select("a")[2].hasAttr("href"))
    }

    @Test
    fun nativeLoginUsesSha256ForOaepAndMgf1() {
        val keys = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val pem = Base64.getMimeEncoder(64, byteArrayOf(10)).encodeToString(keys.public.encoded)
        val html = "<script>const PUBLIC_KEY = `-----BEGIN PUBLIC KEY-----\n$pem\n-----END PUBLIC KEY-----`;</script>"
        val encrypted = encryptReaderPassword(html, "阅读密码")
        val cipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            keys.private,
            OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT),
        )
        assertEquals("阅读密码", cipher.doFinal(Base64.getDecoder().decode(encrypted)).decodeToString())
    }
}
