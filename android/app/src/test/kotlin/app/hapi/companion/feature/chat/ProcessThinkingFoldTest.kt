package app.hapi.companion.feature.chat

import app.hapi.protocol.chat.AgentReasoningBlock
import app.hapi.protocol.chat.AgentTextBlock
import app.hapi.protocol.chat.ChatToolCall
import app.hapi.protocol.chat.CliOutputBlock
import app.hapi.protocol.chat.ToolCallBlock
import app.hapi.protocol.chat.VisibleChatBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * V4 一级聊天流净化契约：
 *
 * 思考、普通工具调用、工具组与终端输出不再占一级流正文行，而是迁入二/三级过程页，
 * 并在回合尾行记录 `processStepCount`；纯过程运行中回合展示轻量跳动三点等待态，
 * 纯过程已结束回合仅保留尾行入口。
 */
class ProcessThinkingFoldTest {

    private fun reasoning(id: String, text: String = "思考 $id", at: Long = 1000) = AgentReasoningBlock(
        id = id, localId = null, createdAt = at, invokedAt = null, text = text, meta = null,
    )

    private fun text(id: String, text: String = "正文 $id", at: Long = 1000) = AgentTextBlock(
        id = id, localId = null, createdAt = at, invokedAt = null, text = text, meta = null,
    )

    private fun tool(id: String, name: String = "Read", state: String = "completed", at: Long = 1000) =
        ToolCallBlock(
            id = id,
            localId = null,
            createdAt = at,
            invokedAt = null,
            tool = ChatToolCall(
                id = id,
                name = name,
                state = state,
                input = null,
                createdAt = at,
                completedAt = at.toDouble(),
                description = null,
                permission = null,
            ),
            children = emptyList(),
            meta = null,
        )

    private fun cli(id: String, text: String = "输出 $id", source: String = "assistant", at: Long = 1000) =
        CliOutputBlock(
            id = id,
            localId = null,
            createdAt = at,
            invokedAt = null,
            text = text,
            source = source,
            meta = null,
        )

    private fun pieces(
        blocks: List<VisibleChatBlock>,
        thinking: Boolean = false,
    ): List<TurnPieceItem> = groupTranscriptItems(
        blocks,
        thinking = thinking,
    ).filterIsInstance<TurnPieceItem>()

    @Test
    fun `process blocks are hidden from level 1 and counted on tail`() {
        val blocks = listOf(reasoning("r1"), tool("t1"), cli("c1"), text("a1"))
        val items = pieces(blocks)

        assertEquals(1, items.size)
        val item = items.single()
        assertEquals("a1", item.block.stableId)
        assertEquals(3, item.processStepCount)
        assertTrue(item.showTail)
        assertFalse(item.waitingDots)
        assertFalse(item.processOnly)
    }

    @Test
    fun `running process-only tail turn emits waiting dots`() {
        val blocks = listOf(reasoning("r1"), tool("t1"))
        val items = pieces(blocks, thinking = true)

        assertEquals(1, items.size)
        val item = items.single()
        assertTrue(item.waitingDots)
        assertFalse(item.showTail)
        assertEquals(2, item.processStepCount)
    }

    @Test
    fun `finished process-only turn emits process-only tail entry`() {
        val blocks = listOf(reasoning("r1"), tool("t1"))
        val items = pieces(blocks, thinking = false)

        assertEquals(1, items.size)
        val item = items.single()
        assertTrue(item.processOnly)
        assertTrue(item.showTail)
        assertFalse(item.waitingDots)
        assertEquals(2, item.processStepCount)
    }

    @Test
    fun `interactive question card stays in level 1 and pins below trailing text`() {
        val blocks = listOf(
            reasoning("r1"),
            tool("t1"),
            tool("ask", name = "AskUserQuestion"),
            reasoning("r2"),
            tool("t2"),
            text("body"),
        )
        val items = pieces(blocks)

        assertEquals(listOf("body", "ask"), items.map { it.block.stableId })
        assertEquals(4, items.last().processStepCount)
        assertEquals(items.size, items.map { it.id }.distinct().size)
    }
}
