package app.hapi.companion.feature.schedule

import app.hapi.protocol.wire.Schedule
import app.hapi.protocol.wire.ScheduleFollowUp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 日程行状态矩阵与范围筛选（2026-11-24 交互重构第一批）。
 * 纯逻辑，JVM 单测直接覆盖；UI 只做渲染。
 */
class ScheduleListLogicTest {

    private fun schedule(
        id: String = "s1",
        title: String = "Test",
        source: String = Schedule.SOURCE_WINDOWS,
        kind: String = Schedule.KIND_DAILY,
        enabled: Boolean = true,
        ignored: Boolean = false,
        lastResult: Long? = 0L,
        nextAt: Long? = null,
        description: String? = null,
        alias: String? = null,
        runMode: String? = Schedule.RUN_MODE_REMINDER,
        outputPath: String? = null,
        followUp: ScheduleFollowUp? = null,
    ) = Schedule(
        id = id,
        source = source,
        title = title,
        kind = kind,
        enabled = enabled,
        ignored = ignored,
        lastResult = lastResult,
        nextAt = nextAt,
        description = description,
        alias = alias,
        runMode = runMode,
        outputPath = outputPath,
        followUp = followUp,
    )

    @Test
    fun `row state follows ignored disabled running failed normal order`() {
        assertEquals(
            ScheduleRowState.IGNORED,
            scheduleRowState(schedule(ignored = true, enabled = false), null),
        )
        assertEquals(
            ScheduleRowState.DISABLED,
            scheduleRowState(schedule(enabled = false, lastResult = 1L), null),
        )
        assertEquals(
            ScheduleRowState.RUNNING,
            scheduleRowState(schedule(lastResult = WIN_TASK_RUNNING_RESULT), null),
        )
        assertEquals(
            ScheduleRowState.RUNNING,
            scheduleRowState(schedule(), runningSince = 123L),
        )
        assertEquals(
            ScheduleRowState.FAILED,
            scheduleRowState(schedule(lastResult = 1L), null),
        )
        assertEquals(
            ScheduleRowState.NORMAL,
            scheduleRowState(schedule(lastResult = 0L), null),
        )
    }

    @Test
    fun `needs attention only for failures or missed enabled rows`() {
        val now = 10_000_000L
        assertTrue(scheduleNeedsAttention(schedule(lastResult = 1L), now))
        assertFalse(scheduleNeedsAttention(schedule(lastResult = 0L), now))
        assertFalse(scheduleNeedsAttention(schedule(lastResult = 0L, ignored = true), now))
        val missed = schedule(
            lastResult = 0L,
            nextAt = now - Schedule.MISSED_GRACE_MS - 1,
        )
        assertTrue(scheduleNeedsAttention(missed, now))
        assertFalse(scheduleNeedsAttention(missed.copy(enabled = false), now))
        // 已停用是用户的显式选择：历史失败不再算待办。
        assertFalse(scheduleNeedsAttention(schedule(lastResult = 1L, enabled = false), now))
    }

    @Test
    fun `scope separates active from stopped and hidden`() {
        val now = 10_000_000L
        val active = schedule(id = "a")
        val disabled = schedule(id = "d", enabled = false)
        val ignored = schedule(id = "i", ignored = true)

        assertTrue(scheduleMatchesScope(active, ScheduleScope.ACTIVE, now))
        assertFalse(scheduleMatchesScope(disabled, ScheduleScope.ACTIVE, now))
        assertFalse(scheduleMatchesScope(ignored, ScheduleScope.ACTIVE, now))

        assertFalse(scheduleMatchesScope(active, ScheduleScope.PAUSED, now))
        assertTrue(scheduleMatchesScope(disabled, ScheduleScope.PAUSED, now))
        assertTrue(scheduleMatchesScope(ignored, ScheduleScope.PAUSED, now))
    }

    @Test
    fun `primary action follows row state`() {
        assertEquals(
            SchedulePrimaryAction.SEE_REASON,
            schedulePrimaryAction(ScheduleRowState.FAILED),
        )
        assertEquals(SchedulePrimaryAction.START, schedulePrimaryAction(ScheduleRowState.DISABLED))
        assertEquals(SchedulePrimaryAction.VIEW, schedulePrimaryAction(ScheduleRowState.RUNNING))
        assertEquals(SchedulePrimaryAction.RESTORE, schedulePrimaryAction(ScheduleRowState.IGNORED))
        assertEquals(SchedulePrimaryAction.NONE, schedulePrimaryAction(ScheduleRowState.NORMAL))
    }

    @Test
    fun `windows task stop codes are not failures`() {
        assertFalse(windowsResultFailed(null))
        assertFalse(windowsResultFailed(0L))
        assertFalse(windowsResultFailed(WIN_TASK_RUNNING_RESULT))
        assertFalse(windowsResultFailed(WIN_TASK_NEVER_RUN_RESULT))
        assertFalse(windowsResultFailed(WIN_TASK_STOPPED_RESULT))
        assertFalse(windowsResultFailed(WIN_TASK_TERMINATED_RESULT))
        assertTrue(windowsResultFailed(1L))
        assertTrue(windowsResultFailed(0x80070020L))
    }

    @Test
    fun `ignored wins over failure and running`() {
        assertEquals(
            ScheduleRowState.IGNORED,
            scheduleRowState(schedule(ignored = true, lastResult = 1L), runningSince = 1L),
        )
        assertEquals(
            ScheduleRowState.DISABLED,
            scheduleRowState(schedule(enabled = false, lastResult = WIN_TASK_RUNNING_RESULT), null),
        )
    }

    @Test
    fun `needs count excludes archived and stopped failures`() {
        val now = 10_000_000L
        val failing = schedule(id = "f", lastResult = 1L)
        val archivedFailure = schedule(id = "a", lastResult = 1L, ignored = true)
        val stoppedFailure = schedule(id = "s", lastResult = 1L, enabled = false)
        assertEquals(
            1,
            needsAttentionCount(listOf(failing, archivedFailure, stoppedFailure), now),
        )
    }

    @Test
    fun `search matches alias technical name and description`() {
        val row = schedule(
            title = "CoverAIDaily",
            alias = "视频入库",
            description = "自动下载与转写",
        )
        assertTrue(scheduleMatchesQuery(row, "视频"))
        assertTrue(scheduleMatchesQuery(row, "coverai"))
        assertTrue(scheduleMatchesQuery(row, "转写"))
        assertFalse(scheduleMatchesQuery(row, "不存在"))
    }

    @Test
    fun `row type separates agent windows reminder and report`() {
        assertEquals(
            ScheduleRowType(ScheduleRowKind.AGENT, hasReport = false),
            schedule(source = Schedule.SOURCE_MANUAL, runMode = Schedule.RUN_MODE_AGENT).rowType(),
        )
        assertEquals(
            ScheduleRowType(ScheduleRowKind.WINDOWS, hasReport = false),
            schedule(source = Schedule.SOURCE_WINDOWS).rowType(),
        )
        assertEquals(
            ScheduleRowType(ScheduleRowKind.REMINDER, hasReport = false),
            schedule(source = Schedule.SOURCE_MANUAL).rowType(),
        )
        assertEquals(
            ScheduleRowType(ScheduleRowKind.REPORT, hasReport = true),
            schedule(source = Schedule.SOURCE_MANUAL, outputPath = "/tmp/out").rowType(),
        )
        assertEquals(
            ScheduleRowType(ScheduleRowKind.REPORT, hasReport = true),
            schedule(source = Schedule.SOURCE_MANUAL, followUp = ScheduleFollowUp(reviewItems = 1)).rowType(),
        )
        // 产出是叠加标记，不夺走 Agent / Windows 主类型。
        assertEquals(
            ScheduleRowType(ScheduleRowKind.AGENT, hasReport = true),
            schedule(
                source = Schedule.SOURCE_MANUAL,
                runMode = Schedule.RUN_MODE_AGENT,
                outputPath = "/tmp/out",
            ).rowType(),
        )
        assertEquals(
            ScheduleRowType(ScheduleRowKind.WINDOWS, hasReport = true),
            schedule(source = Schedule.SOURCE_WINDOWS, followUp = ScheduleFollowUp(fillPending = 1)).rowType(),
        )
    }

    @Test
    fun `source badges only when sources are mixed`() {
        assertFalse(showSourceBadges(listOf(schedule(id = "a"), schedule(id = "b"))))
        assertTrue(
            showSourceBadges(
                listOf(
                    schedule(id = "a"),
                    schedule(id = "m", source = Schedule.SOURCE_MANUAL),
                ),
            ),
        )
    }

    @Test
    fun `windows logon and interval are background services`() {
        assertEquals(ScheduleSurface.BACKGROUND_SERVICE, schedule(kind = Schedule.KIND_LOGON).surface())
        assertEquals(ScheduleSurface.BACKGROUND_SERVICE, schedule(kind = Schedule.KIND_INTERVAL).surface())
        assertEquals(ScheduleSurface.AUTOMATION, schedule(kind = Schedule.KIND_DAILY).surface())
        assertEquals(ScheduleSurface.AUTOMATION, schedule(kind = Schedule.KIND_WEEKLY).surface())
        assertEquals(ScheduleSurface.AUTOMATION, schedule(kind = Schedule.KIND_MONTHLY).surface())
        // 手填任务永远是自动化，哪怕类型看起来像后台服务。
        assertEquals(
            ScheduleSurface.AUTOMATION,
            schedule(source = Schedule.SOURCE_MANUAL, kind = Schedule.KIND_LOGON).surface(),
        )
        assertEquals(
            ScheduleSurface.AUTOMATION,
            schedule(source = Schedule.SOURCE_MANUAL, kind = Schedule.KIND_INTERVAL).surface(),
        )
    }

    @Test
    fun `main list hides background services unless enabled`() {
        val automation = schedule(id = "auto", kind = Schedule.KIND_DAILY)
        val background = schedule(id = "bg", kind = Schedule.KIND_LOGON)
        val all = listOf(automation, background)
        assertEquals(listOf(automation), all.forMainList(showBackgroundServices = false))
        assertEquals(all, all.forMainList(showBackgroundServices = true))
    }

    @Test
    fun `windows failure kinds map common exit codes`() {
        assertEquals(WindowsFailureKind.FILE_IN_USE, windowsFailureKind(2147942432L))
        assertEquals(WindowsFailureKind.ACCESS_DENIED, windowsFailureKind(2147942405L))
        assertEquals(WindowsFailureKind.TASK_REFUSED, windowsFailureKind(2147946720L))
        assertEquals(WindowsFailureKind.SCRIPT, windowsFailureKind(1L))
        assertEquals(WindowsFailureKind.GENERIC, windowsFailureKind(123L))
    }

    @Test
    fun `hidden automation goes to hidden bucket instead of paused`() {
        val active = schedule(id = "a", title = "Active")
        val hidden = schedule(id = "h", title = "Hidden", ignored = true)
        val buckets = scheduleListBuckets(
            all = listOf(active, hidden),
            query = "",
            showBackgroundServices = false,
        )
        assertEquals(listOf(active), buckets.active)
        assertTrue(buckets.paused.isEmpty())
        assertEquals(listOf(hidden), buckets.hidden)
        assertEquals(1, buckets.hidden.size)
    }

    @Test
    fun `hidden background service stays visible with switch off`() {
        val hiddenService = schedule(
            id = "bg-hidden",
            title = "Hidden service",
            kind = Schedule.KIND_LOGON,
            ignored = true,
        )
        val hiddenAutomation = schedule(id = "auto-hidden", ignored = true)
        val all = listOf(hiddenService, hiddenAutomation)
        val switchOff = scheduleListBuckets(all, query = "", showBackgroundServices = false)
        val switchOn = scheduleListBuckets(all, query = "", showBackgroundServices = true)
        assertEquals(all.map { it.id }.toSet(), switchOff.hidden.map { it.id }.toSet())
        assertEquals(all.map { it.id }.toSet(), switchOn.hidden.map { it.id }.toSet())
        assertTrue(switchOff.backgroundPaused.isEmpty())
        assertTrue(switchOn.backgroundPaused.isEmpty())
    }

    @Test
    fun `non hidden background service follows the switch only`() {
        val service = schedule(id = "bg", kind = Schedule.KIND_INTERVAL, enabled = false)
        val switchOff = scheduleListBuckets(listOf(service), "", showBackgroundServices = false)
        val switchOn = scheduleListBuckets(listOf(service), "", showBackgroundServices = true)
        assertTrue(switchOff.backgroundPaused.isEmpty())
        assertEquals(listOf(service), switchOn.backgroundPaused)
        assertTrue(switchOn.hidden.isEmpty())
    }

    @Test
    fun `restored hidden task returns to active`() {
        val hidden = schedule(id = "h", title = "Restore me", ignored = true)
        val before = scheduleListBuckets(listOf(hidden), "", showBackgroundServices = false)
        assertEquals(listOf(hidden), before.hidden)
        val restored = hidden.copy(ignored = false)
        val after = scheduleListBuckets(listOf(restored), "", showBackgroundServices = false)
        assertTrue(after.hidden.isEmpty())
        assertEquals(listOf(restored), after.active)
    }

    @Test
    fun `hidden count follows query and ignores the background switch`() {
        val hiddenMatch = schedule(id = "hm", title = "Backup", ignored = true)
        val hiddenOther = schedule(id = "ho", title = "Report", ignored = true)
        val all = listOf(hiddenMatch, hiddenOther)
        assertEquals(
            2,
            scheduleListBuckets(all, query = "", showBackgroundServices = false).hidden.size,
        )
        assertEquals(
            2,
            scheduleListBuckets(all, query = "", showBackgroundServices = true).hidden.size,
        )
        assertEquals(
            listOf(hiddenMatch),
            scheduleListBuckets(all, query = "backup", showBackgroundServices = false).hidden,
        )
    }
}
