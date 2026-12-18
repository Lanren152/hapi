package app.hapi.companion.feature.chat

import app.hapi.protocol.chat.AgentReasoningBlock
import app.hapi.protocol.chat.AgentTextBlock
import app.hapi.protocol.chat.ChatToolCall
import app.hapi.protocol.chat.ToolCallBlock
import app.hapi.protocol.chat.ToolPermission
import app.hapi.protocol.chat.VisibleChatBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 过程折叠不得吞掉**需要用户动手**的工具卡（2026-12-14，电脑端窗口报同款病根）。
 *
 * 折叠行把思考/工具收成一行，但批准按钮和提问选项长在工具卡内部：待批准的
 * 权限卡、AskUserQuestion / request_user_input、子代理/计划/里程碑工具一旦被
 * 折进去，按钮就跟着消失，用户找不到入口、整个回合卡死。
 *
 * 判定复用工具组那套 `isEligibleForToolGrouping`（`core/protocol/.../ToolGroups.kt`），
 * 网页端同款修法（`web/src/chat/toolGroups.ts`）。这组测试把口径钉住：
 * 交互类工具必须作为独立一行留在折叠行外面，普通工具照常折叠。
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

    private fun foldOf(items: List<TurnPieceItem>): TurnPieceItem? =
        items.firstOrNull { it.processFold != null }

    @Test
    fun `pending permission tool stays outside the fold`() {
        val pending = tool(
            "t1",
            name = "Bash",
            state = "pending",
            permission = ToolPermission(id = "p1", status = "pending", presence = setOf("id", "status")),
        )
        val items = pieces(listOf(reasoning("r1"), pending, reasoning("r2"), agentText("a1")))

        val standalone = items.firstOrNull { it.block === pending }
        assertNotNull("待批准的工具必须单独成行，不能被折进过程行", standalone)
        assertNull("独立那一行不该再挂折叠载荷", standalone!!.processFold)

        val folds = items.filter { it.processFold != null }
        assertEquals("待批准卡两侧的思考按时间各折一行", 2, folds.size)
        assertTrue(folds.all { it.processFold!!.thinking == 1 })
        assertTrue("待批准的工具不计入折叠行", folds.all { it.processFold!!.tools == 0 })
        val pendingIndex = items.indexOfFirst { it.block === pending }
        assertTrue(folds[0] === items[pendingIndex - 1])
        assertTrue(folds[1] === items[pendingIndex + 1])
    }

    @Test
    fun `ask user question tool stays outside the fold`() {
        val ask = tool("t2", name = "AskUserQuestion")
        val items = pieces(listOf(reasoning("r1"), ask, reasoning("r2"), agentText("a1")))

        assertNotNull("提问卡带选项按钮，必须留在折叠行外面", items.firstOrNull { it.block === ask })
        assertEquals(0, foldOf(items)!!.processFold!!.tools)
    }

    @Test
    fun `request user input tool stays outside the fold`() {
        val ask = tool("t3", name = "request_user_input")
        val items = pieces(listOf(reasoning("r1"), ask, agentText("a1")))

        assertNotNull(items.firstOrNull { it.block === ask })
        assertEquals(0, foldOf(items)!!.processFold!!.tools)
    }

    @Test
    fun `subagent tool stays outside the fold`() {
        val sub = tool("t4", name = "Task")
        val items = pieces(listOf(reasoning("r1"), sub, agentText("a1")))

        assertNotNull(items.firstOrNull { it.block === sub })
        assertEquals(0, foldOf(items)!!.processFold!!.tools)
    }

    @Test
    fun `ordinary completed tool is folded`() {
        val read = tool("t5", name = "Read")
        val items = pieces(listOf(reasoning("r1"), read, agentText("a1")))

        assertTrue(
            "普通工具应被折进过程行，不再单独占一行",
            items.none { it.block === read && it.processFold == null },
        )
        assertEquals(1, foldOf(items)!!.processFold!!.tools)
    }

    @Test
    fun `approved permission tool is folded`() {
        val approved = tool(
            "t6",
            name = "Bash",
            permission = ToolPermission(id = "p6", status = "approved", presence = setOf("id", "status")),
        )
        val items = pieces(listOf(reasoning("r1"), approved, agentText("a1")))

        assertTrue(items.none { it.block === approved && it.processFold == null })
        assertEquals(1, foldOf(items)!!.processFold!!.tools)
    }
}
