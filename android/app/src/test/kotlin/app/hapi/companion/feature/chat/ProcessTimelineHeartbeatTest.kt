package app.hapi.companion.feature.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class ProcessTimelineHeartbeatTest {

    @Test
    fun computeRelativeHeartbeatHandlesJustNowAndFutureClockSkew() {
        assertEquals(
            RelativeHeartbeat(RelativeHeartbeatUnit.JustNow, 0L),
            computeRelativeHeartbeat(timestampMs = 100_000L, nowMs = 100_000L),
        )
        assertEquals(
            RelativeHeartbeat(RelativeHeartbeatUnit.JustNow, 0L),
            computeRelativeHeartbeat(timestampMs = 105_000L, nowMs = 100_000L),
        )
        assertEquals(
            RelativeHeartbeat(RelativeHeartbeatUnit.JustNow, 0L),
            computeRelativeHeartbeat(timestampMs = 100_000L, nowMs = 109_999L),
        )
    }

    @Test
    fun computeRelativeHeartbeatBucketsSecondsMinutesHoursAndDays() {
        val base = 1_000_000L
        assertEquals(
            RelativeHeartbeat(RelativeHeartbeatUnit.Seconds, 10L),
            computeRelativeHeartbeat(timestampMs = base, nowMs = base + 10_000L),
        )
        assertEquals(
            RelativeHeartbeat(RelativeHeartbeatUnit.Seconds, 59L),
            computeRelativeHeartbeat(timestampMs = base, nowMs = base + 59_999L),
        )
        assertEquals(
            RelativeHeartbeat(RelativeHeartbeatUnit.Minutes, 1L),
            computeRelativeHeartbeat(timestampMs = base, nowMs = base + 60_000L),
        )
        assertEquals(
            RelativeHeartbeat(RelativeHeartbeatUnit.Minutes, 59L),
            computeRelativeHeartbeat(timestampMs = base, nowMs = base + 3_599_999L),
        )
        assertEquals(
            RelativeHeartbeat(RelativeHeartbeatUnit.Hours, 2L),
            computeRelativeHeartbeat(timestampMs = base, nowMs = base + 7_200_000L),
        )
        assertEquals(
            RelativeHeartbeat(RelativeHeartbeatUnit.Days, 3L),
            computeRelativeHeartbeat(timestampMs = base, nowMs = base + 3L * 86_400_000L),
        )
    }
}
