package app.hapi.companion.feature.sessions

import app.hapi.protocol.wire.SessionSummary
import app.hapi.protocol.wire.SessionSummaryMetadata
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 会话行的状态优先级（2026-11-03）。
 *
 * 四条契约，错一条界面上就会出现自相矛盾的行：
 * 1. 有审批或提问时，「等你处理」压过一切——哪怕引擎还在跑；
 * 2. 跑着的时候不报未读（否则「未读 + 转圈」同时出现，分不清跑没跑完）；
 * 3. 停下来且没看过，才是未读；
 * 4. 其余是已读：连着就空着，没连着补一枚停止电源标（2026-11-22）。
 *
 * 「离线」的整行淡化和副标题文案不变；[SessionStatus.Stopped] 只是把
 * 同一条连接信息补进右侧状态列。
 */
class SessionStatusTest {

    private fun row(
        active: Boolean = true,
        thinking: Boolean = false,
        pending: Int = 0,
        unread: Boolean = false,
        backgroundTasks: Int = 0,
        derivedToolWork: Boolean = false,
    ) = SessionRowUi(
        summary = SessionSummary(
            id = "s",
            active = active,
            thinking = thinking,
            pendingRequestsCount = pending,
            backgroundTaskCount = backgroundTasks,
            derivedToolWork = derivedToolWork,
            updatedAt = 1,
            metadata = SessionSummaryMetadata(path = "/tmp/s"),
        ),
        title = "s",
        subtitle = null,
        meta = null,
        flavor = null,
        unread = unread,
    )

    @Test
    fun pendingBeatsEverythingElse() {
        assertEquals(
            SessionStatus.NeedsAction,
            row(thinking = true, pending = 1, unread = true).status(),
        )
    }

    @Test
    fun workingBeatsUnread() {
        assertEquals(SessionStatus.Working, row(thinking = true, unread = true).status())
    }

    @Test
    fun unreadWhenIdle() {
        assertEquals(SessionStatus.Unread, row(unread = true).status())
    }

    @Test
    fun idleOtherwise() {
        assertEquals(SessionStatus.Idle, row().status())
    }

    @Test
    fun offlineDoesNotChangeTheContentStatus() {
        assertEquals(SessionStatus.Unread, row(active = false, unread = true).status())
        assertEquals(SessionStatus.Stopped, row(active = false).status())
    }

    @Test
    fun anOfflineSessionWithAPendingRequestStillNeedsAction() {
        assertEquals(SessionStatus.NeedsAction, row(active = false, pending = 1).status())
    }

    @Test
    fun derivedToolWorkIsWorkingBeforeBackgroundAndWithoutThinking() {
        // 自主回合：thinking 落回 false，但 hub 还看到未闭合的工具调用。
        assertEquals(SessionStatus.Working, row(thinking = false, derivedToolWork = true).status())
        // 优先级：thinking 之后、后台任务之前。
        assertEquals(
            SessionStatus.Working,
            row(thinking = false, derivedToolWork = true, backgroundTasks = 2).status(),
        )
        assertEquals(
            SessionStatus.WaitingBackground,
            row(thinking = false, derivedToolWork = false, backgroundTasks = 2).status(),
        )
    }
}
