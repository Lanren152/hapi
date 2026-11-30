package app.hapi.companion.feature.sessions

import app.hapi.protocol.wire.SessionSummary
import app.hapi.protocol.wire.SessionSummaryMetadata
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 206：自动创建的任务运行窗口不进主会话列表；手动选择的会话照常显示。 */
class RoutineWorkspaceFilterTest {

    private fun session(
        id: String,
        routineWorkspace: Boolean = false,
    ) = SessionSummary(
        id = id,
        active = false,
        metadata = SessionSummaryMetadata(
            path = "/work/$id",
            routineWorkspace = routineWorkspace,
        ),
    )

    @Test
    fun `routine workspaces are filtered from the main list`() {
        val userSession = session("user")
        val manualTarget = session("manual-target")
        val routine = session("routine-window", routineWorkspace = true)

        assertTrue(routine.isRoutineWorkspace())
        assertFalse(userSession.isRoutineWorkspace())
        assertFalse(manualTarget.isRoutineWorkspace())

        assertEquals(
            listOf(userSession, manualTarget),
            listOf(userSession, routine, manualTarget).withoutRoutineWorkspaces(),
        )
    }

    @Test
    fun `sessions without metadata stay visible`() {
        val bare = SessionSummary(id = "bare", active = false)
        assertEquals(listOf(bare), listOf(bare).withoutRoutineWorkspaces())
    }
}
