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
 * 4. 其余是已读，什么都不画。
 *
 * 「离线」不在这个枚举里，测试也钉住这条：离线不改变内容状态。
 */
class SessionStatusTest {

    private fun row(
        active: Boolean = true,
        thinking: Boolean = false,
        pending: Int = 0,
        unread: Boolean = false,
    ) = SessionRowUi(
        summary = SessionSummary(
            id = "s",
            active = active,
            thinking = thinking,
            pendingRequestsCount = pending,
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
        assertEquals(SessionStatus.Idle, row(active = false).status())
    }

    @Test
    fun anOfflineSessionWithAPendingRequestStillNeedsAction() {
        assertEquals(SessionStatus.NeedsAction, row(active = false, pending = 1).status())
    }
}
