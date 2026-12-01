package app.hapi.companion.feature.files

import android.annotation.SuppressLint
import android.graphics.Color
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import java.io.ByteArrayInputStream

/**
 * Artifact HTML viewer.
 *
 * The page is untrusted model output, so the sandbox assumes the HTML is
 * hostile: JavaScript, frames, forms and remote loads are off at the WebView
 * layer, and a CSP repeats the same rules for anything the renderer misses.
 * CSS is filtered to a property allowlist; network-bearing values are dropped.
 * Any failure is still readable as source in the normal file viewer.
 */
private val DANGEROUS_ELEMENTS = Regex(
    "(?is)<(script|iframe|object|embed|form|textarea|select|button)\\b[^>]*>.*?</\\1\\s*>",
)
private val DANGEROUS_VOID_ELEMENTS = Regex(
    "(?is)<(base|link|meta|source|track|input)\\b[^>]*>",
)
private val EVENT_ATTRIBUTE = Regex("""(?is)\s+on[a-z0-9_-]+\s*=\s*("[^"]*"|'[^']*'|[^\s>]+)""")
private val URL_ATTRIBUTE = Regex(
    """(?is)\s+(href|src|action|formaction|poster|background)\s*=\s*("[^"]*"|'[^']*'|[^\s>]+)""",
)
private val STYLE_BLOCK = Regex("(?is)<style\\b[^>]*>(.*?)</style\\s*>")
private val STYLE_ATTRIBUTE = Regex("""(?is)\s+style\s*=\s*("([^"]*)"|'([^']*)')""")
private val BODY = Regex("(?is)<body\\b[^>]*>(.*?)</body\\s*>")
private val CSS_RULE_BODY = Regex("\\{([^{}]*)\\}")
private val CSS_IMPORT = Regex("(?is)@import[^;]*;?")
private val UNSAFE_CSS_VALUE = Regex(
    "(?is)(url\\s*\\(|expression\\s*\\(|javascript\\s*:|vbscript\\s*:|@import|behavior\\s*:|-moz-binding|data\\s*:\\s*text/html)",
)
private val SAFE_DATA_IMAGE = Regex(
    "(?is)^data:image/(png|jpe?g|gif|webp|avif);base64,[a-z0-9+/=\\s]+$",
)

private val SAFE_CSS_PROPERTIES = setOf(
    "align-content", "align-items", "align-self", "aspect-ratio",
    "background", "background-color", "background-image", "background-position",
    "background-repeat", "background-size", "border", "border-bottom",
    "border-bottom-color", "border-bottom-left-radius", "border-bottom-right-radius",
    "border-bottom-style", "border-bottom-width", "border-collapse", "border-color",
    "border-left", "border-left-color", "border-left-style", "border-left-width",
    "border-radius", "border-right", "border-right-color", "border-right-style",
    "border-right-width", "border-spacing", "border-style", "border-top",
    "border-top-color", "border-top-left-radius", "border-top-right-radius",
    "border-top-style", "border-top-width", "border-width", "bottom", "box-shadow",
    "box-sizing", "caption-side", "clear", "color", "column-gap", "columns",
    "display", "flex", "flex-basis", "flex-direction", "flex-flow", "flex-grow",
    "flex-shrink", "flex-wrap", "float", "font", "font-family", "font-size",
    "font-style", "font-variant", "font-weight", "gap", "grid", "grid-area",
    "grid-auto-columns", "grid-auto-flow", "grid-auto-rows", "grid-column",
    "grid-column-end", "grid-column-start", "grid-row", "grid-row-end",
    "grid-row-start", "grid-template", "grid-template-areas", "grid-template-columns",
    "grid-template-rows", "height", "justify-content", "justify-items", "justify-self",
    "left", "letter-spacing", "line-height", "list-style", "list-style-position",
    "list-style-type", "margin", "margin-bottom", "margin-left", "margin-right",
    "margin-top", "max-height", "max-width", "min-height", "min-width", "object-fit",
    "object-position", "opacity", "order", "overflow", "overflow-wrap", "overflow-x",
    "overflow-y", "padding", "padding-bottom", "padding-left", "padding-right",
    "padding-top", "position", "right", "row-gap", "table-layout", "text-align",
    "text-decoration", "text-decoration-color", "text-decoration-line",
    "text-decoration-style", "text-indent", "text-overflow", "text-transform", "top",
    "transform", "transform-origin", "vertical-align", "white-space", "width",
    "word-break", "word-spacing", "word-wrap", "z-index",
)

internal fun sanitizeArtifactHtml(html: String): String {
    // Report CSS commonly lives in <head>; collect it before body extraction or
    // the whole visual layer disappears.
    val styleBlocks = STYLE_BLOCK.findAll(html).joinToString("") { match ->
        "<style>${sanitizeCssRules(match.groupValues[1])}</style>"
    }
    var cleaned = STYLE_BLOCK.replace(html, "")
    cleaned = DANGEROUS_ELEMENTS.replace(cleaned, "")
    cleaned = DANGEROUS_VOID_ELEMENTS.replace(cleaned, "")
    cleaned = EVENT_ATTRIBUTE.replace(cleaned, "")
    cleaned = URL_ATTRIBUTE.replace(cleaned) { match ->
        val attribute = match.groupValues[1].lowercase()
        val value = match.groupValues[2].trim().removeSurrounding("\"").removeSurrounding("'")
        if (attribute == "src" && SAFE_DATA_IMAGE.matches(value)) " src=\"$value\"" else ""
    }
    cleaned = STYLE_ATTRIBUTE.replace(cleaned) { match ->
        val value = match.groupValues[2].ifEmpty { match.groupValues[3] }
        val safe = sanitizeCssDeclarations(value)
        if (safe.isBlank()) "" else " style=\"$safe\""
    }
    val body = BODY.find(cleaned)?.groupValues?.get(1) ?: cleaned
    return styleBlocks + body
}

private fun sanitizeCssRules(css: String): String {
    val withoutImports = CSS_IMPORT.replace(css, "")
    return CSS_RULE_BODY.replace(withoutImports) { match ->
        "{${sanitizeCssDeclarations(match.groupValues[1])}}"
    }
}

internal fun sanitizeCssDeclarations(css: String): String =
    css.split(';')
        .mapNotNull { declaration ->
            val colon = declaration.indexOf(':')
            if (colon <= 0) return@mapNotNull null
            val property = declaration.substring(0, colon).trim().lowercase()
            val value = declaration.substring(colon + 1).trim()
            if (property !in SAFE_CSS_PROPERTIES || value.isBlank()) return@mapNotNull null
            if (UNSAFE_CSS_VALUE.containsMatchIn(value)) return@mapNotNull null
            "$property: $value"
        }
        .joinToString("; ")

internal fun artifactHtmlDocument(html: String, background: String, foreground: String): String {
    val body = sanitizeArtifactHtml(html)
    return """
        <!DOCTYPE html>
        <html lang="zh-CN">
        <head>
        <meta charset="utf-8">
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src data:; style-src 'unsafe-inline'; font-src data:; media-src 'none'; connect-src 'none'; frame-src 'none'; base-uri 'none'; form-action 'none'">
        <style>
        html, body { margin: 0; padding: 0; background: $background; color: $foreground; }
        body { padding: 16px; font-family: system-ui, -apple-system, "Noto Sans SC", sans-serif; font-size: 16px; line-height: 1.6; overflow-wrap: break-word; }
        img { max-width: 100%; height: auto; }
        table { max-width: 100%; border-collapse: collapse; }
        th, td { padding: 6px 8px; border: 1px solid rgba(127,127,127,.35); text-align: left; }
        pre { overflow-x: auto; padding: 12px; border-radius: 8px; background: rgba(127,127,127,.12); }
        code { font-family: ui-monospace, SFMono-Regular, Consolas, monospace; }
        a { color: inherit; }
        </style>
        </head>
        <body>$body</body>
        </html>
    """.trimIndent()
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HtmlArtifactView(html: String, modifier: Modifier = Modifier) {
    val background = MaterialTheme.colorScheme.surface
    val foreground = MaterialTheme.colorScheme.onSurface
    val document = remember(html, background, foreground) {
        artifactHtmlDocument(html, background.toCssHex(), foreground.toCssHex())
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val webView = remember {
        WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setBackgroundColor(Color.TRANSPARENT)
            settings.javaScriptEnabled = false
            settings.domStorageEnabled = false
            settings.databaseEnabled = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.blockNetworkLoads = true
            settings.loadsImagesAutomatically = true
            settings.mediaPlaybackRequiresUserGesture = true
            settings.builtInZoomControls = false
            settings.displayZoomControls = false
            settings.setSupportZoom(false)
            isVerticalScrollBarEnabled = true
            isHorizontalScrollBarEnabled = false
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean = true

                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): WebResourceResponse = blockedResponse()
            }
        }
    }
    DisposableEffect(webView) {
        onDispose { webView.destroy() }
    }
    AndroidView(
        factory = { webView },
        update = { view ->
            if (view.tag != document) {
                view.tag = document
                view.loadDataWithBaseURL(null, document, "text/html", "utf-8", null)
            }
        },
        modifier = modifier.fillMaxSize(),
    )
}

private fun blockedResponse(): WebResourceResponse =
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
