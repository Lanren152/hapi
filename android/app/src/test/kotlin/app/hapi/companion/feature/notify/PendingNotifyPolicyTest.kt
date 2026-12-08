package app.hapi.companion.feature.notify

import app.hapi.protocol.wire.PendingRequest
import app.hapi.protocol.wire.SessionSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PendingNotifyPolicyTest {
    private fun summary(
        requests: List<PendingRequest>,
        count: Int = requests.size,
    ) = SessionSummary(
        id = "session-1",
        active = true,
        pendingRequestsCount = count,
        pendingRequests = requests,
    )

    private fun request(id: String, tool: String = "Bash") = PendingRequest(
        id = id,
        kind = "permission",
        tool = tool,
        since = 0,
    )

    @Test fun reportsTheFirstRequest() {
        assertEquals(
            "r1",
            newPendingRequestKey(summary(emptyList(), count = 0), summary(listOf(request("r1")))),
        )
    }

    @Test fun reportsASecondRequestWhileTheFirstIsStillPending() {
        // 批掉第一条之前又来了第二条：计数 1→2，旧实现（只看 0→>0）会吞掉这条。
        val old = summary(listOf(request("r1")))
        val new = summary(listOf(request("r1"), request("r2")))
        assertEquals("r2", newPendingRequestKey(old, new))
    }

    @Test fun staysQuietWhenTheListIsJustResynced() {
        val old = summary(listOf(request("r1")))
        val new = summary(listOf(request("r1")))
        assertNull(newPendingRequestKey(old, new))
    }

    @Test fun staysQuietWhenAnApprovalIsCleared() {
        val old = summary(listOf(request("r1"), request("r2")))
        val new = summary(listOf(request("r1")))
        assertNull(newPendingRequestKey(old, new))
    }

    @Test fun fallsBackToCountsWhenTheSummaryIsTruncated() {
        // 第 6 条超出 summary 的 5 条上限，id 集合没变，只能按计数判。
        val shown = (1..5).map { request("r$it") }
        val old = summary(shown, count = 5)
        val new = summary(shown, count = 6)
        assertEquals("count:6", newPendingRequestKey(old, new))
    }

    @Test fun reportsInputRequestsToo() {
        val old = summary(listOf(request("r1")), count = 1)
        val new = summary(listOf(request("r1"), request("q1", tool = "AskUserQuestion")))
        assertEquals("q1", newPendingRequestKey(old, new))
    }
}
