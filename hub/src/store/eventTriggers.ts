import { randomUUID } from 'node:crypto'
import type { Database } from 'bun:sqlite'

import type { EventLogLevel, StoredEventTrigger } from './types'

export const EVENT_LOG_LEVELS: readonly EventLogLevel[] = [
    'critical',
    'error',
    'warning',
    'information',
    'verbose'
]

export type EventTriggerInput = {
    logName?: string
    provider?: string
    eventId?: number
    level?: EventLogLevel
    cooldownMs?: number
    enabled?: boolean
}

type DbEventTriggerRow = {
    id: string
    namespace: string
    schedule_id: string
    log_name: string
    provider: string | null
    event_id: number | null
    level: string | null
    cooldown_ms: number
    enabled: number
    created_at: number
    updated_at: number
}

const TRIGGER_COLUMNS = `id, namespace, schedule_id, log_name, provider, event_id,
    level, cooldown_ms, enabled, created_at, updated_at`

function toStored(row: DbEventTriggerRow): StoredEventTrigger {
    return {
        id: row.id,
        namespace: row.namespace,
        scheduleId: row.schedule_id,
        logName: row.log_name,
        provider: row.provider,
        eventId: row.event_id,
        level: (EVENT_LOG_LEVELS as readonly string[]).includes(row.level ?? '')
            ? row.level as EventLogLevel
            : null,
        cooldownMs: row.cooldown_ms,
        enabled: row.enabled === 1,
        createdAt: row.created_at,
        updatedAt: row.updated_at
    }
}

export function getEventTriggerBySchedule(
    db: Database,
    namespace: string,
    scheduleId: string
): StoredEventTrigger | null {
    const row = db.prepare(
        `SELECT ${TRIGGER_COLUMNS} FROM event_triggers
         WHERE namespace = ? AND schedule_id = ?`
    ).get(namespace, scheduleId) as DbEventTriggerRow | undefined
    return row ? toStored(row) : null
}

export function getEventTriggerById(
    db: Database,
    namespace: string,
    id: string
): StoredEventTrigger | null {
    const row = db.prepare(
        `SELECT ${TRIGGER_COLUMNS} FROM event_triggers
         WHERE namespace = ? AND id = ?`
    ).get(namespace, id) as DbEventTriggerRow | undefined
    return row ? toStored(row) : null
}

export function upsertEventTrigger(
    db: Database,
    namespace: string,
    scheduleId: string,
    input: EventTriggerInput,
    now: number = Date.now()
): StoredEventTrigger {
    const logName = input.logName?.trim() || 'Application'
    const provider = input.provider?.trim() || null
    const eventId = input.eventId ?? null
    const level = input.level ?? null
    const cooldownMs = input.cooldownMs ?? 60_000
    const enabled = input.enabled === false ? 0 : 1
    return db.transaction(() => {
        const existing = getEventTriggerBySchedule(db, namespace, scheduleId)
        if (existing) {
            db.prepare(
                `UPDATE event_triggers SET
                    log_name = ?, provider = ?, event_id = ?, level = ?,
                    cooldown_ms = ?, enabled = ?, updated_at = ?
                 WHERE id = ? AND namespace = ?`
            ).run(logName, provider, eventId, level, cooldownMs, enabled, now, existing.id, namespace)
            return getEventTriggerById(db, namespace, existing.id)!
        }
        const id = randomUUID()
        db.prepare(
            `INSERT INTO event_triggers (
                id, namespace, schedule_id, log_name, provider, event_id,
                level, cooldown_ms, enabled, created_at, updated_at
             ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`
        ).run(
            id,
            namespace,
            scheduleId,
            logName,
            provider,
            eventId,
            level,
            cooldownMs,
            enabled,
            now,
            now
        )
        return getEventTriggerById(db, namespace, id)!
    })()
}

export function deleteEventTrigger(
    db: Database,
    namespace: string,
    scheduleId: string
): boolean {
    const result = db.prepare(
        `DELETE FROM event_triggers WHERE namespace = ? AND schedule_id = ?`
    ).run(namespace, scheduleId)
    return result.changes > 0
}

export function listEnabledEventTriggers(
    db: Database,
    namespace: string
): StoredEventTrigger[] {
    const rows = db.prepare(
        `SELECT ${TRIGGER_COLUMNS} FROM event_triggers
         WHERE namespace = ? AND enabled = 1
         ORDER BY updated_at DESC, id ASC`
    ).all(namespace) as DbEventTriggerRow[]
    return rows.map(toStored)
}
