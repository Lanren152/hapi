package app.hapi.companion.feature.schedule

import app.hapi.protocol.wire.Schedule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 批量模式、右滑与长期未用判定（2026-11-25 第二批）。
 * 纯逻辑，UI 只做渲染。
 */
class ScheduleBatchLogicTest {

    private val now = 1_800_000_000_000L

    private fun schedule(
        id: String = "s1",
        source: String = Schedule.SOURCE_MANUAL,
        enabled: Boolean = true,
        ignored: Boolean = false,
        lastResult: Long? = 0L,
        nextAt: Long? = null,
        updatedAt: Long = now,
        lastRunAt: Long? = null,
        ignoredAt: Long? = null,
        runMode: String? = null,
    ) = Schedule(
        id = id,
        source = source,
        title = "Routine $id",
        enabled = enabled,
        ignored = ignored,
        lastResult = lastResult,
        nextAt = nextAt,
        updatedAt = updatedAt,
        lastRunAt = lastRunAt,
        ignoredAt = ignoredAt,
        runMode = runMode,
    )

    @Test
    fun `batch targets pick actionable rows per action`() {
        val active = schedule(id = "a")
        val disabled = schedule(id = "b", enabled = false)
        val ignoredActive = schedule(id = "c", ignored = true)
        val ignoredDisabled = schedule(id = "d", enabled = false, ignored = true)
        val selection = listOf(active, disabled, ignoredActive, ignoredDisabled)

        assertEquals(listOf("b", "d"), batchTargets(ScheduleBatchAction.ENABLE, selection).map { it.id })
        assertEquals(listOf("a", "c"), batchTargets(ScheduleBatchAction.DISABLE, selection).map { it.id })
        assertEquals(listOf("a", "b"), batchTargets(ScheduleBatchAction.IGNORE, selection).map { it.id })
        assertEquals(listOf("c", "d"), batchTargets(ScheduleBatchAction.RESTORE, selection).map { it.id })
    }

    @Test
    fun `batch availability follows the selection`() {
        val active = schedule(id = "a")
        val disabled = schedule(id = "b", enabled = false)
        val ignored = schedule(id = "c", ignored = true)

        assertTrue(batchActionAvailable(ScheduleBatchAction.ENABLE, listOf(disabled)))
        assertFalse(batchActionAvailable(ScheduleBatchAction.ENABLE, listOf(active)))
        assertTrue(batchActionAvailable(ScheduleBatchAction.DISABLE, listOf(active)))
        assertTrue(batchActionAvailable(ScheduleBatchAction.IGNORE, listOf(active)))
        assertFalse(batchActionAvailable(ScheduleBatchAction.IGNORE, listOf(ignored)))
        assertTrue(batchActionAvailable(ScheduleBatchAction.RESTORE, listOf(ignored)))
        assertFalse(batchActionAvailable(ScheduleBatchAction.RESTORE, listOf(active)))

        ScheduleBatchAction.entries.forEach { action ->
            assertFalse(batchActionAvailable(action, emptyList()))
        }
    }

    @Test
    fun `swipe only exposes archive or restore`() {
        assertEquals(ScheduleBatchAction.IGNORE, swipeAction(schedule()))
        assertEquals(
            ScheduleBatchAction.RESTORE,
            swipeAction(schedule(ignored = true)),
        )
    }

    @Test
    fun `stale disabled threshold is 30 days`() {
        val justUnder = schedule(
            enabled = false,
            updatedAt = now - 29 * DAY_MS,
        )
        assertNull(staleSuggestion(justUnder, now))

        val atThreshold = schedule(
            enabled = false,
            updatedAt = now - 30 * DAY_MS,
        )
        val suggestion = staleSuggestion(atThreshold, now)
        assertEquals(StaleReason.DISABLED, suggestion?.reason)
        assertEquals(30, suggestion?.days)
    }

    @Test
    fun `stale disabled uses the newest of updated ignored and last run`() {
        val oldEdit = now - 100 * DAY_MS
        val recentRun = now - 5 * DAY_MS
        val row = schedule(
            enabled = false,
            updatedAt = oldEdit,
            lastRunAt = recentRun,
            ignoredAt = oldEdit,
        )
        assertNull(staleSuggestion(row, now))
    }

    @Test
    fun `stale windows rows ignore collector-updated timestamps`() {
        // Windows 快照每次都会刷新 updatedAt：不能用它判断“很久没动”。
        val justSynced = schedule(
            source = Schedule.SOURCE_WINDOWS,
            enabled = false,
            updatedAt = now,
            lastRunAt = null,
        )
        assertNull(staleSuggestion(justSynced, now))

        val oldRun = schedule(
            source = Schedule.SOURCE_WINDOWS,
            enabled = false,
            updatedAt = now,
            lastRunAt = now - 40 * DAY_MS,
        )
        assertEquals(StaleReason.DISABLED, staleSuggestion(oldRun, now)?.reason)
    }

    @Test
    fun `stale enabled needs 60 days without runs`() {
        val recent = schedule(enabled = true, lastRunAt = now - 59 * DAY_MS)
        assertNull(staleSuggestion(recent, now))

        val oldRun = schedule(enabled = true, lastRunAt = now - 60 * DAY_MS)
        val suggestion = staleSuggestion(oldRun, now)
        assertEquals(StaleReason.UNRUN, suggestion?.reason)
        assertEquals(60, suggestion?.days)

        val neverRan = schedule(
            enabled = true,
            lastRunAt = null,
            updatedAt = now - 61 * DAY_MS,
        )
        assertEquals(StaleReason.UNRUN, staleSuggestion(neverRan, now)?.reason)
    }

    @Test
    fun `stale excludes ignored failed needing running and pending`() {
        val old = now - 100 * DAY_MS
        assertNull(staleSuggestion(schedule(enabled = false, updatedAt = old, ignored = true), now))
        assertNull(staleSuggestion(schedule(enabled = true, lastRunAt = old, lastResult = 1L), now))
        assertNull(
            staleSuggestion(
                schedule(enabled = true, lastRunAt = old, lastResult = WIN_TASK_RUNNING_RESULT),
                now,
            ),
        )
        assertNull(
            staleSuggestion(
                schedule(
                    enabled = true,
                    lastRunAt = old,
                    nextAt = now - Schedule.MISSED_GRACE_MS - 1,
                ),
                now,
            ),
        )
        assertNull(
            staleSuggestion(
                schedule(enabled = false, updatedAt = old),
                now,
                pendingIds = setOf("s1"),
            ),
        )
        // 停用的历史失败也不算：失败任务永远不进建议。
        assertNull(
            staleSuggestion(
                schedule(enabled = false, updatedAt = old, lastResult = 1L),
                now,
            ),
        )
    }

    @Test
    fun `stale list keeps only qualifying rows`() {
        val rows = listOf(
            schedule(id = "old", enabled = false, updatedAt = now - 45 * DAY_MS),
            schedule(id = "fresh", enabled = false, updatedAt = now - DAY_MS),
            schedule(id = "used", enabled = true, lastRunAt = now - DAY_MS),
        )
        val result = staleSuggestions(rows, now)
        assertEquals(listOf("old"), result.map { it.schedule.id })
        assertEquals(45, result.single().days)
    }
}
