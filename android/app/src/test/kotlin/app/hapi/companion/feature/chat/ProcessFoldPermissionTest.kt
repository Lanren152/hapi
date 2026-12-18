package app.hapi.companion.feature.chat

import app.hapi.protocol.chat.AgentReasoningBlock
import app.hapi.protocol.chat.AgentTextBlock
import app.hapi.protocol.chat.ChatToolCall
import app.hapi.protocol.chat.ToolCallBlock
import app.hapi.protocol.chat.ToolPermission
import app.hapi.protocol.chat.VisibleChatBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * V4 一级聊天流净化不得隐藏需要用户交互的工具卡：
 * 待批准权限卡、AskUserQuestion / request_user_input、子代理 / 计划 / 里程碑工具
 * 必须留在一级流中，普通已完成工具则迁入过程页。
 */
class ProcessFoldPermissionTest {

    private fun reasoning(id: String, at: Long = 1000) = AgentReasoningBlock(
        id = id, localId = null, createdAt = at, invokedAt = null, text = "思考 $id", meta = null,
    )

    private fun agentText(id: String, at: Long = 1000) = AgentTextBlock(
        id = id, localId = null, createdAt = at, invokedAt = null, text = "正文 $id", meta = null,
    )

    private fun tool(
        id: String,
        name: String = "Read",
        state: String = "completed",
        permission: ToolPermission? = null,
        at: Long = 1000,
    ) = ToolCallBlock(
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
            permission = permission,
        ),
        children = emptyList(),
        meta = null,
    )

    private fun pieces(blocks: List<VisibleChatBlock>): List<TurnPieceItem> =
        groupTranscriptItems(blocks).filterIsInstance<TurnPieceItem>()

    @Test
    fun `pending permission tool stays visible in level 1`() {
        val pending = tool(
            "t1",
            name = "Bash",
            state = "pending",
            permission = ToolPermission(id = "p1", status = "pending", presence = setOf("id", "status")),
        )
        val items = pieces(listOf(reasoning("r1"), pending, reasoning("r2"), agentText("a1")))

        assertNotNull("待批准的工具必须留在一级流", items.firstOrNull { it.block === pending })
        assertEquals(listOf("t1", "a1"), items.map { it.block.stableId })
        assertEquals("待批准工具不计入过程步数，只计两侧思考", 2, items.last().processStepCount)
    }

    @Test
    fun `ask user question tool stays visible in level 1`() {
        val ask = tool("t2", name = "AskUserQuestion")
        val items = pieces(listOf(reasoning("r1"), ask, reasoning("r2"), agentText("a1")))

        assertNotNull(items.firstOrNull { it.block === ask })
        assertEquals(2, items.last().processStepCount)
    }

    @Test
    fun `request user input tool stays visible in level 1`() {
        val ask = tool("t3", name = "request_user_input")
        val items = pieces(listOf(reasoning("r1"), ask, agentText("a1")))

        assertNotNull(items.firstOrNull { it.block === ask })
        assertEquals(1, items.last().processStepCount)
    }

    @Test
    fun `subagent tool stays visible in level 1`() {
        val sub = tool("t4", name = "Task")
        val items = pieces(listOf(reasoning("r1"), sub, agentText("a1")))

        assertNotNull(items.firstOrNull { it.block === sub })
        assertEquals(1, items.last().processStepCount)
    }

    @Test
    fun `ordinary completed tool is hidden from level 1`() {
        val read = tool("t5", name = "Read")
        val items = pieces(listOf(reasoning("r1"), read, agentText("a1")))

        assertTrue(items.none { it.block === read })
        assertEquals(2, items.last().processStepCount)
    }

    @Test
    fun `approved permission tool is hidden from level 1`() {
        val approved = tool(
            "t6",
            name = "Bash",
            permission = ToolPermission(id = "p6", status = "approved", presence = setOf("id", "status")),
        )
        val items = pieces(listOf(reasoning("r1"), approved, agentText("a1")))

        assertTrue(items.none { it.block === approved })
        assertEquals(2, items.last().processStepCount)
    }
}
