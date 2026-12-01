package app.hapi.companion.ui.markdown

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.text.TextUtils
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.hapi.companion.R
import java.io.ByteArrayInputStream

/**
 * Offline KaTeX / Mermaid renderer for Android code fences.
 *
 * The WebView only loads assets from `assets/math/`; network, file access,
 * DOM storage and navigation are off. The document itself is data, not HTML
 * from the model, and is escaped before it reaches the page.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MathMermaidView(
    code: String,
    kind: Kind,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val foreground = MaterialTheme.colorScheme.onSurface
    val a11yLabel = stringResource(
        if (kind == Kind.MATH) R.string.rich_math_label else R.string.rich_mermaid_label,
    )
    val html = remember(code, kind, dark, foreground) {
        buildMathMermaidHtml(
            code = code,
            kind = kind,
            dark = dark,
            foreground = foreground.toCssHex(),
        )
    }
    val height = if (kind == Kind.MERMAID) 320.dp else 180.dp
    val webView = remember {
        WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setBackgroundColor(Color.TRANSPARENT)
            overScrollMode = WebView.OVER_SCROLL_NEVER
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = false
            settings.databaseEnabled = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.blockNetworkLoads = true
            settings.loadsImagesAutomatically = true
            settings.builtInZoomControls = false
            settings.displayZoomControls = false
            settings.setSupportZoom(false)
            importantForAccessibility = WebView.IMPORTANT_FOR_ACCESSIBILITY_YES
            contentDescription = "$a11yLabel：$code"
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): WebResourceResponse {
                    val url = request?.url?.toString().orEmpty()
                    val prefix = "https://appassets.local/math/"
                    if (!url.startsWith(prefix)) return blocked()
                    val path = url.removePrefix(prefix).substringBefore('?').substringBefore('#')
                    return serveAsset(context, path) ?: blocked()
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean = true
            }
        }
    }
    DisposableEffect(webView) {
        onDispose { webView.destroy() }
    }
    AndroidView(
        factory = { webView },
        update = { view ->
            if (view.tag != html) {
                view.tag = html
                view.loadDataWithBaseURL(
                    "https://appassets.local/math/",
                    html,
                    "text/html",
                    "utf-8",
                    null,
                )
            }
        },
        modifier = modifier
            .fillMaxWidth()
            .height(height),
    )
}

enum class Kind {
    MATH,
    MERMAID,
}

private fun buildMathMermaidHtml(
    code: String,
    kind: Kind,
    dark: Boolean,
    foreground: String,
): String {
    val escaped = TextUtils.htmlEncode(code)
    val body = if (kind == Kind.MATH) {
        "<div id=\"content\">\\[$escaped\\]</div>"
    } else {
        "<pre class=\"mermaid\">$escaped</pre>"
    }
    val render = if (kind == Kind.MATH) {
        """
        renderMathInElement(document.getElementById('content'), {
          delimiters: [
            {left: '\\[', right: '\\]', display: true},
            {left: '\\(', right: '\\)', display: false}
          ],
          throwOnError: false
        });
        """.trimIndent()
    } else {
        """
        mermaid.initialize({ startOnLoad: false, securityLevel: 'strict', theme: '${if (dark) "dark" else "neutral"}' });
        mermaid.run({ querySelector: '.mermaid' }).catch(function () {});
        """.trimIndent()
    }
    return """
        <!doctype html>
        <html><head>
        <meta charset="utf-8">
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'self' 'unsafe-inline' 'unsafe-eval'; style-src 'self' 'unsafe-inline'; font-src 'self'; img-src data:; connect-src 'none'; base-uri 'none'; form-action 'none'">
        <link rel="stylesheet" href="katex.min.css">
        <script src="katex.min.js"></script>
        <script src="auto-render.min.js"></script>
        <script src="mermaid.min.js"></script>
        <style>
        html, body { margin: 0; padding: 0; background: transparent; color: $foreground; }
        body { padding: 8px; overflow: auto; font-family: system-ui, sans-serif; font-size: 16px; }
        #content { overflow-x: auto; }
        .mermaid { margin: 0; overflow-x: auto; }
        </style>
        </head><body>$body<script>$render</script></body></html>
    """.trimIndent()
}

private fun serveAsset(context: Context, path: String): WebResourceResponse? {
    if (path.isBlank() || path.contains("..")) return null
    return try {
        val stream = context.assets.open("math/$path")
        WebResourceResponse(mimeFor(path), if (mimeFor(path).startsWith("text/") || path.endsWith(".js")) "utf-8" else null, stream)
    } catch (_: Exception) {
        null
    }
}

private fun mimeFor(path: String): String = when {
    path.endsWith(".js") -> "application/javascript"
    path.endsWith(".css") -> "text/css"
    path.endsWith(".woff2") -> "font/woff2"
    path.endsWith(".woff") -> "font/woff"
    path.endsWith(".ttf") -> "font/ttf"
    else -> "application/octet-stream"
}

private fun blocked(): WebResourceResponse =
    WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

private fun androidx.compose.ui.graphics.Color.toCssHex(): String {
    val argb = toArgb()
    return String.format(
        "#%02X%02X%02X",
        (argb shr 16) and 0xFF,
        (argb shr 8) and 0xFF,
        argb and 0xFF,
    )
}
