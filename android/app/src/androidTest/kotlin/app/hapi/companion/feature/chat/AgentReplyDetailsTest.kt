package app.hapi.companion.feature.chat

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.platform.app.InstrumentationRegistry
import app.hapi.companion.R
import app.hapi.companion.di.LocalChatDisplay
import app.hapi.companion.feature.settings.AgentDetailLevel
import app.hapi.companion.feature.settings.ChatDisplaySettings
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.protocol.chat.AgentReasoningBlock
import app.hapi.protocol.chat.ChatToolCall
import app.hapi.protocol.chat.ToolCallBlock
import org.junit.Rule
import org.junit.Test

/**
 * 「查看回复详情」页的回归测试（2026-10-08 闪退修复）。
 *
 * 用户反馈「深色模式下点『思考 24 · 工具 23 查看回复详情』闪退」：线数据里
 * 重放/窗口合并会重复投递同一个块 id，LazyColumn 的 key 重复 → Compose 直接
 * 抛 "Key was already used"。这里就按那条路径复现：带重复 id 的思考块和工具块、
 * 深色主题，进入详情页必须正常渲染。
 */
class AgentReplyDetailsTest {
    @get:Rule val compose = createComposeRule()

    private fun reasoning(id: String) = AgentReasoningBlock(
        id = id, localId = null, createdAt = 0L, invokedAt = null,
        text = "Reasoning for $id", meta = null,
    )

    private fun tool(id: String) = ToolCallBlock(
        id = id, localId = null, createdAt = 0L, invokedAt = null,
        tool = ChatToolCall(
            id = id, name = "Bash", state = "completed", input = null,
            createdAt = 0L, description = "Run something",
        ),
        children = emptyList(), meta = null,
    )

    private fun summary(
        reasoningBlocks: List<AgentReasoningBlock>,
        toolBlocks: List<ToolCallBlock>,
    ) = AgentReplySummary(
        id = "summary-1",
        blockIds = (reasoningBlocks.map { it.id } + toolBlocks.map { it.id }).distinct(),
        createdAt = 0L,
        thinkingSegments = reasoningBlocks.size,
        toolBatches = 1,
        toolTotal = toolBlocks.size,
        toolBlocks = toolBlocks,
        reasoningBlocks = reasoningBlocks,
        copyText = "",
    )

    private fun mount(inspected: Inspected<AgentReplySummary>, darkTheme: Boolean) {
        compose.setContent {
            HapiTheme(darkTheme = darkTheme) {
                CompositionLocalProvider(
                    LocalChatDisplay provides ChatDisplaySettings(agentDetailLevel = AgentDetailLevel.ALL),
                ) {
                    AgentReplyDetailsScreen(inspected = inspected, onOpenTool = {}, onBack = {})
                }
            }
        }
        compose.waitForIdle()
    }

    /** 深色模式 + 重复 id：曾经必崩的路径（"Key was already used"）。 */
    @Test fun duplicateIdsInDarkThemeRenderWithoutCrash() {
        val inspected = Inspected(
            value = summary(
                reasoningBlocks = listOf(reasoning("think-1"), reasoning("think-1")),
                toolBlocks = listOf(tool("tool-1"), tool("tool-1")),
            ),
            stale = false,
        )
        mount(inspected, darkTheme = true)
        compose.onNodeWithTag("agent-reply-details").assertIsDisplayed()
        // 去重后只剩一段思考，编号 1（也验证「思考片段 %1$d」的格式化不再抛异常）。
        compose.onAllNodesWithText(label(1)).assertCountEquals(1)
    }

    /** 亮色模式同样不许崩（重复 id 与主题无关，但回归要覆盖两条路径）。 */
    @Test fun duplicateIdsInLightThemeRenderWithoutCrash() {
        val inspected = Inspected(
            value = summary(
                reasoningBlocks = listOf(reasoning("think-2"), reasoning("think-2"), reasoning("think-3")),
                toolBlocks = listOf(tool("tool-2"), tool("tool-2"), tool("tool-3")),
            ),
            stale = false,
        )
        mount(inspected, darkTheme = false)
        compose.onNodeWithTag("agent-reply-details").assertIsDisplayed()
        // 两段思考按序编号 1、2。
        compose.onAllNodesWithText(label(1)).assertCountEquals(1)
        compose.onAllNodesWithText(label(2)).assertCountEquals(1)
    }

    /** 与界面同源取串，避免测试写死语言（注意用 targetContext：测试 APK 没有应用资源）。 */
    private fun label(number: Int): String =
        InstrumentationRegistry.getInstrumentation().targetContext
            .getString(R.string.chat_agent_thinking_detail, number)
}
