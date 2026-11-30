package app.hapi.companion.ui.markdown

/** 裸 URL 的命中范围；range 不包含尾部标点。 */
internal data class BareUrlSpan(
    val range: IntRange,
    val url: String,
)

private val bareUrlPattern = Regex("""https?://[^\s<>"'`]+""", RegexOption.IGNORE_CASE)
private val trailingUrlPunctuation = setOf(
    '.', ',', ';', ':', '!', '?',
    '。', '，', '；', '：', '！', '？', '、',
    ')', ']', '}', '）', '】', '》', '」', '』', '”', '’',
)

/**
 * 普通 Text 节点里的裸 http(s) URL。调用方必须保证不在 Code / Link 内；
 * 这里只做词法切分，URL 安全策略仍由 HrefPolicy.classify 决定。
 */
internal fun findBareUrls(text: String): List<BareUrlSpan> {
    val result = mutableListOf<BareUrlSpan>()
    for (match in bareUrlPattern.findAll(text)) {
        val start = match.range.first
        if (start > 0) {
            val previous = text[start - 1]
            // 排除邮箱、路径片段和 foohttps:// 这种粘在标识符后的伪 URL。
            if (previous.isLetterOrDigit() || previous in "_@/\\") continue
        }
        var end = match.range.last + 1
        while (end > start && text[end - 1] in trailingUrlPunctuation) end--
        if (end <= start) continue
        val url = text.substring(start, end)
        val host = url.substringAfter("://", missingDelimiterValue = "")
        if (host.isBlank() || host.startsWith('/') || host.startsWith('\\')) continue
        result += BareUrlSpan(start until end, url)
    }
    return result
}

/** 整个代码块 trim 后必须只有一个 URL；多行、命令、JSON、混 URL 全部返回 null。 */
internal fun singleUrlFromCodeBlock(code: String): String? {
    val trimmed = code.trim()
    if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null
    val urls = findBareUrls(trimmed)
    if (urls.size != 1) return null
    return trimmed.takeIf { urls.single().range == trimmed.indices }
}
