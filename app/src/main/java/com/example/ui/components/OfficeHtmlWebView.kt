package com.example.ui.components

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File

private class FolioWebJsBridge(
    private val mainHandler: Handler,
    private val onSlideClickProvider: () -> ((Int) -> Unit)?
) {
    @JavascriptInterface
    fun onSlideClick(index: Int) {
        val cb = onSlideClickProvider() ?: return
        mainHandler.post { cb(index) }
    }
}

/**
 * Offline Chromium Blink WebView renderer for full-fidelity OOXML (.pptx / .docx / .doc / .odt) HTML5/CSS3/SVG output.
 * Security & offline policy:
 * - blockNetworkLoads = true (strictly offline)
 * - allowContentAccess = false
 * - loadDataWithBaseURL restricted to private doc media directory
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun OfficeHtmlWebView(
    html: String,
    mediaBaseDir: File,
    modifier: Modifier = Modifier,
    isDarkBackground: Boolean = false,
    onSlideClick: ((Int) -> Unit)? = null
) {
    val context = LocalContext.current
    val currentOnSlideClick by rememberUpdatedState(onSlideClick)
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    val webView = remember(context) {
        WebView(context).apply {
            setBackgroundColor(if (isDarkBackground) Color.parseColor("#111316") else Color.parseColor("#E6E2DA"))
            isVerticalScrollBarEnabled = true
            isHorizontalScrollBarEnabled = true
            overScrollMode = WebView.OVER_SCROLL_IF_CONTENT_SCROLLS

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = false
                allowFileAccess = true
                allowContentAccess = false
                @Suppress("DEPRECATION")
                allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                allowUniversalAccessFromFileURLs = false
                blockNetworkLoads = true
                loadsImagesAutomatically = true
                builtInZoomControls = true
                displayZoomControls = false
                setSupportZoom(true)
                useWideViewPort = true
                loadWithOverviewMode = true
                layoutAlgorithm = WebSettings.LayoutAlgorithm.NORMAL
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            }

            addJavascriptInterface(
                FolioWebJsBridge(mainHandler) { currentOnSlideClick },
                "FolioBridge"
            )

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val scheme = request?.url?.scheme?.lowercase().orEmpty()
                    return scheme != "file" && scheme != "about"
                }
            }
        }
    }

    DisposableEffect(webView) {
        onDispose {
            runCatching {
                webView.removeJavascriptInterface("FolioBridge")
                webView.stopLoading()
                webView.clearHistory()
                webView.removeAllViews()
                webView.destroy()
            }
        }
    }

    AndroidView(
        factory = { webView },
        update = { wv ->
            wv.setBackgroundColor(if (isDarkBackground) Color.parseColor("#111316") else Color.parseColor("#E6E2DA"))
            val contentKey = "${html.length}:${html.hashCode()}"
            if (wv.tag != contentKey) {
                wv.tag = contentKey
                mediaBaseDir.mkdirs()
                val baseUri = mediaBaseDir.toURI().toString().let { if (it.endsWith("/")) it else "$it/" }
                wv.loadDataWithBaseURL(baseUri, html, "text/html", "UTF-8", null)
            }
        },
        modifier = modifier
    )
}
