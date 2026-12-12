package app.hapi.companion.feature.shared

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class QuotaWindowFormatTest {

    private val now = 1_800_000_000_000L

    private fun iso(offsetMs: Long): String = Instant.ofEpochMilli(now + offsetMs).toString()

    @Test
    fun `under an hour shows minutes`() {
        assertEquals("42 分钟后重置", resetCountdown(iso(42 * 60_000L), now))
    }

    @Test
    fun `hours and minutes`() {
        assertEquals("3 小时 12 分钟后重置", resetCountdown(iso((3 * 60 + 12) * 60_000L), now))
    }

    @Test
    fun `whole hours drop the minute part`() {
        assertEquals("2 小时后重置", resetCountdown(iso(2 * 3_600_000L), now))
    }

    @Test
    fun `days and hours`() {
        assertEquals("1 天 3 小时后重置", resetCountdown(iso(27 * 3_600_000L), now))
    }

    @Test
    fun `past reset time reads as imminent`() {
        assertEquals("即将重置", resetCountdown(iso(-60_000L), now))
    }

    @Test
    fun `missing or unparseable timestamp is hidden`() {
        assertNull(resetCountdown(null, now))
        assertNull(resetCountdown("not-a-time", now))
    }

    @Test
    fun `offset timestamps parse`() {
        val offsetIso = java.time.ZonedDateTime
            .ofInstant(Instant.ofEpochMilli(now + 30 * 60_000L), java.time.ZoneId.of("+08:00"))
            .toOffsetDateTime()
            .toString()
        assertEquals("30 分钟后重置", resetCountdown(offsetIso, now))
    }
}
