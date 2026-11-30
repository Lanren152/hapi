package app.hapi.companion.feature.schedule

import app.hapi.protocol.wire.DecryptedMessage
import app.hapi.protocol.wire.HapiJson
import app.hapi.protocol.wire.RoutineResult
import app.hapi.protocol.wire.RoutineResultChange
import app.hapi.protocol.wire.RoutineResultOutcome
import app.hapi.protocol.wire.RoutineResultStatus
import app.hapi.protocol.wire.Schedule
import app.hapi.protocol.wire.ScheduleFollowUp
import app.hapi.protocol.wire.ScheduleRecentOutput
import app.hapi.protocol.wire.ScheduleRun
import app.hapi.protocol.wire.ScheduleTargetSession
import app.hapi.protocol.wire.ScheduleUpsertRequest
import app.hapi.protocol.wire.SessionSummary
import app.hapi.protocol.wire.SessionSummaryMetadata
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

/**
 * 任务详情（207）的纯逻辑：结果卡片、回复节选、产出列表、诊断去处、
 * 运行位置与显式解绑的 wire 形状。UI 只做渲染，这些规则在这里锁死。
 */
class ScheduleDetailLogicTest {

    private fun schedule(
        id: String = "s1",
        title: String = "Test",
        source: String = Schedule.SOURCE_MANUAL,
        runMode: String? = Schedule.RUN_MODE_REMINDER,
        targetSessionId: String? = null,
        outputPath: String? = null,
        followUp: ScheduleFollowUp? = null,
        ignored: Boolean = false,
        enabled: Boolean = true,
        lastResult: Long? = null,
        lastRunAt: Long? = null,
        nextAt: Long? = null,
    ) = Schedule(
        id = id,
        source = source,
        title = title,
        runMode = runMode,
        targetSessionId = targetSessionId,
        outputPath = outputPath,
        followUp = followUp,
        ignored = ignored,
        enabled = enabled,
        lastResult = lastResult,
        lastRunAt = lastRunAt,
        nextAt = nextAt,
    )

    private fun session(
        id: String,
        updatedAt: Long = 0,
        parentSessionId: String? = null,
        routineWorkspace: Boolean = false,
        routineScheduleId: String? = null,
        lifecycleState: String? = null,
        name: String? = null,
    ) = SessionSummary(
        id = id,
        active = false,
        thinking = false,
        activeAt = 0,
        updatedAt = updatedAt,
        metadata = SessionSummaryMetadata(
            name = name,
            path = "/repo",
            parentSessionId = parentSessionId,
            routineWorkspace = routineWorkspace,
            routineScheduleId = routineScheduleId,
            lifecycleState = lifecycleState,
        ),
        metadataVersion = 0,
        agentStateVersion = 0,
        todosUpdatedAt = 0,
        todoProgress = null,
        pendingRequestsCount = 0,
        pendingRequestKinds = emptyList(),
        pendingRequests = emptyList(),
        backgroundTaskCount = 0,
        futureScheduledMessageCount = 0,
        nextScheduledAt = null,
        model = null,
        modelReasoningEffort = null,
        effort = null,
    )

    @Test
    fun `result card picks agent output then reminder`() {        assertEquals(
            ScheduleResultCard.AGENT,
            scheduleResultCard(schedule(runMode = Schedule.RUN_MODE_AGENT, targetSessionId = "x")),
        )
        assertEquals(
            ScheduleResultCard.OUTPUT,
            scheduleResultCard(schedule(source = Schedule.SOURCE_WINDOWS)),
        )
        assertEquals(
            ScheduleResultCard.OUTPUT,
            scheduleResultCard(schedule(outputPath = "/tmp/out")),
        )
        assertEquals(
            ScheduleResultCard.OUTPUT,
            scheduleResultCard(schedule(followUp = ScheduleFollowUp(reviewItems = 1))),
        )
        assertEquals(
            ScheduleResultCard.REMINDER,
            scheduleResultCard(schedule()),
        )
    }

    private fun routineResult(
        conclusion: String = "周一早盘走弱，3.40 是多空分界",
        outcome: RoutineResultOutcome? = RoutineResultOutcome.OPEN,
    ) = RoutineResult(
        v = 1,
        kind = "daily-report",
        title = "美气看板 · 晚间",
        status = RoutineResultStatus.CHANGED,
        generatedAt = "2026-11-30T18:35:00+08:00",
        conclusion = conclusion,
        change = RoutineResultChange(
            changed = true,
            from = "3.491",
            to = "3.491",
            unit = "美元/百万英热",
            summary = "多空比 48/52 调到 45/55",
        ),
        outcome = outcome,
    )

    @Test
    fun `routine result only comes from the latest successful run`() {
        val result = routineResult()
        val olderSuccess = ScheduleRun(
            id = "run-1",
            startedAt = 1,
            status = ScheduleRun.STATUS_SUCCESS,
            result = result,
        )
        val failed = ScheduleRun(
            id = "run-2",
            startedAt = 2,
            status = ScheduleRun.STATUS_FAILED,
            error = "boom",
        )
        val running = ScheduleRun(
            id = "run-3",
            startedAt = 3,
            status = ScheduleRun.STATUS_RUNNING,
            result = result,
        )

        assertEquals(result, routineResultForDisplay(listOf(olderSuccess)))
        assertNull(routineResultForDisplay(listOf(failed, olderSuccess)))
        assertNull(routineResultForDisplay(listOf(running, olderSuccess)))
        assertNull(routineResultForDisplay(listOf(olderSuccess.copy(result = null))))
    }

    @Test
    fun `run history prefers result conclusion and outcome over summary`() {
        val result = routineResult(conclusion = "report conclusion", outcome = RoutineResultOutcome.HIT)
        val withResult = ScheduleRun(
            id = "run-result",
            startedAt = 1,
            status = ScheduleRun.STATUS_SUCCESS,
            summary = "legacy summary",
            result = result,
        )
        val legacy = ScheduleRun(
            id = "run-legacy",
            startedAt = 2,
            status = ScheduleRun.STATUS_SUCCESS,
            summary = "legacy summary",
        )

        assertEquals(
            ScheduleRunHistoryContent(conclusion = "report conclusion", outcome = RoutineResultOutcome.HIT),
            scheduleRunHistoryContent(withResult),
        )
        assertEquals(
            ScheduleRunHistoryContent(fallbackSummary = "legacy summary"),
            scheduleRunHistoryContent(legacy),
        )
    }

    @Test
    fun `routine generatedAt parses offset timestamps`() {
        assertEquals(
            Instant.parse("2026-11-30T10:35:00Z").toEpochMilli(),
            routineGeneratedAtMillis("2026-11-30T18:35:00+08:00"),
        )
        assertNull(routineGeneratedAtMillis("not-a-timestamp"))
    }

    @Test
    fun `excerpt keeps six lines and adds ellipsis`() {
        val tenLines = (1..10).joinToString("\n") { "line$it" }
        val excerpt = agentReplyExcerpt(tenLines)
        assertEquals(6, excerpt?.lines()?.size)
        assertTrue(excerpt!!.endsWith("line6…"))
    }

    @Test
    fun `result text overlap ignores markdown and punctuation`() {
        assertTrue(
            resultTextsOverlap(
                "**Done**\n\nAll files copied to the output folder.",
                "Done all files copied to the output folder",
            ),
        )
        assertTrue(
            resultTextsOverlap(
                "Task completed: the daily report was generated and uploaded to the archive.",
                "Task completed: the daily report was generated",
            ),
        )
        assertTrue(
            resultTextsOverlap(
                "Report ready. Twelve rows were imported and three files were archived.",
                "Report ready. Twelve rows were imported and three files were archived successfully.",
            ),
        )
        assertFalse(
            resultTextsOverlap(
                "Report ready. Twelve rows were imported.",
                "Backup failed. The archive is locked by another process.",
            ),
        )
        // 短句不做模糊匹配，避免「完成」「失败」互相吞掉。
        assertFalse(resultTextsOverlap("Done", "Done with warnings"))
        assertFalse(resultTextsOverlap(null, "Report ready."))
    }

    @Test
    fun `excerpt caps at 300 chars`() {
        val excerpt = agentReplyExcerpt("a".repeat(400))
        assertEquals(REPLY_EXCERPT_MAX_CHARS + 1, excerpt?.length)
        assertTrue(excerpt!!.endsWith("…"))
    }

    @Test
    fun `excerpt leaves short text unchanged and strips markdown`() {
        assertEquals("plain reply", agentReplyExcerpt("plain reply"))
        assertEquals(
            "bold link code\nitem",
            agentReplyExcerpt("**bold** [link](https://example.com) `code`\n- item"),
        )
        assertNull(agentReplyExcerpt(null))
        assertNull(agentReplyExcerpt("   \n\n  "))
    }

    @Test
    fun `recent outputs render first three and tolerate missing field`() {
        val follow = ScheduleFollowUp(
            recentOutputs = (1..4).map {
                ScheduleRecentOutput(name = "f$it.txt", modifiedAt = it * 1000L, size = it * 1024L)
            },
        )
        val rows = recentOutputDisplays(
            followUp = follow,
            timeText = { "t$it" },
            sizeText = { "${it}B" },
        )
        assertEquals(3, rows.size)
        assertEquals(RecentOutputDisplay("f1.txt", "t1000", "1024B"), rows.first())
        assertTrue(recentOutputDisplays(null, { "t" }).isEmpty())
        val blank = ScheduleFollowUp(
            recentOutputs = listOf(ScheduleRecentOutput(name = "  ")),
        )
        assertTrue(recentOutputDisplays(blank, { "t" }).isEmpty())
    }

    @Test
    fun `output size formatting`() {
        assertEquals("512 B", formatOutputSize(512))
        assertEquals("2.0 KB", formatOutputSize(2048))
        assertEquals("10 KB", formatOutputSize(10 * 1024L))
        assertEquals("2.0 MB", formatOutputSize(2L * 1024 * 1024))
    }

    @Test
    fun `diagnose always goes to the task assistant`() {
        assertEquals(
            DiagnoseDestination.Butler("assistant"),
            diagnoseDestination("assistant"),
        )
        assertEquals(DiagnoseDestination.NeedsSetup, diagnoseDestination(null))
        assertEquals(DiagnoseDestination.NeedsSetup, diagnoseDestination("  "))
    }

    @Test
    fun `run target defaults to automatic and only requires a session when chosen`() {
        assertEquals(ScheduleRunTarget.AUTO, initialRunTarget(null))
        assertEquals(ScheduleRunTarget.AUTO, initialRunTarget(schedule()))
        assertEquals(
            ScheduleRunTarget.SESSION,
            initialRunTarget(schedule(targetSessionId = "s")),
        )
        assertFalse(targetSelectionMissing(ScheduleRunTarget.AUTO, null))
        assertFalse(targetSelectionMissing(ScheduleRunTarget.SESSION, "s"))
        assertTrue(targetSelectionMissing(ScheduleRunTarget.SESSION, null))
        assertTrue(targetSelectionMissing(ScheduleRunTarget.SESSION, "  "))
    }

    @Test
    fun `auto run window falls back to the first run session`() {
        val auto = schedule(runMode = Schedule.RUN_MODE_AGENT)
        val runs = listOf(
            ScheduleRun(id = "r1", startedAt = 1L, status = ScheduleRun.STATUS_SUCCESS, sessionId = "auto-1"),
        )
        assertEquals("auto-1", runWindowSessionId(auto, runs))
        assertEquals(
            "bound",
            runWindowSessionId(auto.copy(targetSessionId = "bound"), runs),
        )
        assertNull(runWindowSessionId(auto, emptyList()))
    }

    @Test
    fun `detail status reflects failure, running and missed rows`() {
        val now = 10_000_000L
        val failedRun = ScheduleRun(
            id = "r1",
            startedAt = 1L,
            status = ScheduleRun.STATUS_FAILED,
        )
        assertEquals(
            ScheduleDetailStatus.FAILED,
            scheduleDetailStatus(schedule(), listOf(failedRun), null, now),
        )
        assertEquals(
            ScheduleDetailStatus.IGNORED,
            scheduleDetailStatus(schedule(ignored = true), listOf(failedRun), null, now),
        )
        assertEquals(
            ScheduleDetailStatus.RUNNING,
            scheduleDetailStatus(schedule(), emptyList(), runningSince = 5L, serverNow = now),
        )
        assertEquals(
            ScheduleDetailStatus.SUCCESS,
            scheduleDetailStatus(
                schedule(lastResult = 0L),
                emptyList(),
                null,
                now,
            ),
        )
        assertEquals(
            ScheduleDetailStatus.NEEDS_ATTENTION,
            scheduleDetailStatus(
                schedule(nextAt = now - Schedule.MISSED_GRACE_MS - 1),
                emptyList(),
                null,
                now,
            ),
        )
    }

    @Test
    fun `latest agent text reads the run window output message`() {
        // 真实 run 窗口的回复形状：role=agent / type=output / data.type=assistant。
        val reply = HapiJson.decodeFromString<DecryptedMessage>(
            """
            {"id":"b3","seq":2,"content":{"role":"agent","content":{"type":"output",
            "data":{"type":"assistant","isSidechain":false,
            "message":{"role":"assistant","content":[{"type":"text","text":"OK"}]}}}},
            "createdAt":1}
            """.trimIndent(),
        )
        val event = HapiJson.decodeFromString<DecryptedMessage>(
            """
            {"id":"e4","seq":4,"content":{"role":"agent","content":{"type":"event",
            "data":{"type":"ready"}}},"createdAt":2}
            """.trimIndent(),
        )
        assertEquals("OK", latestAgentText(listOf(reply, event)))
        assertEquals("OK", latestAgentText(listOf(reply, event), since = 1))
        assertNull(latestAgentText(listOf(reply, event), since = 2))
        assertNull(latestAgentText(listOf(event)))
        assertNull(latestAgentText(emptyList()))
    }

    @Test
    fun `routine workspace resolves by schedule id and direct children sort newest first`() {
        val workspace = session(
            "workspace",
            routineWorkspace = true,
            routineScheduleId = "s1",
            name = "Auto window",
        )
        val sessions = listOf(
            workspace,
            session("other", routineWorkspace = true, routineScheduleId = "s2"),
            session("older", updatedAt = 10, parentSessionId = "workspace"),
            session("newer", updatedAt = 20, parentSessionId = "workspace"),
            session("archived", updatedAt = 30, parentSessionId = "workspace", lifecycleState = "archived"),
            session("grandchild", updatedAt = 40, parentSessionId = "newer"),
        )

        assertEquals("workspace", routineWorkspaceForSchedule("s1", sessions)?.id)
        assertEquals(
            listOf("archived", "newer", "older"),
            routineChildTasks(workspace, sessions).map { it.id },
        )
        assertEquals(2, routineChildTaskCount(workspace, sessions))
        assertEquals(
            "workspace",
            detailWindowSessionId(schedule(targetSessionId = "target"), emptyList(), sessions),
        )
    }

    @Test
    fun `routine workspace falls back to target session when list omits schedule id`() {
        val workspace = session("workspace", routineWorkspace = true, name = "Auto window")
        val schedule = schedule(targetSessionId = "workspace")

        assertEquals("workspace", routineWorkspaceForSchedule(schedule.id, listOf(workspace), "workspace")?.id)
        assertEquals("workspace", detailWindowSessionId(schedule, emptyList(), listOf(workspace)))
    }

    @Test
    fun `missing routine marker falls back to existing target window`() {
        val schedule = schedule(targetSessionId = "target")
        assertNull(routineWorkspaceForSchedule(schedule.id, emptyList()))
        assertTrue(routineChildTasks(null, emptyList()).isEmpty())
        assertEquals("target", detailWindowSessionId(schedule, emptyList(), emptyList()))
    }

    @Test
    fun `upsert request can explicitly clear the target session`() {
        fun body(target: ScheduleTargetSession?): String = HapiJson.encodeToString(
            ScheduleUpsertRequest(
                title = "t",
                kind = Schedule.KIND_DAILY,
                timezone = "UTC",
                runMode = Schedule.RUN_MODE_AGENT,
                prompt = "p",
                targetSessionId = target,
            ),
        )

        assertTrue(body(ScheduleTargetSession.Clear).contains("\"targetSessionId\":null"))
        assertFalse(body(null).contains("targetSessionId"))
        assertTrue(
            body(ScheduleTargetSession.Session("abc")).contains("\"targetSessionId\":\"abc\""),
        )
    }
}
