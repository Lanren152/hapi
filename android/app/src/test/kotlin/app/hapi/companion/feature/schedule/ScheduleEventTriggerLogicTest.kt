package app.hapi.companion.feature.schedule

import app.hapi.protocol.wire.EventTrigger
import app.hapi.protocol.wire.HapiJson
import app.hapi.protocol.wire.Schedule
import kotlinx.serialization.encodeToString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScheduleEventTriggerLogicTest {

    private fun schedule(
        runMode: String? = Schedule.RUN_MODE_AGENT,
        source: String = Schedule.SOURCE_MANUAL,
    ) = Schedule(
        id = "s1",
        title = "event watch",
        runMode = runMode,
        source = source,
    )

    @Test
    fun `only agent non-windows schedules show the event trigger`() {
        assertTrue(scheduleSupportsEventTrigger(schedule()))
        assertFalse(scheduleSupportsEventTrigger(schedule(source = Schedule.SOURCE_WINDOWS)))
        assertFalse(
            scheduleSupportsEventTrigger(schedule(runMode = Schedule.RUN_MODE_REMINDER)),
        )
        assertFalse(scheduleSupportsEventTrigger(schedule(runMode = null)))
    }

    @Test
    fun `form validates log name event id and cooldown`() {
        assertFalse(eventTriggerFormErrors("Application", "", "60").any)
        assertFalse(eventTriggerFormErrors("System", "65535", "1").any)
        assertFalse(eventTriggerFormErrors("System", "0", "3600").any)
        assertTrue(eventTriggerFormErrors(" ", "", "60").logName)
        assertTrue(eventTriggerFormErrors("Application", "65536", "60").eventId)
        assertTrue(eventTriggerFormErrors("Application", "abc", "60").eventId)
        assertTrue(eventTriggerFormErrors("Application", "", "0").cooldown)
        assertTrue(eventTriggerFormErrors("Application", "", "3601").cooldown)
        assertTrue(eventTriggerFormErrors("Application", "", "x").cooldown)
    }

    @Test
    fun `build normalizes provider and converts seconds to ms`() {
        val trigger = buildEventTrigger(
            logName = " Application ",
            provider = " ",
            eventIdText = "",
            level = EventTrigger.LEVEL_ERROR,
            cooldownSecondsText = "60",
            enabled = false,
        )
        assertEquals("Application", trigger?.logName)
        assertNull(trigger?.provider)
        assertNull(trigger?.eventId)
        assertEquals(EventTrigger.LEVEL_ERROR, trigger?.level)
        assertEquals(60_000, trigger?.cooldownMs)
        assertEquals(false, trigger?.enabled)
        assertEquals(
            7,
            buildEventTrigger("System", "src", "7", null, "1", true)?.eventId,
        )
        assertNull(buildEventTrigger("", "", "", null, "60", true))
        assertNull(buildEventTrigger("System", "", "", "fatal", "60", true))
    }

    @Test
    fun `payload always includes required defaults`() {
        val json = HapiJson.encodeToString(EventTrigger())
        assertTrue(json.contains("\"logName\":\"Application\""))
        assertTrue(json.contains("\"cooldownMs\":60000"))
        assertTrue(json.contains("\"enabled\":true"))
        assertFalse(json.contains("provider"))
        assertFalse(json.contains("eventId"))
    }
}
