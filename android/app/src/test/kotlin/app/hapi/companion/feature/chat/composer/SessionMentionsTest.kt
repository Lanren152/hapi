package app.hapi.companion.feature.chat.composer

import app.hapi.companion.feature.sessions.sessionMentionMarkdown
import app.hapi.companion.feature.sessions.sessionReferenceText
import app.hapi.protocol.wire.SessionSummary
import app.hapi.protocol.wire.SessionSummaryMetadata
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SessionMentionsTest {

    private fun session(
        id: String,
        title: String,
        active: Boolean = false,
        updatedAt: Long = 1_000,
        archived: Boolean = false,
    ) = SessionSummary(
        id = id,
        active = active,
        updatedAt = updatedAt,
        metadata = SessionSummaryMetadata(
            name = title,
            path = "/work/$title",
            lifecycleState = if (archived) "archived" else null,
        ),
    )

    @Test
    fun `queryOf detects an at token anywhere before the caret`() {
        assertEquals(
            SessionMentionQuery(start = 4, end = 8, query = "foo"),
            SessionMentions.queryOf("hey @foo", 8),
        )
        assertEquals(
            SessionMentionQuery(start = 0, end = 1, query = ""),
            SessionMentions.queryOf("@", 1),
        )
        // Chinese text directly before @ still opens the picker.
        assertEquals(
            SessionMentionQuery(start = 2, end = 5, query = "ab"),
            SessionMentions.queryOf("请看@ab", 5),
        )
    }

    @Test
    fun `queryOf rejects email-like prefixes and closed tokens`() {
        assertNull(SessionMentions.queryOf("mail me@example.com", 8))
        assertNull(SessionMentions.queryOf("@foo bar", 8))
        assertNull(SessionMentions.queryOf("plain text", 5))
    }

    @Test
    fun `insertMention replaces the token and keeps the following text`() {
        val (text, caret) = SessionMentions.insertMention(
            text = "please see @foo now",
            caret = 15,
            title = "Build log",
            sessionId = "abc-123",
        )!!
        assertEquals("please see [Build log](/sessions/abc-123) now", text)
        assertEquals("please see [Build log](/sessions/abc-123)".length, caret)
    }

    @Test
    fun `insertMention adds one trailing space at the end`() {
        val (text, caret) = SessionMentions.insertMention(
            text = "@",
            caret = 1,
            title = "A",
            sessionId = "id",
        )!!
        assertEquals("[A](/sessions/id) ", text)
        assertEquals(text.length, caret)
    }

    @Test
    fun `suggestions exclude the current and archived sessions and lead with active`() {
        val rows = listOf(
            session("old", "Old notes", active = false, updatedAt = 9_000),
            session("active", "Active task", active = true, updatedAt = 1_000),
            session("current", "Current", active = true, updatedAt = 10_000),
            session("archived", "Archived", updatedAt = 11_000, archived = true),
        )
        val result = SessionMentions.suggestions(rows, "", excludeId = "current")
        assertEquals(listOf("active", "old"), result.map { it.id })
        assertTrue(result.first().active)
    }

    @Test
    fun `suggestions rank title matches before id matches`() {
        val rows = listOf(
            session("aaaaaaaa-title", "Unrelated", updatedAt = 9_000),
            session("bbbbbbbb", "Deploy notes", updatedAt = 1_000),
        )
        val result = SessionMentions.suggestions(rows, "deploy", excludeId = null)
        assertEquals("bbbbbbbb", result.first().id)
    }

    @Test
    fun `reference helpers escape markdown and include the steer suffix`() {
        assertEquals(
            "[A \\[b\\]](/sessions/abc)",
            sessionMentionMarkdown("A [b]", "abc"),
        )
        val copy = sessionReferenceText("A [b]", "abc")
        assertTrue(copy.startsWith("See session \"A [b]\" (/sessions/abc) for context."))
        assertTrue(copy.contains("inspect_peer"))
    }
}
