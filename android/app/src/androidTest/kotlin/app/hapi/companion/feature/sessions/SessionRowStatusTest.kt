package app.hapi.companion.feature.sessions

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.platform.app.InstrumentationRegistry
import app.hapi.companion.R
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.protocol.wire.SessionSummary
import app.hapi.protocol.wire.SessionSummaryMetadata
import org.junit.Rule
import org.junit.Test

/**
 * 会话行到底显示哪一个状态（2026-11-03）。
 *
 * 一条行同一时刻只许有一个状态：等你处理 > 运行中 > 未读 > 什么都不显示。
 * 错一条界面上就会出现自相矛盾的行——最常见的是「未读 + 转圈」同时亮着，
 * 用户分不清它到底跑完没有。
 *
 * 断言文案走 `getString`，不写字面量：设备语言会变，写死会时红时绿。
 */
class SessionRowStatusTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun row(
        active: Boolean = true,
        thinking: Boolean = false,
        pending: Int = 0,
        kinds: List<String> = emptyList(),
        tools: List<String> = emptyList(),
        unread: Boolean = false,
    ) = SessionRowUi(
        summary = SessionSummary(
            id = "s",
            active = active,
            thinking = thinking,
            pendingRequestsCount = pending,
            pendingRequestKinds = kinds,
            pendingRequests = tools.map {
                app.hapi.protocol.wire.PendingRequest(id = "p-$it", kind = "permission", tool = it, since = 0)
            },
            updatedAt = 0,
            metadata = SessionSummaryMetadata(path = "/tmp/s"),
        ),
        title = "会话标题",
        subtitle = null,
        meta = "项目",
        flavor = null,
        unread = unread,
    )

    private fun show(row: SessionRowUi) {
        compose.setContent {
            HapiTheme {
                SessionRow(row = row, onOpen = {}, onLongPress = {})
            }
        }
    }

    @Test
    fun aPendingQuestionWinsOverUnread() {
        show(row(pending = 1, kinds = listOf("input"), unread = true))
        compose.onNodeWithText(context.getString(R.string.sessions_badge_needs_input)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.session_row_unread)).assertDoesNotExist()
    }

    @Test
    fun anApprovalNamesTheTool() {
        show(row(pending = 1, kinds = listOf("permission"), tools = listOf("bash")))
        compose
            .onNodeWithText(context.getString(R.string.sessions_badge_approve, "bash"))
            .assertIsDisplayed()
    }

    @Test
    fun severalPendingRequestsShowTheCountNotTheTool() {
        show(row(pending = 3, kinds = listOf("permission")))
        compose
            .onNodeWithText(context.getString(R.string.sessions_badge_pending_count, 3))
            .assertIsDisplayed()
    }

    @Test
    fun workingHidesTheUnreadBadge() {
        show(row(thinking = true, unread = true))
        compose.onNodeWithText(context.getString(R.string.session_row_running)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.session_row_unread)).assertDoesNotExist()
    }

    @Test
    fun anIdleUnreadSessionShowsUnread() {
        show(row(unread = true))
        compose.onNodeWithText(context.getString(R.string.session_row_unread)).assertIsDisplayed()
    }

    @Test
    fun aReadIdleSessionShowsNoStatus() {
        show(row())
        compose.onNodeWithText(context.getString(R.string.session_row_running)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.session_row_unread)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.sessions_badge_needs_input)).assertDoesNotExist()
    }

    @Test
    fun anOfflineSessionSaysSoInTheMetaLine() {
        show(row(active = false))
        compose.onNodeWithText("项目 · " + context.getString(R.string.session_row_offline)).assertIsDisplayed()
    }
}
