import { randomUUID } from 'node:crypto'
import type { Database } from 'bun:sqlite'

import type { FileTriggerEvent, StoredFileTrigger } from './types'

export const FILE_TRIGGER_EVENTS: readonly FileTriggerEvent[] = ['created', 'modified', 'deleted']

export type FileTriggerInput = {
    path: string
    pattern?: string
    events?: FileTriggerEvent[]
    debounceMs?: number
    enabled?: boolean
}

type DbFileTriggerRow = {
    id: string
    namespace: string
    schedule_id: string
    path: string
    pattern: string
    events: string
    debounce_ms: number
    enabled: number
    created_at: number
    updated_at: number
}

const TRIGGER_COLUMNS = `id, namespace, schedule_id, path, pattern, events,
    debounce_ms, enabled, created_at, updated_at`

function normalizeEvents(events: FileTriggerEvent[] | undefined): FileTriggerEvent[] {
    const selected = events && events.length > 0 ? events : [...FILE_TRIGGER_EVENTS]
    return [...new Set(selected)].sort()
}

function toStored(row: DbFileTriggerRow): StoredFileTrigger {
    return {
        id: row.id,
        namespace: row.namespace,
        scheduleId: row.schedule_id,
        path: row.path,
        pattern: row.pattern,
        events: row.events.split(',').filter((event): event is FileTriggerEvent =>
            (FILE_TRIGGER_EVENTS as readonly string[]).includes(event)
        ).sort(),
        debounceMs: row.debounce_ms,
        enabled: row.enabled === 1,
        createdAt: row.created_at,
        updatedAt: row.updated_at
    }
}

export function getFileTriggerBySchedule(
    db: Database,
    namespace: string,
    scheduleId: string
): StoredFileTrigger | null {
    const row = db.prepare(
        `SELECT ${TRIGGER_COLUMNS} FROM file_triggers
         WHERE namespace = ? AND schedule_id = ?`
    ).get(namespace, scheduleId) as DbFileTriggerRow | undefined
    return row ? toStored(row) : null
}

export function getFileTriggerById(
    db: Database,
    namespace: string,
    id: string
): StoredFileTrigger | null {
    const row = db.prepare(
        `SELECT ${TRIGGER_COLUMNS} FROM file_triggers
         WHERE namespace = ? AND id = ?`
    ).get(namespace, id) as DbFileTriggerRow | undefined
    return row ? toStored(row) : null
}

export function upsertFileTrigger(
    db: Database,
    namespace: string,
    scheduleId: string,
    input: FileTriggerInput,
    now: number = Date.now()
): StoredFileTrigger {
    const events = normalizeEvents(input.events).join(',')
    const pattern = input.pattern?.trim() || '*'
    const debounceMs = input.debounceMs ?? 5_000
    const enabled = input.enabled === false ? 0 : 1
    const path = input.path.trim()
    return db.transaction(() => {
        const existing = getFileTriggerBySchedule(db, namespace, scheduleId)
        if (existing) {
            db.prepare(
                `UPDATE file_triggers SET
                    path = ?, pattern = ?, events = ?, debounce_ms = ?, enabled = ?, updated_at = ?
                 WHERE id = ? AND namespace = ?`
            ).run(path, pattern, events, debounceMs, enabled, now, existing.id, namespace)
            return getFileTriggerById(db, namespace, existing.id)!
        }
        const id = randomUUID()
        db.prepare(
            `INSERT INTO file_triggers (
                id, namespace, schedule_id, path, pattern, events,
                debounce_ms, enabled, created_at, updated_at
             ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`
        ).run(id, namespace, scheduleId, path, pattern, events, debounceMs, enabled, now, now)
        return getFileTriggerById(db, namespace, id)!
    })()
}

export function deleteFileTrigger(
    db: Database,
    namespace: string,
    scheduleId: string
): boolean {
    const result = db.prepare(
        `DELETE FROM file_triggers WHERE namespace = ? AND schedule_id = ?`
    ).run(namespace, scheduleId)
    return result.changes > 0
}

export function listEnabledFileTriggers(
    db: Database,
    namespace: string
): StoredFileTrigger[] {
    const rows = db.prepare(
        `SELECT ${TRIGGER_COLUMNS} FROM file_triggers
         WHERE namespace = ? AND enabled = 1
         ORDER BY updated_at DESC, id ASC`
    ).all(namespace) as DbFileTriggerRow[]
    return rows.map(toStored)
}
