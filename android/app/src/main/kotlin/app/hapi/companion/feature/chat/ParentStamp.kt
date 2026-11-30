package app.hapi.companion.feature.chat

/**
 * 上游 `spawn_peer` 的父子凭证（2026-11-06）：
 * 子会话首条用户消息开头会带一段 markdown：
 *
 * ```
 * ## Parent
 * [标题](/sessions/<父会话 uuid>)
 * ```
 *
 * 标题随时可改，**一切以 UUID 为准**；块被手动删掉就按根会话处理，不猜。
 * 这里只做只读解析，不改写消息、不写回服务端。
 */
internal data class ParentStamp(
    val sessionId: String,
    val title: String,
)

private val headingLine = Regex("""^\s*#{1,6}\s*Parent\s*$""", RegexOption.IGNORE_CASE)
private val parentLink = Regex("""\[([^\]]*)]\(/sessions/([^)\s]+)\)""")

private fun parentLinkLine(text: String): Pair<Int, MatchResult>? {
    val lines = text.lines()
    var i = lines.indexOfFirst { it.isNotBlank() }
    if (i < 0 || !headingLine.matches(lines[i])) return null
    i++
    while (i < lines.size && lines[i].isBlank()) i++
    if (i >= lines.size) return null
    val match = parentLink.find(lines[i]) ?: return null
    return i to match
}

/** 首块 Parent 头；没有则 null。 */
internal fun parseParentStamp(text: String): ParentStamp? {
    val (_, match) = parentLinkLine(text) ?: return null
    val id = match.groupValues[2].trim()
    if (id.isEmpty()) return null
    return ParentStamp(sessionId = id, title = match.groupValues[1].trim())
}

/** Parent 头之后的正文；没有 Parent 头时原样返回。 */
internal fun stripParentStamp(text: String): String {
    val (linkLine, _) = parentLinkLine(text) ?: return text
    return text.lines().drop(linkLine + 1).joinToString("\n").trimStart('\n')
}

/**
 * 内部会话链接 → sessionId。只认**站内相对路径** `/sessions/<id>`；
 * 绝对 URL 一律当外链（哪怕路径长得一样）——否则任何网站都能伪造一条
 * `/sessions/x` 链接把用户带去别的会话。
 */
internal fun internalSessionId(url: String): String? {
    val prefix = "/sessions/"
    if (!url.startsWith(prefix)) return null
    val id = url.removePrefix(prefix).trim().trimEnd('/')
    if (id.isEmpty() || id.contains('/') || id.contains('?') || id.contains('#')) return null
    return id
}
