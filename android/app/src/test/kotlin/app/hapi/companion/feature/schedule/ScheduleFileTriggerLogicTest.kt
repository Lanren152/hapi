package app.hapi.companion.feature.schedule

import app.hapi.protocol.wire.FileTrigger
import app.hapi.protocol.wire.Schedule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScheduleFileTriggerLogicTest {

    private fun schedule(
        runMode: String? = Schedule.RUN_MODE_AGENT,
        source: String = Schedule.SOURCE_MANUAL,
    ) = Schedule(
        id = "s1",
        title = "watch",
        runMode = runMode,
        source = source,
    )

    @Test
    fun `only agent non-windows schedules show the file trigger`() {
        assertTrue(scheduleSupportsFileTrigger(schedule()))
        assertFalse(scheduleSupportsFileTrigger(schedule(source = Schedule.SOURCE_WINDOWS)))
        assertFalse(
            scheduleSupportsFileTrigger(schedule(runMode = Schedule.RUN_MODE_REMINDER)),
        )
        assertFalse(scheduleSupportsFileTrigger(schedule(runMode = null)))
    }

    @Test
    fun `form requires path pattern events and debounce range`() {
        assertFalse(
            fileTriggerFormErrors("/tmp", "*", setOf(FileTrigger.EVENT_CREATED), "5").any,
        )
        assertTrue(fileTriggerFormErrors(" ", "*", setOf(FileTrigger.EVENT_CREATED), "5").path)
        assertTrue(fileTriggerFormErrors("/tmp", "", setOf(FileTrigger.EVENT_CREATED), "5").pattern)
        assertTrue(fileTriggerFormErrors("/tmp", "*", emptySet(), "5").events)
        assertTrue(
            fileTriggerFormErrors(
                "/tmp",
                "*",
                setOf(FileTrigger.EVENT_CREATED),
                "0",
            ).debounce,
        )
        assertTrue(
            fileTriggerFormErrors(
                "/tmp",
                "*",
                setOf(FileTrigger.EVENT_CREATED),
                "61",
            ).debounce,
        )
        assertTrue(
            fileTriggerFormErrors(
                "/tmp",
                "*",
                setOf(FileTrigger.EVENT_CREATED),
                "abc",
            ).debounce,
        )
    }

    @Test
    fun `build trims fields orders events and converts seconds to ms`() {
        val trigger = buildFileTrigger(
            path = " /tmp ",
            pattern = " *.md ",
            events = setOf(FileTrigger.EVENT_DELETED, FileTrigger.EVENT_CREATED),
            debounceSecondsText = "5",
            enabled = false,
        )
        assertEquals("/tmp", trigger?.path)
        assertEquals("*.md", trigger?.pattern)
        assertEquals(
            listOf(FileTrigger.EVENT_CREATED, FileTrigger.EVENT_DELETED),
            trigger?.events,
        )
        assertEquals(5_000, trigger?.debounceMs)
        assertEquals(false, trigger?.enabled)
        assertNull(buildFileTrigger("", "*", setOf(FileTrigger.EVENT_CREATED), "5", true))
    }
}
