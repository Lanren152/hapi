import { randomUUID } from 'node:crypto'
import type { Database } from 'bun:sqlite'

import type {
    ScheduleCommandAction,
    ScheduleCommandPayload,
    ScheduleCommandResult,
    ScheduleCommandStatus,
    StoredScheduleCommand
} from './types'

/** The PC collector must answer a command within this window. */
export const SCHEDULE_COMMAND_TIMEOUT_MS = 15 * 60 * 1000
export const SCHEDULE_COMMAND_TIMEOUT_MESSAGE = '电脑端 15 分钟未响应'

type DbCommandRow = {
    id: string
    namespace: string
    schedule_id: string
    action: string
    status: string
    requested_via: string | null
    created_at: number
    dispatched_at: number | null
    finished_at: number | null
    result: string | null
    payload: string | null
}

const COMMAND_COLUMNS = `id, namespace, schedule_id, action, status, requested_via,
    created_at, dispatched_at, finished_at, result, payload`

function parseResult(value: string | null): ScheduleCommandResult | null {
    if (value == null || value === '') return null
    try {
        const parsed = JSON.parse(value) as unknown
        if (parsed !== null && typeof parsed === 'object' && !Array.isArray(parsed)) {
            return parsed as ScheduleCommandResult
        }
        return { message: String(parsed) }
    } catch {
        return { message: value }
    }
}

function parsePayload(value: string | null): ScheduleCommandPayload | null {
    if (value == null || value === '') return null
    try {
        const parsed = JSON.parse(value) as unknown
        if (parsed !== null && typeof parsed === 'object' && !Array.isArray(parsed)) {
            return parsed as ScheduleCommandPayload
        }
        return null
    } catch {
        return null
    }
}

function toStored(row: DbCommandRow): StoredScheduleCommand {
    return {
        id: row.id,
        namespace: row.namespace,
        scheduleId: row.schedule_id,
        action: row.action as ScheduleCommandAction,
        status: row.status as ScheduleCommandStatus,
        requestedVia: row.requested_via,
        createdAt: row.created_at,
        dispatchedAt: row.dispatched_at,
        finishedAt: row.finished_at,
        result: parseResult(row.result),
        payload: parsePayload(row.payload)
    }
}

export function getScheduleCommand(
    db: Database,
    id: string,
    namespace: string
): StoredScheduleCommand | null {
    const row = db.prepare(
        `SELECT ${COMMAND_COLUMNS} FROM schedule_commands WHERE id = ? AND namespace = ?`
    ).get(id, namespace) as DbCommandRow | undefined
    return row ? toStored(row) : null
}

/**
 * Enqueue one command. A pending/dispatched command for the same schedule and
 * action is reused instead of stacking duplicates.
 */
export function createScheduleCommand(
    db: Database,
    input: {
        namespace: string
        scheduleId: string
        action: ScheduleCommandAction
        payload?: ScheduleCommandPayload | null
        requestedVia: string | null
        now: number
    }
): { command: StoredScheduleCommand; deduped: boolean } {
    return db.transaction(() => {
        const existing = db.prepare(
            `SELECT ${COMMAND_COLUMNS} FROM schedule_commands
             WHERE schedule_id = ? AND action = ? AND status IN ('pending', 'dispatched')
             ORDER BY created_at ASC, id ASC LIMIT 1`
        ).get(input.scheduleId, input.action) as DbCommandRow | undefined
        if (existing) {
            return { command: toStored(existing), deduped: true }
        }
        const id = randomUUID()
        db.prepare(
            `INSERT INTO schedule_commands (
                id, namespace, schedule_id, action, status, requested_via,
                created_at, dispatched_at, finished_at, result, payload
             ) VALUES (?, ?, ?, ?, 'pending', ?, ?, NULL, NULL, NULL, ?)`
        ).run(
            id,
            input.namespace,
            input.scheduleId,
            input.action,
            input.requestedVia,
            input.now,
            input.payload == null ? null : JSON.stringify(input.payload)
        )
        const created = getScheduleCommand(db, id, input.namespace)
        if (!created) throw new Error('schedule command insert failed')
        return { command: created, deduped: false }
    })()
}

export type ClaimedScheduleCommand = {
    id: string
    namespace: string
    scheduleId: string
    action: ScheduleCommandAction
    payload: ScheduleCommandPayload | null
    externalId: string | null
    taskPath: string | null
    taskName: string | null
    createdAt: number
}

const CLAIM_COLUMNS = `c.id AS id, c.namespace AS namespace, c.schedule_id AS schedule_id,
    c.action AS action, c.payload AS payload, c.created_at AS created_at,
    s.external_id AS external_id, s.task_path AS task_path, s.task_name AS task_name`

type DbClaimRow = {
    id: string
    namespace: string
    schedule_id: string
    action: string
    payload: string | null
    created_at: number
    external_id: string | null
    task_path: string | null
    task_name: string | null
}

function toClaimed(row: DbClaimRow): ClaimedScheduleCommand {
    return {
        id: row.id,
        namespace: row.namespace,
        scheduleId: row.schedule_id,
        action: row.action as ScheduleCommandAction,
        payload: parsePayload(row.payload),
        externalId: row.external_id,
        taskPath: row.task_path,
        taskName: row.task_name,
        createdAt: row.created_at
    }
}

/**
 * PC collector poll. Pending rows in this namespace are atomically flipped to
 * dispatched before they are returned, so a second poll cannot run them again.
 */
export function claimScheduleCommands(
    db: Database,
    namespace: string,
    status: ScheduleCommandStatus,
    limit: number,
    now: number
): ClaimedScheduleCommand[] {
    const safeLimit = Number.isFinite(limit) ? Math.max(1, Math.min(100, Math.trunc(limit))) : 50
    return db.transaction(() => {
        if (status !== 'pending') {
            const rows = db.prepare(
                `SELECT ${CLAIM_COLUMNS}
                 FROM schedule_commands c
                 JOIN schedules s ON s.id = c.schedule_id
                 WHERE c.namespace = ? AND c.status = ?
                 ORDER BY c.created_at ASC, c.id ASC LIMIT ?`
            ).all(namespace, status, safeLimit) as DbClaimRow[]
            return rows.map(toClaimed)
        }

        const pending = db.prepare(
            `SELECT id FROM schedule_commands
             WHERE namespace = ? AND status = 'pending'
             ORDER BY created_at ASC, id ASC LIMIT ?`
        ).all(namespace, safeLimit) as Array<{ id: string }>
        const claimed: ClaimedScheduleCommand[] = []
        for (const row of pending) {
            const result = db.prepare(
                `UPDATE schedule_commands SET status = 'dispatched', dispatched_at = ?
                 WHERE id = ? AND namespace = ? AND status = 'pending'`
            ).run(now, row.id, namespace)
            if (result.changes === 0) continue
            const joined = db.prepare(
                `SELECT ${CLAIM_COLUMNS}
                 FROM schedule_commands c
                 JOIN schedules s ON s.id = c.schedule_id
                 WHERE c.id = ?`
            ).get(row.id) as DbClaimRow | undefined
            if (joined) claimed.push(toClaimed(joined))
        }
        return claimed
    })()
}

export type FinishScheduleCommandOutcome =
    | { outcome: 'not-found' }
    | { outcome: 'already-finished'; command: StoredScheduleCommand }
    | { outcome: 'finished'; command: StoredScheduleCommand; scheduleChanged: boolean }

/** Terminal result from the collector; enable/disable also mirrors enabled. */
export function finishScheduleCommand(
    db: Database,
    input: {
        namespace: string
        id: string
        status: 'done' | 'failed'
        result: ScheduleCommandResult | null
        now: number
    }
): FinishScheduleCommandOutcome {
    return db.transaction((): FinishScheduleCommandOutcome => {
        const existing = getScheduleCommand(db, input.id, input.namespace)
        if (!existing) return { outcome: 'not-found' }
        if (existing.status === 'done' || existing.status === 'failed') {
            return { outcome: 'already-finished', command: existing }
        }

        const resultText = input.result != null ? JSON.stringify(input.result) : null
        const updated = db.prepare(
            `UPDATE schedule_commands
             SET status = ?, finished_at = ?, result = ?
             WHERE id = ? AND namespace = ? AND status IN ('pending', 'dispatched')`
        ).run(input.status, input.now, resultText, input.id, input.namespace)
        if (updated.changes === 0) {
            const current = getScheduleCommand(db, input.id, input.namespace)
            return current
                ? { outcome: 'already-finished', command: current }
                : { outcome: 'not-found' }
        }

        let scheduleChanged = false
        if (input.status === 'done'
            && (existing.action === 'enable' || existing.action === 'disable')) {
            const enabled = existing.action === 'enable' ? 1 : 0
            const mirrored = db.prepare(
                `UPDATE schedules SET enabled = ?, updated_at = ?
                 WHERE id = ? AND namespace = ?`
            ).run(enabled, input.now, existing.scheduleId, input.namespace)
            scheduleChanged = mirrored.changes > 0
        }

        const command = getScheduleCommand(db, input.id, input.namespace)
        if (!command) return { outcome: 'not-found' }
        return { outcome: 'finished', command, scheduleChanged }
    })()
}

/**
 * pending/dispatched older than the timeout become failed. Returns the rows
 * that actually transitioned so the engine can emit one event per row.
 */
export function failStaleScheduleCommands(
    db: Database,
    now: number,
    timeoutMs: number = SCHEDULE_COMMAND_TIMEOUT_MS
): StoredScheduleCommand[] {
    const cutoff = now - timeoutMs
    return db.transaction(() => {
        const rows = db.prepare(
            `SELECT id FROM schedule_commands
             WHERE (status = 'pending' AND created_at < ?)
                OR (status = 'dispatched' AND COALESCE(dispatched_at, created_at) < ?)`
        ).all(cutoff, cutoff) as Array<{ id: string }>
        const resultText = JSON.stringify({
            code: 'timeout',
            message: SCHEDULE_COMMAND_TIMEOUT_MESSAGE
        })
        const failed: StoredScheduleCommand[] = []
        for (const row of rows) {
            const updated = db.prepare(
                `UPDATE schedule_commands
                 SET status = 'failed', finished_at = ?, result = ?
                 WHERE id = ? AND status IN ('pending', 'dispatched')`
            ).run(now, resultText, row.id)
            if (updated.changes === 0) continue
            const command = db.prepare(
                `SELECT ${COMMAND_COLUMNS} FROM schedule_commands WHERE id = ?`
            ).get(row.id) as DbCommandRow | undefined
            if (command) failed.push(toStored(command))
        }
        return failed
    })()
}

export function listScheduleCommands(
    db: Database,
    scheduleId: string,
    limit = 20
): StoredScheduleCommand[] {
    const safeLimit = Number.isFinite(limit) ? Math.max(1, Math.min(100, Math.trunc(limit))) : 20
    const rows = db.prepare(
        `SELECT ${COMMAND_COLUMNS} FROM schedule_commands
         WHERE schedule_id = ?
         ORDER BY created_at DESC, id DESC
         LIMIT ?`
    ).all(scheduleId, safeLimit) as DbCommandRow[]
    return rows.map(toStored)
}
