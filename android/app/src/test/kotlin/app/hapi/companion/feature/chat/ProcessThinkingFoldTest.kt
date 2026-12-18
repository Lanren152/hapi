package app.hapi.companion.feature.chat

import app.hapi.protocol.chat.AgentReasoningBlock
import app.hapi.protocol.chat.AgentTextBlock
import app.hapi.protocol.chat.ChatToolCall
import app.hapi.protocol.chat.CliOutputBlock
import app.hapi.protocol.chat.ToolCallBlock
import app.hapi.protocol.chat.VisibleChatBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 过程两档折叠（2026-12-15）：
 *
 * 第一层固定收起：一回合的过程块收成一行「过程」，正文照常在外面；即使还在跑也默认收起。
 * 第二层点开过程行后：顶部先给「思考 N 次」+「查看思考」头行（有思考才给），
 * 工具行与终端行按原顺序列在下面；点「查看思考」后思考正文按原时间顺序铺到头行下面，
 * 工具行保持原位。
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
        expandedGroups: Set<String> = emptySet(),
        revealedThinking: Set<String> = emptySet(),
        thinking: Boolean = false,
    ): List<TurnPieceItem> = groupTranscriptItems(
        blocks,
        expandedGroups = expandedGroups,
        revealedThinking = revealedThinking,
        thinking = thinking,
    ).filterIsInstance<TurnPieceItem>()

    @Test
    fun `process is collapsed to one row by default`() {
        val blocks = listOf(reasoning("r1"), tool("t1"), cli("c1"), text("a1"))
        val items = pieces(blocks)

        assertEquals(2, items.size)
        val fold = items.first()
        assertEquals(
            ProcessFoldEntry(id = "process:r1", thinking = 1, tools = 1, terminal = 1),
            fold.processFold,
        )
        assertNull(fold.thinkingHeader)
        assertFalse(fold.revealedThinking)
        assertEquals("a1", items[1].block.stableId)
        assertNull(items[1].processFold)
    }

    @Test
    fun `expanded process puts thinking header before tool and terminal rows`() {
        val blocks = listOf(reasoning("r1"), tool("t1"), cli("c1"), text("a1"))
        val items = pieces(blocks, expandedGroups = setOf("process:r1"))

        assertEquals(5, items.size)
        assertEquals("process:r1", items[0].processFold?.id)
        val header = items[1]
        assertEquals(ThinkingHeaderEntry(foldId = "process:r1", count = 1), header.thinkingHeader)
        assertEquals("process:r1#thinking", header.id)
        assertFalse(header.revealedThinking)
        assertEquals(listOf("t1", "c1", "a1"), items.drop(2).map { it.block.stableId })
        assertEquals("全部行 key 必须唯一", items.size, items.map { it.id }.distinct().size)
    }

    @Test
    fun `showing thinking reveals reasoning rows in original order before tools`() {
        val blocks = listOf(
            reasoning("r1", "第一段思考"),
            tool("t1"),
            reasoning("r2", "第二段思考"),
            cli("c1"),
            tool("t2"),
            text("a1"),
        )
        val foldId = "process:r1"
        val items = pieces(
            blocks,
            expandedGroups = setOf(foldId),
            revealedThinking = setOf(foldId),
        )

        assertEquals(8, items.size)
        val afterFold = items.drop(1)
        assertEquals(ThinkingHeaderEntry(foldId, 2), afterFold[0].thinkingHeader)
        assertEquals(listOf("r1", "r2"), afterFold.subList(1, 3).map { it.block.stableId })
        assertTrue(afterFold[1].revealedThinking)
        assertTrue(afterFold[2].revealedThinking)
        assertEquals("第一段思考", (afterFold[1].block as AgentReasoningBlock).text)
        assertEquals("第二段思考", (afterFold[2].block as AgentReasoningBlock).text)
        assertEquals(
            listOf("$foldId#thinking", "$foldId#thinking-r1", "$foldId#thinking-r2"),
            afterFold.take(3).map { it.id },
        )
        assertEquals(listOf("t1", "t2"), afterFold.subList(3, 5).map { it.block.stableId })
        assertFalse(afterFold[3].revealedThinking)
        assertFalse(afterFold[4].revealedThinking)
        assertEquals("c1", afterFold[5].block.stableId)
        assertEquals("a1", afterFold[6].block.stableId)
        assertEquals(items.size, items.map { it.id }.distinct().size)

        // 查看/收起思考只增减思考正文行，工具行与正文行的 key 不跟着片序号平移。
        val summary = pieces(blocks, expandedGroups = setOf(foldId))
        for (blockId in listOf("t1", "t2", "c1", "a1")) {
            assertEquals(
                summary.first { it.block.stableId == blockId }.id,
                items.first { it.block.stableId == blockId && !it.revealedThinking }.id,
            )
        }
    }

    @Test
    fun `no thinking header or reveal rows when fold has no reasoning`() {
        val blocks = listOf(tool("t1"), cli("c1"), text("a1"))
        val items = pieces(blocks, expandedGroups = setOf("process:t1"))

        assertEquals(listOf("t1", "c1", "a1"), items.drop(1).map { it.block.stableId })
        assertTrue(items.none { it.thinkingHeader != null || it.revealedThinking })
    }

    @Test
    fun `thinking-only fold shows header and revealed reasoning`() {
        val blocks = listOf(reasoning("r1"), reasoning("r2"), text("a1"))
        val foldId = "process:r1"

        val summaryOnly = pieces(blocks, expandedGroups = setOf(foldId))
        assertEquals(3, summaryOnly.size)
        assertEquals(ThinkingHeaderEntry(foldId, 2), summaryOnly[1].thinkingHeader)
        assertTrue(summaryOnly.none { it.revealedThinking })

        val revealed = pieces(
            blocks,
            expandedGroups = setOf(foldId),
            revealedThinking = setOf(foldId),
        )
        assertEquals(5, revealed.size)
        assertEquals(listOf("r1", "r2"), revealed.subList(2, 4).map { it.block.stableId })
        assertTrue(revealed[2].revealedThinking && revealed[3].revealedThinking)
        assertEquals("a1", revealed.last().block.stableId)
    }

    @Test
    fun `tail row lands on last visible row when turn ends in process`() {
        val blocks = listOf(reasoning("r1"), reasoning("r2"))
        val foldId = "process:r1"

        val collapsed = pieces(blocks)
        assertEquals(1, collapsed.size)
        assertTrue(collapsed.single().showTail)

        val expanded = pieces(blocks, expandedGroups = setOf(foldId))
        assertEquals(2, expanded.size)
        assertNotNull(expanded[1].thinkingHeader)
        assertTrue(expanded[1].showTail)
        assertFalse(expanded[0].showTail)

        val revealed = pieces(
            blocks,
            expandedGroups = setOf(foldId),
            revealedThinking = setOf(foldId),
        )
        assertEquals(4, revealed.size)
        assertTrue(revealed.last().revealedThinking)
        assertTrue(revealed.last().showTail)
        assertEquals(listOf(revealed.last().id), revealed.filter { it.showTail }.map { it.id })
    }

    @Test
    fun `revealed state has no effect while process fold is collapsed`() {
        val blocks = listOf(reasoning("r1"), tool("t1"), text("a1"))
        val items = pieces(blocks, revealedThinking = setOf("process:r1"))

        assertEquals(2, items.size)
        assertNotNull(items[0].processFold)
        assertNull(items[0].thinkingHeader)
        assertTrue(items.none { it.revealedThinking || it.thinkingHeader != null })
    }

    @Test
    fun `running flag stays on process row when expanded`() {
        val blocks = listOf(reasoning("r1"), tool("t1"))
        val items = pieces(blocks, expandedGroups = setOf("process:r1"), thinking = true)

        assertTrue(items.first().processFold?.running == true)
        assertTrue(items.drop(1).none { it.processFold != null })
    }

    @Test
    fun `chatter and process folds keep chronological order around intermediate text`() {
        val blocks = listOf(reasoning("r1"), text("chatter"), tool("t1"), text("body"))
        val items = pieces(blocks)

        assertEquals(4, items.size)
        assertEquals("process:r1", items[0].processFold?.id)
        assertEquals(1, items[0].processFold?.thinking)
        assertTrue(items[1].chatter)
        assertEquals("chatter", items[1].block.stableId)
        assertEquals("process:t1", items[2].processFold?.id)
        assertEquals(1, items[2].processFold?.tools)
        assertEquals("body", items[3].block.stableId)
        assertFalse(items[3].chatter)
    }

    @Test
    fun `interactive question card keeps process folds above and below it in time order`() {
        val blocks = listOf(
            reasoning("r1"),
            tool("t1"),
            tool("ask", name = "AskUserQuestion"),
            reasoning("r2"),
            tool("t2"),
            text("body"),
        )
        val items = pieces(blocks)

        assertEquals(4, items.size)
        assertEquals("process:r1", items[0].processFold?.id)
        assertEquals(1, items[0].processFold?.thinking)
        assertEquals(1, items[0].processFold?.tools)
        assertEquals("ask", items[1].block.stableId)
        assertNull("提问卡带选项按钮，必须原地独立成行", items[1].processFold)
        assertEquals("process:r2", items[2].processFold?.id)
        assertEquals(1, items[2].processFold?.thinking)
        assertEquals(1, items[2].processFold?.tools)
        assertEquals("body", items[3].block.stableId)
        assertEquals("多段折叠行键不得重复", items.size, items.map { it.id }.distinct().size)
    }

    @Test
    fun `expanded process children carry their fold owner id`() {
        val blocks = listOf(reasoning("r1"), tool("t1"), cli("c1"), text("body"))
        val foldId = "process:r1"

        val collapsed = pieces(blocks)
        assertNull(collapsed.first().foldOwnerId)
        assertEquals(1, collapsed.count { it.processFold?.id == foldId })

        val expanded = pieces(blocks, expandedGroups = setOf(foldId))
        val foldRow = expanded.first()
        assertNotNull(foldRow.processFold)
        assertNull(foldRow.foldOwnerId)
        val children = expanded.drop(1).filter { it.block.stableId != "body" }
        assertEquals(3, children.size)
        assertTrue(children.all { it.foldOwnerId == foldId })
        val body = expanded.single { it.block.stableId == "body" }
        assertNull(body.foldOwnerId)
    }
}
