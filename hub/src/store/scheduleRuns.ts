import { randomUUID } from 'node:crypto'
import type { Database } from 'bun:sqlite'
import { RoutineResultSchema, type RoutineResult } from '@hapi/protocol/routineResult'

import type { StoredScheduleRun } from './types'

export type ScheduleRunTrigger = 'schedule' | 'manual' | 'chain'
export type ScheduleRunStatus = 'running' | 'success' | 'failed' | 'timeout'

type DbRunRow = {
    id: string
    schedule_id: string
    namespace: string
    trigger: string
    status: string
    started_at: number
    finished_at: number | null
    session_id: string | null
    summary: string | null
    output_count: number | null
    output_latest_at: number | null
    error: string | null
    triggered_by_run_id: string | null
    result_json: string | null
}

const RUN_COLUMNS = `id, schedule_id, namespace, trigger, status, started_at,
    finished_at, session_id, summary, output_count, output_latest_at, error,
    triggered_by_run_id, result_json`

function parseResultJson(value: string | null): RoutineResult | null {
    if (!value) return null
    try {
        const parsed = RoutineResultSchema.safeParse(JSON.parse(value))
        return parsed.success ? parsed.data : null
    } catch {
        return null
    }
}

function toStored(row: DbRunRow): StoredScheduleRun {
    return {
        id: row.id,
        scheduleId: row.schedule_id,
        namespace: row.namespace,
        trigger: row.trigger as ScheduleRunTrigger,
        status: row.status as ScheduleRunStatus,
        startedAt: row.started_at,
        finishedAt: row.finished_at,
        sessionId: row.session_id,
        summary: row.summary,
        outputCount: row.output_count,
        outputLatestAt: row.output_latest_at,
        error: row.error,
        triggeredByRunId: row.triggered_by_run_id,
        result: parseResultJson(row.result_json)
    }
}

export function getScheduleRun(db: Database, id: string): StoredScheduleRun | null {
    const row = db.prepare(`SELECT ${RUN_COLUMNS} FROM schedule_runs WHERE id = ?`)
        .get(id) as DbRunRow | undefined
    return row ? toStored(row) : null
}

export function getRunningScheduleRun(db: Database, scheduleId: string): StoredScheduleRun | null {
    const row = db.prepare(
        `SELECT ${RUN_COLUMNS} FROM schedule_runs
         WHERE schedule_id = ? AND status = 'running'
         ORDER BY started_at DESC LIMIT 1`
    ).get(scheduleId) as DbRunRow | undefined
    return row ? toStored(row) : null
}

/**
 * Start a run unless this schedule already has one running. The partial unique
 * index is the final race guard; the transaction check gives a clean null.
 */
export function startScheduleRun(
    db: Database,
    input: {
        scheduleId: string
        namespace: string
        trigger: ScheduleRunTrigger
        startedAt: number
        sessionId?: string | null
        triggeredByRunId?: string | null
    }
): StoredScheduleRun | null {
    return db.transaction(() => {
        if (getRunningScheduleRun(db, input.scheduleId)) return null
        const id = randomUUID()
        try {
            db.prepare(
                `INSERT INTO schedule_runs (
                    id, schedule_id, namespace, trigger, status, started_at,
                    finished_at, session_id, summary, output_count, output_latest_at, error,
                    triggered_by_run_id, result_json
                 ) VALUES (?, ?, ?, ?, 'running', ?, NULL, ?, NULL, NULL, NULL, NULL, ?, NULL)`
            ).run(
                id,
                input.scheduleId,
                input.namespace,
                input.trigger,
                input.startedAt,
                input.sessionId ?? null,
                input.triggeredByRunId ?? null
            )
        } catch (error) {
            const message = error instanceof Error ? error.message : String(error)
            if (message.includes('UNIQUE constraint')) return null
            throw error
        }
        return getScheduleRun(db, id)
    })()
}

/** Record an already-finished run (Windows task completion / instant reminder). */
export function insertFinishedScheduleRun(
    db: Database,
    input: {
        scheduleId: string
        namespace: string
        trigger: ScheduleRunTrigger
        status: 'success' | 'failed' | 'timeout'
        startedAt: number
        finishedAt: number
        sessionId?: string | null
        summary?: string | null
        outputCount?: number | null
        outputLatestAt?: number | null
        error?: string | null
        triggeredByRunId?: string | null
        result?: RoutineResult | null
    }
): StoredScheduleRun | null {
    const id = randomUUID()
    try {
        db.prepare(
            `INSERT INTO schedule_runs (
                id, schedule_id, namespace, trigger, status, started_at,
                finished_at, session_id, summary, output_count, output_latest_at, error,
                triggered_by_run_id, result_json
             ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`
        ).run(
            id,
            input.scheduleId,
            input.namespace,
            input.trigger,
            input.status,
            input.startedAt,
            input.finishedAt,
            input.sessionId ?? null,
            input.summary ?? null,
            input.outputCount ?? null,
            input.outputLatestAt ?? null,
            input.error ?? null,
            input.triggeredByRunId ?? null,
            input.result ? JSON.stringify(input.result) : null
        )
    } catch (error) {
        const message = error instanceof Error ? error.message : String(error)
        if (message.includes('UNIQUE constraint')) return null
        throw error
    }
    return getScheduleRun(db, id)
}

/** Chain dedupe: this upstream run already triggered this downstream once. */
export function hasScheduleRunTriggeredBy(
    db: Database,
    scheduleId: string,
    triggeredByRunId: string
): boolean {
    const row = db.prepare(
        `SELECT 1 FROM schedule_runs
         WHERE schedule_id = ? AND triggered_by_run_id = ?
         LIMIT 1`
    ).get(scheduleId, triggeredByRunId) as { 1?: number } | undefined
    return row != null
}

export type RecentFailureCounts = {
    failedCount: number
    needsActionCount: number
}

/** Failed/timeout runs in the digest window, with silent schedules excluded from needsAction. */
export function countRecentScheduleFailures(
    db: Database,
    namespace: string,
    since: number
): RecentFailureCounts {
    const rows = db.prepare(
        `SELECT s.notify_mode AS notify_mode
         FROM schedule_runs r
         JOIN schedules s ON s.id = r.schedule_id AND s.namespace = r.namespace
         WHERE r.namespace = ?
           AND s.ignored = 0
           AND r.status IN ('failed', 'timeout')
           AND r.finished_at IS NOT NULL
           AND r.finished_at >= ?`
    ).all(namespace, since) as Array<{ notify_mode: string | null }>
    return {
        failedCount: rows.length,
        needsActionCount: rows.filter((row) => row.notify_mode !== 'silent').length
    }
}

export type FinishScheduleRunFields = {
    status: Exclude<ScheduleRunStatus, 'running'>
    finishedAt: number
    sessionId?: string | null
    summary?: string | null
    outputCount?: number | null
    outputLatestAt?: number | null
    error?: string | null
    result?: RoutineResult | null
}

/** Record the session a run actually landed in (resume may rotate the id). */
export function updateScheduleRunSession(
    db: Database,
    id: string,
    sessionId: string
): void {
    db.prepare(
        `UPDATE schedule_runs SET session_id = ? WHERE id = ? AND status = 'running'`
    ).run(sessionId, id)
}

export function finishScheduleRun(
    db: Database,
    id: string,
    fields: FinishScheduleRunFields
): StoredScheduleRun | null {
    const result = db.prepare(
        `UPDATE schedule_runs SET
            status = ?,
            finished_at = ?,
            session_id = COALESCE(?, session_id),
            summary = COALESCE(?, summary),
            output_count = COALESCE(?, output_count),
            output_latest_at = COALESCE(?, output_latest_at),
            error = COALESCE(?, error),
            result_json = ?
         WHERE id = ? AND status = 'running'`
    ).run(
        fields.status,
        fields.finishedAt,
        fields.sessionId ?? null,
        fields.summary ?? null,
        fields.outputCount ?? null,
        fields.outputLatestAt ?? null,
        fields.error ?? null,
        fields.result ? JSON.stringify(fields.result) : null,
        id
    )
    if (result.changes === 0) return null
    return getScheduleRun(db, id)
}

export function listScheduleRuns(
    db: Database,
    scheduleId: string,
    limit = 20
): StoredScheduleRun[] {
    const safeLimit = Number.isFinite(limit) ? Math.max(1, Math.min(100, Math.trunc(limit))) : 20
    const rows = db.prepare(
        `SELECT ${RUN_COLUMNS} FROM schedule_runs
         WHERE schedule_id = ?
         ORDER BY started_at DESC, id DESC
         LIMIT ?`
    ).all(scheduleId, safeLimit) as DbRunRow[]
    return rows.map(toStored)
}

/** Startup recovery: running rows older than the execution timeout become timeout. */
export function failStaleScheduleRuns(
    db: Database,
    now: number,
    timeoutMs: number
): StoredScheduleRun[] {
    const cutoff = now - timeoutMs
    const stale = db.prepare(
        `SELECT ${RUN_COLUMNS} FROM schedule_runs
         WHERE status = 'running' AND started_at < ?`
    ).all(cutoff) as DbRunRow[]
    for (const row of stale) {
        db.prepare(
            `UPDATE schedule_runs SET status = 'timeout', finished_at = ?, error = 'timeout', result_json = NULL
             WHERE id = ? AND status = 'running'`
        ).run(now, row.id)
    }
    return stale.map((row) => getScheduleRun(db, row.id)).filter(
        (row): row is StoredScheduleRun => row != null
    )
}

/**
 * A hub restart loses the in-memory pending-run map; every `running` row is
 * unrecoverable and must be closed, otherwise its partial unique index blocks
 * all future runs for the schedule.
 */
export function failAllRunningScheduleRuns(
    db: Database,
    now: number,
    error = 'interrupted'
): StoredScheduleRun[] {
    const rows = db.prepare(
        `SELECT ${RUN_COLUMNS} FROM schedule_runs WHERE status = 'running'`
    ).all() as DbRunRow[]
    for (const row of rows) {
        db.prepare(
            `UPDATE schedule_runs SET status = 'timeout', finished_at = ?, error = ?, result_json = NULL
             WHERE id = ? AND status = 'running'`
        ).run(now, error, row.id)
    }
    return rows.map((row) => getScheduleRun(db, row.id)).filter(
        (run): run is StoredScheduleRun => run != null
    )
}
