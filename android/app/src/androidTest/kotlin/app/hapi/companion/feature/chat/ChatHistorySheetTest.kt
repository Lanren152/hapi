package app.hapi.companion.feature.chat

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.protocol.chat.AgentTextBlock
import app.hapi.protocol.chat.UserTextBlock
import app.hapi.protocol.chat.VisibleChatBlock
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * 聊天记录面板的两条入口（2026-10-18 曹大人定稿）：
 *
 * - **顶栏入口**（`searchOnly = false`）开三档，默认「我的消息」——全是自己发的，
 *   点哪条跳哪条。这是他要的那个功能。
 * - **⋯ 菜单里的「搜索」**（`searchOnly = true`）只做关键词搜索，不列聊天记录。
 *
 * 断言只用测试数据（消息正文），不碰本地化文案：跑在前面的用例会把 App 语言改掉。
 */
class ChatHistorySheetTest {
    @get:Rule val compose = createComposeRule()

    private val jumped = AtomicReference<String?>(null)

    private val blocks: List<VisibleChatBlock> = listOf(
        UserTextBlock(
            id = "u-1", localId = null, createdAt = 1_000L, invokedAt = null,
            text = "PROMPT-ALPHA", attachments = null, status = null,
            originalText = null, meta = null,
        ),
        AgentTextBlock(
            id = "a-1", localId = null, createdAt = 2_000L, invokedAt = null,
            text = "REPLY-BETA", meta = null,
        ),
    )

    private fun mount(searchOnly: Boolean, indexing: Boolean = false) {
        compose.setContent {
            HapiTheme {
                ChatSearchSheet(
                    blocks = blocks,
                    onJump = { jumped.set(it) },
                    onDismiss = {},
                    searchOnly = searchOnly,
                    indexing = indexing,
                )
            }
        }
        compose.waitForIdle()
    }

    @Test fun historyEntryListsMyOwnMessagesAndJumpsOnTap() {
        mount(searchOnly = false)

        compose.onNodeWithText("PROMPT-ALPHA").assertIsDisplayed()
        // Agent 的回复不许混进「我的消息」。
        compose.onNodeWithText("REPLY-BETA").assertDoesNotExist()

        compose.onNodeWithText("PROMPT-ALPHA").performClick()
        assertEquals("点哪条就该跳到哪条", "u-1", jumped.get())
    }

    @Test fun searchEntryDoesNotListTheHistory() {
        mount(searchOnly = true)

        // 关键词搜索面板：没输入时不列任何命中，聊天记录那三档也不在。
        compose.onNodeWithText("PROMPT-ALPHA").assertDoesNotExist()
        compose.onNodeWithText("REPLY-BETA").assertDoesNotExist()
    }

    /**
     * 面板打开时正在把历史翻到底——**必须说出来**。
     *
     * 不然用户看到的是一个只有今天几条的列表，会以为聊天记录丢了
     * （2026-10-18 曹大人就是这么报的：面板只索引了预载的那几十条）。
     */
    @Test fun indexingStateIsVisibleWhileHistoryLoads() {
        mount(searchOnly = false, indexing = true)
        compose.onNodeWithTag("chat-history-indexing").assertExists()
    }

    @Test fun noIndexingBannerOnceHistoryIsLoaded() {
        mount(searchOnly = false, indexing = false)
        compose.onNodeWithTag("chat-history-indexing").assertDoesNotExist()
    }
}
