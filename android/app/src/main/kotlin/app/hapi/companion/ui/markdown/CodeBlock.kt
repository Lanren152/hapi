package app.hapi.companion.ui.markdown

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import app.hapi.companion.ui.theme.HapiTypography
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.R
import app.hapi.companion.di.LocalChatDisplay
import app.hapi.companion.ui.components.FullTextAction
import app.hapi.companion.ui.theme.hapi
import dev.snipme.highlights.Highlights
import dev.snipme.highlights.model.BoldHighlight
import dev.snipme.highlights.model.CodeHighlight
import dev.snipme.highlights.model.ColorHighlight
import dev.snipme.highlights.model.SyntaxLanguage
import dev.snipme.highlights.model.SyntaxThemes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Above this many lines highlighting is skipped and the block renders plain. */
private const val MAX_HIGHLIGHT_LINES = 400

private const val HIGHLIGHT_CACHE_SIZE = 200

/** Blank line (optionally with spaces) separates two code paragraphs. */
private val PARAGRAPH_BREAK = Regex("\n[ \t]*\n+")

private data class HighlightKey(
    val codeHash: Int,
    val codeLength: Int,
    val language: String?,
    val dark: Boolean,
)

/** LRU (access-order) cache of computed highlight spans, shared app-wide. */
private object HighlightCache {
    private val map = object : LinkedHashMap<HighlightKey, List<CodeHighlight>>(64, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<HighlightKey, List<CodeHighlight>>,
        ): Boolean = size > HIGHLIGHT_CACHE_SIZE
    }

    @Synchronized
    fun get(key: HighlightKey): List<CodeHighlight>? = map[key]

    @Synchronized
    fun put(key: HighlightKey, value: List<CodeHighlight>) {
        map[key] = value
    }
}

/**
 * Fenced-code surface: language chip + copy button header, then the body split
 * into **段落** (blank-line separated runs), horizontally scrolling monospaced
 * text with `highlights`-based syntax coloring computed off the main thread.
 *
 * 无障碍粒度：正文按空行拆成多段，**每段是一个独立的 [Text] = 一个焦点**，
 * 与 markdown 正文的自然段规则一致；不再把整块代码合成单一朗读单元。
 * 语言标签是装饰性的（静默），复制按钮是显式操作，保留自己的焦点。
 */
@Composable
fun CodeBlock(code: String, language: String?, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.hapi
    val display = LocalChatDisplay.current
    val languageLabel = language ?: stringResource(R.string.code_plain_fallback)
    val quiet = display.quietMarkdownBlocks

    Column(
        modifier = modifier
            // 不用 Modifier.clip：超高内容会建立超大裁剪层，层内按钮/文本的命中测试
            // 会整体失效（见 PlainSurface 的说明）。带形状的 background/border 画出来
            // 一样是圆角，且不建立裁剪层。
            .then(
                if (quiet) Modifier.border(
                    androidx.compose.foundation.BorderStroke(1.dp, colors.divider),
                    RoundedCornerShape(MaterialTheme.radii.block),
                ) else Modifier.background(colors.codeBackground, RoundedCornerShape(MaterialTheme.radii.block)),
            ),
    ) {
        if (!quiet) Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.codeHeaderBackground)
                .padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                // A8（2026-11-22）：小写语言名（iOS 口径），不再是全大写标签。
                text = languageLabel.lowercase(),
                fontFamily = HapiTypography.monoFamily,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.8.sp,
                color = colors.codeHeaderForeground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                // 语言标签只是装饰，不让读屏单独停在「PYTHON」上。
                modifier = Modifier
                    .weight(1f)
                    .clearAndSetSemantics { },
            )
            FullTextAction(code, compact = true)
        }
        val highlighted = rememberHighlightedCode(code, language, colors.isDark)
        val paragraphs = remember(highlighted) { splitCodeParagraphs(highlighted) }
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                paragraphs.forEach { paragraph ->
                    Text(
                        text = paragraph,
                        fontFamily = HapiTypography.monoFamily,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        softWrap = true,
                    )
                }
            }
        }
    }
}

/** 按空行切段；没有空行时整块就是一段。 */
internal fun splitCodeParagraphs(code: AnnotatedString): List<AnnotatedString> {
    val raw = code.text
    if (raw.isBlank()) return listOf(code)
    val breaks = PARAGRAPH_BREAK.findAll(raw).map { it.range }.toList()
    if (breaks.isEmpty()) return listOf(code)
    val segments = mutableListOf<AnnotatedString>()
    var start = 0
    breaks.forEach { range ->
        if (range.first > start) segments += code.subSequence(start, range.first)
        start = range.last + 1
    }
    if (start < raw.length) segments += code.subSequence(start, raw.length)
    return segments.ifEmpty { listOf(code) }
}

@Composable
private fun rememberHighlightedCode(code: String, language: String?, dark: Boolean): AnnotatedString {
    val eligible = language != null &&
        code.isNotBlank() &&
        countLines(code) <= MAX_HIGHLIGHT_LINES &&
        resolveLanguage(language) != SyntaxLanguage.DEFAULT
    val key = HighlightKey(code.hashCode(), code.length, language?.lowercase(), dark)

    val highlighted by produceState(
        initialValue = HighlightCache.get(key)?.let { applyHighlights(code, it) } ?: AnnotatedString(code),
        key1 = key,
    ) {
        // Producer restarts on key change: reset synchronously (cache or plain)
        // so a recycled composable never shows spans from the previous code.
        val cached = HighlightCache.get(key)
        value = cached?.let { applyHighlights(code, it) } ?: AnnotatedString(code)
        if (cached == null && eligible) {
            val spans = withContext(Dispatchers.Default) {
                computeHighlights(code, language!!, dark)
            }
            HighlightCache.put(key, spans)
            value = applyHighlights(code, spans)
        }
    }
    return highlighted
}

private fun countLines(code: String): Int {
    var lines = 1
    for (ch in code) if (ch == '\n') lines += 1
    return lines
}

private val LANGUAGE_ALIASES = mapOf(
    "js" to "javascript",
    "jsx" to "javascript",
    "mjs" to "javascript",
    "cjs" to "javascript",
    "ts" to "typescript",
    "tsx" to "typescript",
    "py" to "python",
    "rb" to "ruby",
    "kts" to "kotlin",
    "sh" to "shell",
    "bash" to "shell",
    "zsh" to "shell",
    "shellsession" to "shell",
    "c++" to "cpp",
    "cs" to "csharp",
    "golang" to "go",
)

private fun resolveLanguage(raw: String?): SyntaxLanguage {
    if (raw == null) return SyntaxLanguage.DEFAULT
    val name = LANGUAGE_ALIASES[raw.lowercase()] ?: raw.lowercase()
    return SyntaxLanguage.values().firstOrNull { it.name.equals(name, ignoreCase = true) }
        ?: SyntaxLanguage.DEFAULT
}

private fun computeHighlights(code: String, language: String, dark: Boolean): List<CodeHighlight> =
    try {
        Highlights.Builder()
            .code(code)
            .language(resolveLanguage(language))
            .theme(SyntaxThemes.darcula(darkMode = dark))
            .build()
            .getHighlights()
    } catch (_: Exception) {
        // Highlighting is cosmetic; malformed input must never take the UI down.
        emptyList()
    }

private fun applyHighlights(code: String, highlights: List<CodeHighlight>): AnnotatedString {
    if (highlights.isEmpty()) return AnnotatedString(code)
    return buildAnnotatedString {
        append(code)
        for (highlight in highlights) {
            val start = highlight.location.start.coerceIn(0, code.length)
            val end = highlight.location.end.coerceIn(0, code.length)
            if (end <= start) continue
            when (highlight) {
                is ColorHighlight -> addStyle(
                    SpanStyle(color = Color(0xFF000000.toInt() or highlight.rgb)),
                    start,
                    end,
                )
                is BoldHighlight -> addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, end)
            }
        }
    }
}
