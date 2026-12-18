package app.hapi.companion.feature.chat

import app.hapi.companion.ui.components.AgentMascotState
import app.hapi.companion.ui.components.MascotToolKind
import app.hapi.companion.ui.components.mascotMorphScale
import app.hapi.protocol.chat.AgentReasoningBlock
import app.hapi.protocol.chat.AgentTextBlock
import app.hapi.protocol.chat.ChatToolCall
import app.hapi.protocol.chat.CliOutputBlock
import app.hapi.protocol.chat.ToolCallBlock
import app.hapi.protocol.chat.ToolGroupBlock
import app.hapi.protocol.chat.ToolGroupSummary
import app.hapi.protocol.chat.ToolPermission
import app.hapi.protocol.chat.UserTextBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * V4 过程投影、吉祥物 5 态判定与进入会话前 2 秒标题护窗单测。
 */
class TurnProcessProjectionTest {

    private fun user(id: String, text: String, at: Long = 1000) = UserTextBlock(
        id = id,
        localId = id,
        createdAt = at,
        invokedAt = null,
        text = text,
        attachments = null,
        status = null,
        originalText = null,
        meta = null,
    )

    private fun reasoning(id: String, text: String = "思考", at: Long = 1100) = AgentReasoningBlock(
        id = id, localId = null, createdAt = at, invokedAt = null, text = text, meta = null,
    )

    private fun agentText(id: String, text: String = "回复", at: Long = 1200) = AgentTextBlock(
        id = id, localId = null, createdAt = at, invokedAt = null, text = text, meta = null,
    )

    private fun tool(
        id: String,
        name: String = "Read",
        state: String = "completed",
        permission: ToolPermission? = null,
        at: Long = 1150,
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
            completedAt = if (state == "running") null else at.toDouble(),
            description = null,
            permission = permission,
        ),
        children = emptyList(),
        meta = null,
    )

    private fun cli(id: String, at: Long = 1180) = CliOutputBlock(
        id = id, localId = null, createdAt = at, invokedAt = null, text = "ok", source = "assistant", meta = null,
    )

    private fun toolGroup(id: String, tools: List<ToolCallBlock>): ToolGroupBlock = ToolGroupBlock(
        id = id,
        createdAt = tools.first().createdAt,
        invokedAt = null,
        firstToolId = tools.first().id,
        lastToolId = tools.last().id,
        tools = tools,
        defaultOpen = false,
        historyState = "complete",
        needsOlderHistory = false,
        activityTitle = "Explored ${tools.size} files",
        presentationMode = "default",
        summary = ToolGroupSummary(
            totalTools = tools.size,
            countsByKind = emptyMap(),
            fileTargets = emptyList(),
            commandTargets = emptyList(),
            searchTargets = emptyList(),
            urlTargets = emptyList(),
            otherTargets = emptyList(),
            errorCount = 0,
            runningCount = tools.count { it.tool.state == "running" },
            pendingCount = 0,
        ),
    )

    @Test
    fun `aggregates turns in reverse chronological order and counts tool groups`() {
        val group = toolGroup("grp1", listOf(tool("g1", "Read"), tool("g2", "Grep")))
        val blocks = listOf(
            user("u1", "第一轮提问", at = 1000),
            reasoning("r1", at = 1100),
            group,
            agentText("a1", at = 1200),
            user("u2", "第二轮提问", at = 2000),
            tool("t2", name = "Bash", state = "running", at = 2100),
            cli("c2", at = 2200),
        )

        val turns = buildTurnProcessSummaries(blocks, thinking = true)
        assertEquals(2, turns.size)
        // 最新一轮排在最前
        assertEquals("t2", turns[0].turnId)
        assertEquals(2, turns[0].turnNumber)
        assertEquals("第二轮提问", turns[0].promptPreview)
        assertTrue(turns[0].running)
        assertEquals(1, turns[0].toolCount)
        assertEquals(1, turns[0].terminalCount)
        assertEquals("Bash", turns[0].liveActivityLabel)

        assertEquals("r1", turns[1].turnId)
        assertEquals(1, turns[1].turnNumber)
        assertEquals("第一轮提问", turns[1].promptPreview)
        assertFalse(turns[1].running)
        assertEquals(1, turns[1].thinkingCount)
        assertEquals(2, turns[1].toolCount)
        assertEquals(3, turns[1].totalSteps)
    }

    @Test
    fun `findTurnIdForBlock resolves hidden reasoning tool and grouped tool`() {
        val group = toolGroup("grp1", listOf(tool("g1", "Read"), tool("g2", "Grep")))
        val turns = buildTurnProcessSummaries(
            listOf(user("u1", "q"), reasoning("r1"), group, agentText("a1")),
            thinking = false,
        )

        assertEquals("r1", findTurnIdForBlock(turns, "r1"))
        assertEquals("r1", findTurnIdForBlock(turns, "grp1"))
        assertEquals("r1", findTurnIdForBlock(turns, "g2"))
        assertNull(findTurnIdForBlock(turns, "unknown"))
    }

    @Test
    fun `mascot state prioritizes needs attention over running tool and thinking`() {
        val editBlocks = listOf(user("u1", "q"), tool("t1", name = "Edit", state = "running"))
        val pending = listOf(PendingApprovalUi(id = "p1", tool = "Bash", preview = "rm -rf", createdAt = 1000L))

        val attention = resolveMascotState(thinking = true, pendingApprovals = pending, visibleBlocks = editBlocks)
        assertEquals(AgentMascotState.NeedsAttention, attention.mascotState)
        assertEquals(1, attention.pendingCount)

        val working = resolveMascotState(thinking = true, pendingApprovals = emptyList(), visibleBlocks = editBlocks)
        assertEquals(AgentMascotState.Working(MascotToolKind.EditCommand), working.mascotState)
        assertEquals("Edit", working.liveActivityLabel)

        val readBlocks = listOf(user("u1", "q"), tool("t2", name = "Grep", state = "running"))
        val searching = resolveMascotState(thinking = true, pendingApprovals = emptyList(), visibleBlocks = readBlocks)
        assertEquals(AgentMascotState.Working(MascotToolKind.ReadSearch), searching.mascotState)

        val thinkingOnly = resolveMascotState(thinking = true, pendingApprovals = emptyList(), visibleBlocks = emptyList())
        assertEquals(AgentMascotState.Thinking, thinkingOnly.mascotState)

        val idle = resolveMascotState(thinking = false, pendingApprovals = emptyList(), visibleBlocks = emptyList())
        assertEquals(AgentMascotState.Idle, idle.mascotState)
    }

    @Test
    fun `first 2s title grace window forces session title over all active states`() {
        val attentionMascot = ChatMascotUiState(
            mascotState = AgentMascotState.NeedsAttention,
            liveActivityLabel = "Bash",
            pendingCount = 1,
        )
        // 前 2 秒内：即便待审批、运行中或重连，胶囊也必须稳定显示会话标题
        assertEquals(
            "我的会话标题",
            resolveTopBarCapsuleLabel(
                title = "我的会话标题",
                mascotState = attentionMascot,
                showTitleGraceWindow = true,
                reconnecting = true,
                reconnectingLabel = "重新连接",
                thinkingLabel = "思考中…",
                workingFallbackLabel = "执行中…",
                attentionLabel = "待审批 · 1",
            ),
        )
        // 2 秒结束后：切回真实状态文案
        assertEquals(
            "待审批 · 1",
            resolveTopBarCapsuleLabel(
                title = "我的会话标题",
                mascotState = attentionMascot,
                showTitleGraceWindow = false,
                reconnecting = false,
                reconnectingLabel = "重新连接",
                thinkingLabel = "思考中…",
                workingFallbackLabel = "执行中…",
                attentionLabel = "待审批 · 1",
            ),
        )
        // 空闲态：2 秒后仍显示会话标题
        val idleMascot = ChatMascotUiState(mascotState = AgentMascotState.Idle)
        assertEquals(
            "我的会话标题",
            resolveTopBarCapsuleLabel(
                title = "我的会话标题",
                mascotState = idleMascot,
                showTitleGraceWindow = false,
                reconnecting = false,
                reconnectingLabel = "重新连接",
                thinkingLabel = "思考中…",
                workingFallbackLabel = "执行中…",
                attentionLabel = "待审批 · 1",
            ),
        )
    }

    @Test
    fun `mascotMorphScale follows squash and overshoot envelope`() {
        assertEquals(1.0f, mascotMorphScale(0f), 0.01f)
        assertTrue(mascotMorphScale(0.35f) <= 0.76f)
        assertTrue(mascotMorphScale(0.75f) >= 1.05f)
        assertEquals(1.0f, mascotMorphScale(1f), 0.01f)
    }
}
