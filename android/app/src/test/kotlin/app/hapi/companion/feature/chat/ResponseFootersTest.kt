package app.hapi.companion.feature.chat

import app.hapi.protocol.chat.AgentReasoningBlock
import app.hapi.protocol.chat.AgentTextBlock
import app.hapi.protocol.chat.ChatToolCall
import app.hapi.protocol.chat.CliOutputBlock
import app.hapi.protocol.chat.CodexReview
import app.hapi.protocol.chat.CodexReviewBlock
import app.hapi.protocol.chat.CodexReviewFinding
import app.hapi.protocol.chat.ToolCallBlock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A7 的尾部动作行数据（2026-11-22，上游 662b4739）：复制正文只取正文、
 * assistant 终端输出和 Codex 评审；时间取整轮最近活动（工具完成晚于创建）。
 */
class ResponseFootersTest {

    private fun agentText(id: String, text: String, at: Long = 1000) = AgentTextBlock(
        id = id, localId = null, createdAt = at, invokedAt = null, text = text, meta = null,
    )

    private fun reasoning(id: String, text: String, at: Long = 1000) = AgentReasoningBlock(
        id = id, localId = null, createdAt = at, invokedAt = null, text = text, meta = null,
    )

    private fun cli(id: String, text: String, source: String, at: Long = 1000) = CliOutputBlock(
        id = id, localId = null, createdAt = at, invokedAt = null, text = text, source = source, meta = null,
    )

    private fun toolCall(id: String, at: Long, completedAt: Double?) = ToolCallBlock(
        id = id,
        localId = null,
        createdAt = at,
        invokedAt = null,
        tool = ChatToolCall(
            id = id,
            name = "Read",
            state = "completed",
            input = null,
            createdAt = at,
            completedAt = completedAt,
            description = null,
        ),
        children = emptyList(),
        meta = null,
    )

    private fun reviewBlock(id: String, at: Long = 1000) = CodexReviewBlock(
        id = id,
        localId = null,
        createdAt = at,
        invokedAt = null,
        review = CodexReview(
            findings = listOf(
                CodexReviewFinding(
                    title = "Unchecked null",
                    body = "The cursor may be null.",
                    priority = 1.0,
                    confidenceScore = 0.9,
                    filePath = "src/a.kt",
                    lineStart = 10.0,
                    lineEnd = 12.0,
                ),
            ),
            overallCorrectness = "patch is mostly correct",
            overallExplanation = "One finding.",
            overallConfidenceScore = 0.9,
        ),
        meta = null,
    )

    @Test
    fun `copy text keeps prose and assistant output, drops reasoning tools and user commands`() {
        val text = responseCopyText(
            listOf(
                agentText("a", "first"),
                reasoning("r", "thinking"),
                cli("c1", "$ ls", source = "user"),
                agentText("b", "second", at = 2000),
                toolCall("t", at = 3000, completedAt = 4000.0),
                cli("c2", "done", source = "assistant", at = 2500),
                reviewBlock("rev", at = 2600),
            ),
        )

        val parts = text.split("\n\n")
        assertEquals("first", parts[0])
        assertEquals("second", parts[1])
        assertEquals("done", parts[2])
        assertTrue(parts.drop(3).joinToString("\n\n").startsWith("Codex review"))
        assertTrue("thinking" !in text)
        assertTrue("$ ls" !in text)
    }

    @Test
    fun `copy text strips rich block json and markdown images`() {
        val gallery =
            """{"v":1,"type":"gallery","title":"现场照片","items":[{"url":"https://example.com/a.jpg","alt":"东侧入口","caption":"东侧入口，上午 9 点。"}]}"""
        val text = responseCopyText(
            listOf(
                agentText(
                    "a",
                    "先看：\n\n![截图](https://example.com/shot.png)\n\n```hapi-block\n$gallery\n```\n\n结论。",
                ),
            ),
        )
        assertEquals("先看：\n\n结论。", text)
        assertTrue("https://" !in text)
        assertTrue("东侧入口" !in text)
        assertTrue("hapi-block" !in text)
    }

    @Test
    fun `latest activity uses tool completion time`() {
        assertEquals(
            5000L,
            lastActivityAt(
                listOf(
                    agentText("a", "hi", at = 1000),
                    toolCall("t", at = 1200, completedAt = 5000.0),
                ),
            ),
        )
    }

    @Test
    fun `codex review text mirrors the web formatter`() {
        assertEquals(
            listOf(
                "Codex review",
                "Overall: patch is mostly correct",
                "",
                "One finding.",
                "",
                "Findings:",
                "- [P1] Unchecked null (src/a.kt:10-12)",
                "  The cursor may be null.",
            ),
            formatCodexReviewText(reviewBlock("rev").review).lines(),
        )
    }
}
