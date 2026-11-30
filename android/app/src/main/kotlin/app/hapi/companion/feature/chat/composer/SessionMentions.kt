package app.hapi.companion.feature.chat.composer

import app.hapi.companion.feature.sessions.SessionListViewModel
import app.hapi.companion.feature.sessions.sessionMentionMarkdown
import app.hapi.protocol.wire.SessionSummary
import java.util.Locale

/** The active `@token` under the caret. [start] includes the `@`, [end] is the caret. */
data class SessionMentionQuery(
    val start: Int,
    val end: Int,
    val query: String,
)

/** One row in the composer `@` dropdown. */
data class SessionMentionUi(
    val id: String,
    val title: String,
    val subtitle: String?,
    val active: Boolean,
)

/**
 * 输入框里的 `@` 提及（2026-11-10，对齐 web 的 `@` 自动补全）。
 *
 * 与 `/` 命令不同，`@` 可以出现在正文中间；只认光标前最后一个空白之后、
 * 以 `@` 开头的那一段。邮箱里的 `@` 前是 ASCII 字母/数字，直接放过，
 * 中文紧贴着 `@` 仍按提及处理。
 */
object SessionMentions {
    fun queryOf(text: String, caret: Int): SessionMentionQuery? {
        val end = caret.coerceIn(0, text.length)
        val at = text.lastIndexOf('@', end - 1)
        if (at < 0) return null
        if (text.substring(at + 1, end).any { it.isWhitespace() }) return null
        if (at > 0) {
            val previous = text[at - 1]
            if (previous in 'a'..'z' || previous in 'A'..'Z' || previous in '0'..'9') return null
        }
        return SessionMentionQuery(start = at, end = end, query = text.substring(at + 1, end))
    }

    fun suggestions(
        sessions: List<SessionSummary>,
        query: String,
        excludeId: String?,
        limit: Int = 20,
    ): List<SessionMentionUi> {
        val needle = query.trim().lowercase(Locale.ROOT)
        data class Candidate(
            val ui: SessionMentionUi,
            val active: Boolean,
            val score: Int,
            val updatedAt: Long,
        )
        return sessions.asSequence()
            .filter { it.id != excludeId }
            .filter { it.metadata?.lifecycleState != "archived" }
            .mapNotNull { summary ->
                val title = SessionListViewModel.sessionTitle(summary)
                val project = SessionListViewModel.projectLabel(summary)
                val path = summary.metadata?.path.orEmpty()
                val score = when {
                    needle.isEmpty() -> 0
                    title.lowercase(Locale.ROOT) == needle -> 500
                    title.lowercase(Locale.ROOT).startsWith(needle) -> 400
                    title.lowercase(Locale.ROOT).contains(needle) -> 300
                    summary.id.take(8).lowercase(Locale.ROOT).startsWith(needle) -> 200
                    summary.id.lowercase(Locale.ROOT).contains(needle) -> 100
                    project?.lowercase(Locale.ROOT)?.contains(needle) == true -> 80
                    path.lowercase(Locale.ROOT).contains(needle) -> 60
                    else -> return@mapNotNull null
                }
                Candidate(
                    ui = SessionMentionUi(
                        id = summary.id,
                        title = title,
                        subtitle = project ?: summary.id.take(8),
                        active = summary.active,
                    ),
                    active = summary.active,
                    score = score,
                    updatedAt = summary.updatedAt,
                )
            }
            .sortedWith(
                compareByDescending<Candidate> { it.active }
                    .thenByDescending { it.score }
                    .thenByDescending { it.updatedAt },
            )
            .take(limit)
            .map { it.ui }
            .toList()
    }

    /**
     * Replace the active `@token` with `[title](/sessions/<id>)`, adding one
     * trailing space when the next character is not already whitespace.
     * Returns the new text and caret, or null when no active mention exists.
     */
    fun insertMention(
        text: String,
        caret: Int,
        title: String,
        sessionId: String,
    ): Pair<String, Int>? {
        val active = queryOf(text, caret) ?: return null
        val reference = sessionMentionMarkdown(title, sessionId)
        val after = text.substring(active.end)
        val needsSpace = after.isEmpty() || !after.first().isWhitespace()
        val inserted = reference + if (needsSpace) " " else ""
        val next = text.substring(0, active.start) + inserted + after
        return next to (active.start + inserted.length)
    }
}
