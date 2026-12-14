package app.hapi.companion.feature.files

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Full-fidelity HTML viewer.
 *
 * The page renders the way a browser would: JavaScript, network resources,
 * frames, forms and external styles all work. Model output is executable
 * content, so the WebView deliberately has no JavaScript bridge and no file or
 * content access; everything else is left to the document itself.
 */

private val FULL_DOCUMENT = Regex(
    "(?is)^\\uFEFF?\\s*(<!--.*?-->\\s*)*(<!doctype[^>]*>\\s*)?(<html\\b|<head\\b|<body\\b)",
)

/** Full documents pass through untouched; fragments get a mobile viewport. */
internal fun renderableHtmlDocument(html: String): String {
    if (FULL_DOCUMENT.containsMatchIn(html)) return html
    return """
        <!DOCTYPE html>
        <html lang="zh-CN">
        <head>
        <meta charset="utf-8">
        <meta name="viewport" content="width=device-width, initial-scale=1">
        </head>
        <body>$html</body>
        </html>
    """.trimIndent()
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HtmlArtifactView(html: String, modifier: Modifier = Modifier) {
    val document = remember(html) { renderableHtmlDocument(html) }
    val background = MaterialTheme.colorScheme.surface
    val context = androidx.compose.ui.platform.LocalContext.current
    var canGoBack by remember { mutableStateOf(false) }
    val webView = remember {
        WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.blockNetworkLoads = false
            settings.loadsImagesAutomatically = true
            settings.mediaPlaybackRequiresUserGesture = true
            settings.setSupportZoom(true)
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            isVerticalScrollBarEnabled = true
            isHorizontalScrollBarEnabled = false
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                    canGoBack = view?.canGoBack() == true
                }
            }
        }
    }
    BackHandler(enabled = canGoBack) { webView.goBack() }
    DisposableEffect(webView) {
        onDispose { webView.destroy() }
    }
    AndroidView(
        factory = { webView },
        update = { view ->
            view.setBackgroundColor(background.toArgb())
            if (view.tag != document) {
                view.tag = document
                view.loadDataWithBaseURL(null, document, "text/html", "utf-8", null)
            }
        },
        modifier = modifier.fillMaxSize(),
    )
}
