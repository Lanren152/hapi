package app.hapi.companion.feature.chat.blocks

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OrchestratorNoticeParserTest {

    @Test
    fun `parses turn complete notice`() {
        val text = """
            [子会话完成] 「林逸」(child-1) 完成了一轮工作。
            摘要：已经完成任务 A，并生成了报告。
            用 inspect_peer / ping_peer 继续调度。
        """.trimIndent()
        val notice = parseOrchestratorNotice(text)
        assertEquals(OrchestratorNoticeKind.COMPLETE, notice.kind)
        assertEquals("林逸", notice.childName)
        assertEquals("child-1", notice.childId)
        assertEquals("[子会话完成] 「林逸」(child-1) 完成了一轮工作。", notice.firstLine)
        assertEquals("已经完成任务 A，并生成了报告。", notice.summaryPreview)
        assertEquals("已经完成任务 A，并生成了报告。", notice.summaryBody)
        assertNull(notice.statusDetail)
        assertTrue(notice.actionable)
    }

    @Test
    fun `parses waiting approval notice`() {
        val text = """
            [子会话等待授权] 「林逸」(child-1) 正在等你决定：Bash。
            requestId：req-7。请在子会话里批准/拒绝，或把决定告诉用户。
            用 inspect_peer 查看上下文。
        """.trimIndent()
        val notice = parseOrchestratorNotice(text)
        assertEquals(OrchestratorNoticeKind.WAITING_APPROVAL, notice.kind)
        assertEquals("林逸", notice.childName)
        assertEquals("req-7。请在子会话里批准/拒绝，或把决定告诉用户。", notice.summaryPreview)
        assertEquals("req-7", notice.requestId)
        assertEquals("Bash", notice.toolName)
        assertTrue(notice.actionable)
    }

    @Test
    fun `parses ended notice without summary`() {
        val text = "[子会话结束] 「林逸」(child-1) 已退出（用户结束）。\n用 list_peers / inspect_peer 确认状态后继续调度。"
        val notice = parseOrchestratorNotice(text)
        assertEquals(OrchestratorNoticeKind.ENDED, notice.kind)
        assertEquals("child-1", notice.childId)
        assertNull(notice.summaryPreview)
        assertEquals("用户结束", notice.statusDetail)
        assertTrue(notice.actionable)
    }

    @Test
    fun `unknown and malformed notices fall back`() {
        val unknown = parseOrchestratorNotice("普通通知\n第二行")
        assertEquals(OrchestratorNoticeKind.UNKNOWN, unknown.kind)
        assertEquals("普通通知", unknown.firstLine)
        assertNull(unknown.childName)
        assertNull(unknown.childId)
        assertNull(unknown.summaryPreview)
        assertFalse(unknown.actionable)

        val malformed = parseOrchestratorNotice("[子会话完成] 没有名字和 ID。\n摘要：x")
        assertEquals(OrchestratorNoticeKind.UNKNOWN, malformed.kind)
    }

    @Test
    fun `summary preview is collapsed and truncated but raw text stays intact`() {
        val longSummary = "a".repeat(ORCHESTRATOR_SUMMARY_PREVIEW_CHARS + 20)
        val text = "[子会话完成] 「林逸」(child-1) 完成了一轮工作。\n摘要：$longSummary\n调度"
        val notice = parseOrchestratorNotice(text)
        assertEquals(ORCHESTRATOR_SUMMARY_PREVIEW_CHARS + 1, notice.summaryPreview?.length)
        assertTrue(notice.summaryPreview?.endsWith("…") == true)
        assertTrue(text.contains(longSummary))
    }
}
