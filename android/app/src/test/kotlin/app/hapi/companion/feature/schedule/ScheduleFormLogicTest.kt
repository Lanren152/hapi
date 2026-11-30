package app.hapi.companion.feature.schedule

import app.hapi.protocol.wire.Schedule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 新建 / 编辑任务表单（211）：类型说明、运行位置默认值与校验矩阵。
 * 纯逻辑，JVM 单测直接覆盖；UI 只负责展示。
 */
class ScheduleFormLogicTest {

    private fun errors(
        runMode: String = Schedule.RUN_MODE_REMINDER,
        triggerType: String = Schedule.TRIGGER_TIME,
        title: String = "任务",
        prompt: String = "写日报",
        time: String = "09:00",
        kind: String = Schedule.KIND_DAILY,
        weekdays: Set<Int> = emptySet(),
        monthDay: String = "1",
        runTarget: ScheduleRunTarget = ScheduleRunTarget.AUTO,
        targetSessionId: String? = null,
        upstreamId: String? = null,
    ) = scheduleFormErrors(
        runMode = runMode,
        triggerType = triggerType,
        title = title,
        prompt = prompt,
        time = time,
        kind = kind,
        weekdays = weekdays,
        monthDay = monthDay,
        runTarget = runTarget,
        targetSessionId = targetSessionId,
        upstreamId = upstreamId,
    )

    @Test
    fun `type hint switches between reminder and agent`() {
        assertEquals(
            ScheduleFormTypeHint.NOTIFY_ONLY,
            scheduleFormTypeHint(Schedule.RUN_MODE_REMINDER),
        )
        assertEquals(
            ScheduleFormTypeHint.RUNS_AGENT,
            scheduleFormTypeHint(Schedule.RUN_MODE_AGENT),
        )
        assertTrue(
            scheduleFormTypeHint(Schedule.RUN_MODE_REMINDER) !=
                scheduleFormTypeHint(Schedule.RUN_MODE_AGENT),
        )
    }

    @Test
    fun `agent prompt is required while reminder ignores it`() {
        assertTrue(errors(runMode = Schedule.RUN_MODE_AGENT, prompt = " ").promptMissing)
        assertFalse(errors(runMode = Schedule.RUN_MODE_AGENT, prompt = "写日报").promptMissing)
        assertFalse(errors(runMode = Schedule.RUN_MODE_REMINDER, prompt = "").promptMissing)
    }

    @Test
    fun `run target defaults to auto window`() {
        assertEquals(ScheduleRunTarget.AUTO, initialRunTarget(null))
        assertEquals(
            ScheduleRunTarget.AUTO,
            initialRunTarget(
                Schedule(
                    id = "s1",
                    source = Schedule.SOURCE_MANUAL,
                    title = "t",
                    kind = Schedule.KIND_DAILY,
                    enabled = true,
                    ignored = false,
                    lastResult = 0L,
                    targetSessionId = null,
                ),
            ),
        )
        assertEquals(
            ScheduleRunTarget.SESSION,
            initialRunTarget(
                Schedule(
                    id = "s1",
                    source = Schedule.SOURCE_MANUAL,
                    title = "t",
                    kind = Schedule.KIND_DAILY,
                    enabled = true,
                    ignored = false,
                    lastResult = 0L,
                    targetSessionId = "session-1",
                ),
            ),
        )
        // 自动分支不要求会话；指定会话必须选。
        assertFalse(errors().targetMissing)
        assertTrue(
            errors(
                runMode = Schedule.RUN_MODE_AGENT,
                runTarget = ScheduleRunTarget.SESSION,
                targetSessionId = null,
            ).targetMissing,
        )
        assertFalse(
            errors(
                runMode = Schedule.RUN_MODE_AGENT,
                runTarget = ScheduleRunTarget.SESSION,
                targetSessionId = "session-1",
            ).targetMissing,
        )
    }

    @Test
    fun `validation flags title time weekdays month day and upstream`() {
        assertTrue(errors(title = " ").titleMissing)
        assertTrue(errors(time = "9:00").timeInvalid)
        assertFalse(errors(time = "23:59").timeInvalid)
        assertTrue(errors(kind = Schedule.KIND_WEEKLY, weekdays = emptySet()).weekdaysMissing)
        assertFalse(
            errors(kind = Schedule.KIND_WEEKLY, weekdays = setOf(1, 3)).weekdaysMissing,
        )
        assertTrue(errors(kind = Schedule.KIND_MONTHLY, monthDay = "0").monthDayInvalid)
        assertTrue(errors(kind = Schedule.KIND_MONTHLY, monthDay = "32").monthDayInvalid)
        assertFalse(errors(kind = Schedule.KIND_MONTHLY, monthDay = "31").monthDayInvalid)
        assertTrue(
            errors(
                runMode = Schedule.RUN_MODE_AGENT,
                triggerType = Schedule.TRIGGER_AFTER,
                upstreamId = null,
            ).upstreamMissing,
        )
        assertFalse(
            errors(
                runMode = Schedule.RUN_MODE_AGENT,
                triggerType = Schedule.TRIGGER_AFTER,
                upstreamId = "upstream-1",
            ).upstreamMissing,
        )
    }

    @Test
    fun `after trigger ignores wall clock fields`() {
        val result = errors(
            runMode = Schedule.RUN_MODE_AGENT,
            triggerType = Schedule.TRIGGER_AFTER,
            time = "bad",
            kind = Schedule.KIND_WEEKLY,
            weekdays = emptySet(),
            monthDay = "99",
            upstreamId = "upstream-1",
        )
        assertFalse(result.timeInvalid)
        assertFalse(result.weekdaysMissing)
        assertFalse(result.monthDayInvalid)
        assertFalse(result.hasAny)
    }

    @Test
    fun `hasAny aggregates every failure`() {
        assertFalse(errors().hasAny)
        assertTrue(errors(title = "").hasAny)
        assertTrue(
            errors(
                runMode = Schedule.RUN_MODE_AGENT,
                prompt = "",
                runTarget = ScheduleRunTarget.SESSION,
            ).hasAny,
        )
    }
}
