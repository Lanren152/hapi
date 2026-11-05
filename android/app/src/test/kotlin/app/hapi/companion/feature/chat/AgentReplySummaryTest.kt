package app.hapi.companion.feature.chat

import app.hapi.companion.feature.chat.blocks.previewToolCall
import app.hapi.protocol.chat.AgentReasoningBlock
import app.hapi.protocol.chat.UserTextBlock
import kotlin.test.Test
import kotlin.test.assertEquals

class AgentReplySummaryTest {
    @Test
    fun `summary counts reasoning segments and distinct tools by contiguous batches`() {
        val first = previewToolCall("tool-1", "Read")
        val duplicate = previewToolCall("tool-1", "Read")
        val second = previewToolCall("tool-2", "Bash")
        val reasoning = AgentReasoningBlock(
            id = "reasoning-1", localId = null, createdAt = 1, invokedAt = null,
            text = "thinking", meta = null,
        )
        val blocks = listOf(
            reasoning,
            first,
            duplicate,
            second,
            UserTextBlock("user", null, 4, null, "next", null, null, null, null),
        )

        val summary = buildAgentReplySummaries(blocks).getValue("reasoning-1")
        assertEquals(1, summary.thinkingSegments)
        assertEquals(1, summary.toolBatches)
        assertEquals(2, summary.toolTotal)
    }
}
