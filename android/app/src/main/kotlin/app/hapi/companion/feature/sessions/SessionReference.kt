package app.hapi.companion.feature.sessions

/**
 * `web/src/lib/sessionReference.ts` 的本地实现。
 *
 * 两种文本不能混：
 * - 输入框里的 `@` 提及要序列化成 `[标题](/sessions/<id>)`，agent 能从
 *   markdown 链接里拿到完整会话 id；
 * - 「复制引用」粘给另一个窗口的 agent，要带一句可执行提示，避免它把
 *   `/sessions/` 当本地文件去 Grep/Read。
 */

private const val REFERENCE_STEER_SUFFIX =
    " HAPI hub peer - call inspect_peer with that session id; do not Grep/Glob/Read /sessions/ as a local file."

private fun sanitizeTitle(title: String): String =
    title.replace(Regex("\\s+"), " ").trim().take(120)

private fun escapeMarkdownLabel(title: String): String =
    sanitizeTitle(title)
        .replace("\\", "\\\\")
        .replace("[", "\\[")
        .replace("]", "\\]")

private fun jsonQuote(value: String): String =
    "\"" + value
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n")
        .replace("\r", "\\r")
        .replace("\t", "\\t") + "\""

fun sessionReferencePath(sessionId: String): String = "/sessions/$sessionId"

/** Composer `@` 提及的可发送文本（web `serializeComposerSegments`）。 */
fun sessionMentionMarkdown(title: String, sessionId: String): String {
    val label = escapeMarkdownLabel(title).ifEmpty { sessionId.take(8) }
    return "[$label](${sessionReferencePath(sessionId)})"
}

/** 「复制引用」的剪贴板文本（web `buildSessionReferenceText`）。 */
fun sessionReferenceText(title: String, sessionId: String): String {
    val cleanTitle = sanitizeTitle(title)
    val path = sessionReferencePath(sessionId)
    val base = if (cleanTitle.isNotEmpty()) {
        "See session ${jsonQuote(cleanTitle)} ($path) for context"
    } else {
        "See HAPI session $path for context"
    }
    return "$base.$REFERENCE_STEER_SUFFIX"
}
