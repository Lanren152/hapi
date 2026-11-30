import type { Store } from '../store'
import type { StoredSchedule } from '../store/types'
import type { SyncEvent } from '@hapi/protocol/types'
import {
    computeNextAt,
    hubTimeZone,
    localDateKey,
    localHour
} from './scheduleTime'

/** Hub restart catch-up window: fire once if the due time is this recent. */
export const SCHEDULE_CATCH_UP_MS = 15 * 60 * 1000
/** Daily digest local hour (hub timezone). */
export const SCHEDULE_DIGEST_HOUR = 8
/** Failure counts cover the last 24h, independent of the local calendar day. */
export const SCHEDULE_DIGEST_FAILURE_WINDOW_MS = 24 * 60 * 60 * 1000

export type ScheduleTickResult = {
    fired: number
    missed: number
}

function nextAtForManual(schedule: StoredSchedule, now: number): number | null {
    if (schedule.source !== 'manual') return null
    return computeNextAt({
        kind: schedule.kind,
        atTime: schedule.atTime,
        weekdays: schedule.weekdays,
        monthDay: schedule.monthDay,
        intervalMs: schedule.intervalMs,
        timezone: schedule.timezone
    }, now)
}

/**
 * One due sweep. Fire-once CAS; overdue beyond the catch-up window is marked
 * missed (last_fired_at stamped, no event) so a hub restart cannot replay a
 * pile of stale reminders.
 */
export function tickDueSchedules(
    store: Store,
    now: number,
    emit: (event: SyncEvent) => void,
    onAgentDue?: (schedule: StoredSchedule) => void
): ScheduleTickResult {
    let fired = 0
    let missed = 0
    for (const schedule of store.schedules.listDue(now)) {
        try {
            const dueAt = schedule.nextAt
            if (dueAt == null) continue
            const overdueBy = now - dueAt
            if (overdueBy > SCHEDULE_CATCH_UP_MS) {
                if (store.schedules.markMissed(schedule.id, now, nextAtForManual(schedule, now))) {
                    missed += 1
                }
                continue
            }

            const nextAt = nextAtForManual(schedule, now)
            if (!store.schedules.markFired(schedule.id, now, nextAt)) continue
            fired += 1
            if (schedule.runMode === 'agent') {
                // Agent routines start a run instead of a reminder notification.
                onAgentDue?.(schedule)
                continue
            }
            emit({
                type: 'schedule-due',
                namespace: schedule.namespace,
                id: schedule.id,
                title: schedule.title,
                dueAt,
                source: schedule.source
            })
        } catch (error) {
            // One malformed row (or a bad stored timezone) must not stop the
            // sweep for every other namespace.
            console.warn('[schedule-tick] failed to process schedule', {
                id: schedule.id,
                namespace: schedule.namespace,
                error: error instanceof Error ? error.message : String(error)
            })
        }
    }
    return { fired, missed }
}

/**
 * Once per local day per namespace, during the 08:00 local hour. In-memory
 * only: a hub restart inside that hour may emit the digest once more
 * (documented risk). Starting the hub after 09:00 skips that day's digest.
 */
export function tickScheduleDigest(
    store: Store,
    now: number,
    lastDigestDateByNamespace: Map<string, string>,
    emit: (event: SyncEvent) => void
): boolean {
    const zone = hubTimeZone()
    if (localHour(now, zone) !== SCHEDULE_DIGEST_HOUR) return false
    const date = localDateKey(now, zone)
    const schedules = store.schedules.listAllEnabled()
    const byNamespace = new Map<string, StoredSchedule[]>()
    for (const schedule of schedules) {
        // Ignored rows are intentionally parked: no digest contribution and,
        // if everything in a namespace is parked, no digest event at all.
        if (schedule.ignored) continue
        const list = byNamespace.get(schedule.namespace)
        if (list) list.push(schedule)
        else byNamespace.set(schedule.namespace, [schedule])
    }

    let emitted = false
    for (const [namespace, list] of byNamespace) {
        if (lastDigestDateByNamespace.get(namespace) === date) continue
        const today = list.filter((schedule) =>
            (schedule.nextAt != null && localDateKey(schedule.nextAt, zone) === date)
            || (schedule.lastFiredAt != null && localDateKey(schedule.lastFiredAt, zone) === date)
        )
        const todayCount = today.length
        const silentCount = today.filter((schedule) => schedule.notifyMode === 'silent').length
        const failures = store.scheduleRuns.countRecentFailures(
            namespace,
            now - SCHEDULE_DIGEST_FAILURE_WINDOW_MS
        )
        const next = list
            .filter((schedule): schedule is StoredSchedule & { nextAt: number } =>
                schedule.nextAt != null && schedule.nextAt >= now
            )
            .sort((a, b) => a.nextAt - b.nextAt)[0]
        emit({
            type: 'schedule-digest',
            namespace,
            date,
            count: todayCount,
            silentCount,
            failedCount: failures.failedCount,
            needsActionCount: failures.needsActionCount,
            ...(next ? { nextId: next.id, nextTitle: next.title, nextAt: next.nextAt } : {})
        })
        lastDigestDateByNamespace.set(namespace, date)
        emitted = true
    }

    // Drop yesterday's keys so a long-lived hub does not grow this map.
    for (const [namespace, value] of lastDigestDateByNamespace) {
        if (value !== date) lastDigestDateByNamespace.delete(namespace)
    }
    return emitted
}
