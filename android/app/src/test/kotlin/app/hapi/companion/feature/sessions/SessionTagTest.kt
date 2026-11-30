package app.hapi.companion.feature.sessions

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SessionTagTest {

    @Test
    fun `butler wins over task references`() {
        assertEquals(
            SessionTag.BUTLER,
            sessionTagFor(
                sessionId = "butler",
                butlerSessionId = "butler",
                taskTargetIds = setOf("butler"),
            ),
        )
    }

    @Test
    fun `target and run sessions are task sessions`() {
        assertEquals(
            SessionTag.TASK,
            sessionTagFor("target", null, setOf("target")),
        )
        assertEquals(
            SessionTag.TASK,
            sessionTagFor("run", null, emptySet(), setOf("run")),
        )
        assertNull(sessionTagFor("plain", "butler", setOf("target"), setOf("run")))
    }

    @Test
    fun `build tags covers butler targets and run history`() {
        val schedules = listOf(
            app.hapi.protocol.wire.Schedule(
                id = "s1",
                source = app.hapi.protocol.wire.Schedule.SOURCE_MANUAL,
                title = "A",
                targetSessionId = "target-1",
            ),
            app.hapi.protocol.wire.Schedule(
                id = "s2",
                source = app.hapi.protocol.wire.Schedule.SOURCE_MANUAL,
                title = "B",
            ),
        )
        val tags = buildSessionTags(
            schedules = schedules,
            butlerSessionId = "butler-1",
            runSessionIds = setOf("run-1"),
        )
        assertEquals(SessionTag.BUTLER, tags["butler-1"])
        assertEquals(SessionTag.TASK, tags["target-1"])
        assertEquals(SessionTag.TASK, tags["run-1"])
        assertNull(tags["other"])
        assertEquals(3, tags.size)
    }
}
