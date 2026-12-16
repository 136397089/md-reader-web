package work.markdownreader.android

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewFeature
import java.io.ByteArrayInputStream
import java.io.File

private const val ASSET_DOMAIN = WebViewAssetLoader.DEFAULT_DOMAIN

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun DocumentWebView(
    document: OfflineDocument,
    snapshotRoot: File,
    followDocument: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val onFollow = rememberUpdatedState(followDocument)
    val address = "https://$ASSET_DOMAIN/snapshots/${document.snapshot}/index.html"
    AndroidView(
        modifier = modifier,
        factory = { context ->
            val assetLoader = WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
                .addPathHandler(
                    "/snapshots/",
                    WebViewAssetLoader.InternalStoragePathHandler(context, snapshotRoot),
                )
                .build()
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                settings.setSupportZoom(true)
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                    WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, false)
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                        val uri = request.url
                        if (uri.scheme == "https" && uri.host == ASSET_DOMAIN) {
                            assetLoader.shouldInterceptRequest(uri)?.let { return it }
                        }
                        return WebResourceResponse(
                            "text/plain", "UTF-8", 404, "Not Found", emptyMap(),
                            ByteArrayInputStream(ByteArray(0)),
                        )
                    }

                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        val uri = request.url
                        if (!request.isForMainFrame || !request.hasGesture()) return true
                        if (uri.host == ASSET_DOMAIN && uri.scheme == "https") {
                            if (uri.path == "/document-link") {
                                uri.getQueryParameter("path")?.takeIf(::isDocumentPath)?.let(onFollow.value)
                                return true
                            }
                            return uri.fragment == null || uri.path != view.url?.toUri()?.path
                        }
                        if (uri.scheme == "https" || uri.scheme == "http") {
                            try {
                                context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                            } catch (_: ActivityNotFoundException) {
                                // No installed app handles this address.
                            }
                        }
                        return true
                    }
                }
            }
        },
        update = { view ->
            if (view.tag != address) {
                view.tag = address
                view.loadUrl(address)
            }
        },
        onRelease = { it.destroy() },
    )
}
