import type { ScheduleRetimePayload } from '../store/types'
import type { ScheduleKind } from './scheduleTime'

const AT_TIME_RE = /^([01]\d|2[0-3]):[0-5]\d$/

const RETIMABLE_SCHEDULE_KINDS = ['daily', 'weekly', 'monthly', 'interval', 'once', 'logon'] as const
const MAX_LOGON_DELAY_MS = 24 * 60 * 60 * 1000
const CLOCK_FIELDS = new Set(['atTime', 'weekdays', 'monthDay'])

export function isRetimableScheduleKind(kind: ScheduleKind): boolean {
    return (RETIMABLE_SCHEDULE_KINDS as readonly string[]).includes(kind)
}

function isPlainObject(value: unknown): value is Record<string, unknown> {
    return value !== null && typeof value === 'object' && !Array.isArray(value)
}

/**
 * Validate and normalize the retime payload against the schedule kind.
 *
 * - daily/weekly/monthly: wall-clock fields (`atTime`, optional `weekdays` /
 *   `monthDay`); weekdays are deduped and sorted.
 * - once: `nextAt` epoch ms (the date and time of the single run).
 * - interval: `intervalMs` repetition period.
 * - logon: `logonDelayMs` delay after logon (0..24h).
 *
 * Inapplicable fields are rejected instead of silently dropped. Returns null
 * for any invalid shape.
 */
export function normalizeRetimePayload(
    kind: ScheduleKind,
    raw: unknown
): ScheduleRetimePayload | null {
    if (!isRetimableScheduleKind(kind)) return null
    if (!isPlainObject(raw)) return null

    if (kind === 'once') {
        if (Object.keys(raw).some((key) => key !== 'nextAt')) return null
        const nextAt = raw.nextAt
        if (!Number.isInteger(nextAt) || (nextAt as number) <= 0) return null
        return { nextAt: nextAt as number }
    }

    if (kind === 'interval') {
        if (Object.keys(raw).some((key) => key !== 'intervalMs')) return null
        const intervalMs = raw.intervalMs
        if (!Number.isInteger(intervalMs) || (intervalMs as number) <= 0) return null
        return { intervalMs: intervalMs as number }
    }

    if (kind === 'logon') {
        if (Object.keys(raw).some((key) => key !== 'logonDelayMs')) return null
        const delayMs = raw.logonDelayMs
        if (!Number.isInteger(delayMs)
            || (delayMs as number) < 0
            || (delayMs as number) > MAX_LOGON_DELAY_MS) {
            return null
        }
        return { logonDelayMs: delayMs as number }
    }

    if (Object.keys(raw).some((key) => !CLOCK_FIELDS.has(key))) return null
    const atTime = raw.atTime
    if (typeof atTime !== 'string' || !AT_TIME_RE.test(atTime)) return null

    if (kind === 'daily') {
        if (raw.weekdays !== undefined || raw.monthDay !== undefined) return null
        return { atTime }
    }

    if (kind === 'weekly') {
        if (raw.monthDay !== undefined) return null
        const weekdays = raw.weekdays
        if (!Array.isArray(weekdays) || weekdays.length === 0) return null
        if (weekdays.some((day) => !Number.isInteger(day) || day < 1 || day > 7)) return null
        return {
            atTime,
            weekdays: [...new Set(weekdays as number[])].sort((a, b) => a - b)
        }
    }

    if (raw.weekdays !== undefined) return null
    const monthDay = raw.monthDay
    if (!Number.isInteger(monthDay) || (monthDay as number) < 1 || (monthDay as number) > 31) {
        return null
    }
    return { atTime, monthDay: monthDay as number }
}
