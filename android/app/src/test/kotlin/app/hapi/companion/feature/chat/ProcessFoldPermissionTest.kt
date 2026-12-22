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
        assertEquals(listOf("a1", "t1"), items.map { it.block.stableId })
        assertEquals("待批准工具不计入过程步数，只计两侧思考", 2, items.last().processStepCount)
    }

    @Test
    fun `ask user question tool stays visible and pins below trailing prose`() {
        val ask = tool("t2", name = "AskUserQuestion")
        val items = pieces(listOf(reasoning("r1"), ask, reasoning("r2"), agentText("a1")))

        assertNotNull(items.firstOrNull { it.block === ask })
        assertEquals(listOf("a1", "t2"), items.map { it.block.stableId })
        assertEquals(2, items.last().processStepCount)
    }

    @Test
    fun `request user input tool stays visible and pins below trailing prose`() {
        val ask = tool("t3", name = "request_user_input")
        val items = pieces(listOf(reasoning("r1"), ask, agentText("a1")))

        assertNotNull(items.firstOrNull { it.block === ask })
        assertEquals(listOf("a1", "t3"), items.map { it.block.stableId })
        assertEquals(1, items.last().processStepCount)
    }

    @Test
    fun `codex permission tool pins below trailing prose`() {
        val perm = tool("t7", name = "CodexPermission")
        val items = pieces(listOf(reasoning("r1"), perm, agentText("a1")))

        assertEquals(listOf("a1", "t7"), items.map { it.block.stableId })
        assertEquals(1, items.last().processStepCount)
    }

    @Test
    fun `rich choice fence pins below trailing prose when markdown cache is warm`() {
        val choiceMarkdown = """
            ```hapi-block
            {"v":1,"type":"choice","question":"继续哪一步？","options":[{"label":"方案A","message":"A"},{"label":"方案B","message":"B"}],"freeText":true}
            ```

            这是正文说明。
        """.trimIndent()
        val cache = app.hapi.companion.ui.markdown.MarkdownRenderCache()
        cache.prepare(setOf(choiceMarkdown))
        val block = AgentTextBlock(
            id = "c1",
            localId = null,
            createdAt = 1000,
            invokedAt = null,
            text = choiceMarkdown,
            meta = null,
        )
        val items = groupTranscriptItems(
            blocks = listOf(block),
            markdownCache = cache,
            markdownPieceCountForBlock = { _, text ->
                app.hapi.companion.ui.markdown.markdownPieceCountNonBlocking(text, cache)
            },
        ).filterIsInstance<TurnPieceItem>()

        assertEquals(listOf(1, 0), items.map { it.markdownPiece })
        assertEquals(false, items[0].showTail)
        assertEquals(true, items[1].showTail)
    }

    @Test
    fun `rich confirm and actions fences pin below trailing prose when cache is warm`() {
        val confirmMarkdown = """
            ```hapi-block
            {"v":1,"type":"confirm","question":"确认删除？","confirmLabel":"删除","confirmMessage":"delete"}
            ```

            ```hapi-block
            {"v":1,"type":"actions","actions":[{"label":"重试","message":"retry"}]}
            ```

            尾部说明文字。
        """.trimIndent()
        val cache = app.hapi.companion.ui.markdown.MarkdownRenderCache()
        cache.prepare(setOf(confirmMarkdown))
        val block = AgentTextBlock(
            id = "c2",
            localId = null,
            createdAt = 1000,
            invokedAt = null,
            text = confirmMarkdown,
            meta = null,
        )
        val items = groupTranscriptItems(
            blocks = listOf(block),
            markdownCache = cache,
            markdownPieceCountForBlock = { _, text ->
                app.hapi.companion.ui.markdown.markdownPieceCountNonBlocking(text, cache)
            },
        ).filterIsInstance<TurnPieceItem>()

        assertEquals(listOf(2, 0, 1), items.map { it.markdownPiece })
    }

    @Test
    fun `cold markdown cache keeps original order without blocking`() {
        val choiceMarkdown = """
            ```hapi-block
            {"type":"choice","question":"继续？","options":[{"label":"好","message":"ok"}]}
            ```

            正文。
        """.trimIndent()
        val cache = app.hapi.companion.ui.markdown.MarkdownRenderCache()
        val block = AgentTextBlock(
            id = "c3",
            localId = null,
            createdAt = 1000,
            invokedAt = null,
            text = choiceMarkdown,
            meta = null,
        )
        val items = groupTranscriptItems(
            blocks = listOf(block),
            markdownCache = cache,
            markdownPieceCountForBlock = { _, _ -> 2 },
        ).filterIsInstance<TurnPieceItem>()

        assertEquals(listOf(0, 1), items.map { it.markdownPiece })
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
