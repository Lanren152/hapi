/**
 * Pure schedule timing helpers (hub-side clock).
 *
 * Schedules store a local wall-clock (`atTime` / `weekdays` / `month_day`) plus
 * an IANA timezone. The hub computes `next_at`; clients never do timezone math.
 */

export const MANUAL_SCHEDULE_KINDS = ['daily', 'weekly', 'monthly', 'interval'] as const
export const SCHEDULE_KINDS = [...MANUAL_SCHEDULE_KINDS, 'logon', 'once'] as const
export type ManualScheduleKind = (typeof MANUAL_SCHEDULE_KINDS)[number]
export type ScheduleKind = (typeof SCHEDULE_KINDS)[number]

export function isManualScheduleKind(kind: ScheduleKind): kind is ManualScheduleKind {
    return (MANUAL_SCHEDULE_KINDS as readonly string[]).includes(kind)
}

export type ScheduleTiming = {
    kind: ScheduleKind
    atTime?: string | null
    weekdays?: string | null
    monthDay?: number | null
    intervalMs?: number | null
    timezone: string
}

export class ScheduleTimingError extends Error {
    constructor(message: string) {
        super(message)
        this.name = 'ScheduleTimingError'
    }
}

const AT_TIME_RE = /^([01]\d|2[0-3]):([0-5]\d)$/

export function isValidTimeZone(timezone: string): boolean {
    if (!timezone.trim()) return false
    try {
        new Intl.DateTimeFormat('en-US', { timeZone: timezone }).format(0)
        return true
    } catch {
        return false
    }
}

export function parseAtTime(value: string | null | undefined): { hour: number; minute: number } | null {
    if (value == null || value === '') return null
    const match = AT_TIME_RE.exec(value)
    if (!match) return null
    return { hour: Number(match[1]), minute: Number(match[2]) }
}

/** Parse `'1,2,3,4,5'` into unique ISO weekdays (1=Mon..7=Sun). */
export function parseWeekdays(value: string | null | undefined): number[] {
    if (value == null || value.trim() === '') return []
    const parts = value.split(',').map((part) => Number(part.trim()))
    if (parts.some((day) => !Number.isInteger(day) || day < 1 || day > 7)) {
        throw new ScheduleTimingError('weekdays must be ISO days 1..7')
    }
    return [...new Set(parts)].sort((a, b) => a - b)
}

export function normalizeWeekdays(value: string | null | undefined): string | null {
    const days = parseWeekdays(value)
    return days.length > 0 ? days.join(',') : null
}

export function assertScheduleTiming(timing: ScheduleTiming): void {
    if (!isValidTimeZone(timing.timezone)) {
        throw new ScheduleTimingError('timezone must be a valid IANA zone')
    }

    const atTime = timing.atTime ?? null
    const weekdays = timing.weekdays ?? null
    const monthDay = timing.monthDay ?? null
    const intervalMs = timing.intervalMs ?? null

    if (timing.kind === 'logon' || timing.kind === 'once') {
        // Read-only Windows mirror kinds: the collector owns nextAt. Any
        // timing fields the collector happens to include are ignored.
        return
    }

    if (timing.kind !== 'interval' && !parseAtTime(atTime)) {
        throw new ScheduleTimingError('atTime must be HH:MM')
    }
    if (timing.kind === 'weekly' && parseWeekdays(weekdays).length === 0) {
        throw new ScheduleTimingError('weekly schedules require weekdays')
    }
    if (timing.kind === 'monthly') {
        if (monthDay == null || !Number.isInteger(monthDay) || monthDay < 1 || monthDay > 31) {
            throw new ScheduleTimingError('monthly schedules require monthDay 1..31')
        }
    }
    if (timing.kind === 'interval') {
        if (intervalMs == null || !Number.isInteger(intervalMs) || intervalMs <= 0) {
            throw new ScheduleTimingError('interval schedules require a positive intervalMs')
        }
        if (atTime != null || weekdays != null || monthDay != null) {
            throw new ScheduleTimingError('interval schedules only accept intervalMs')
        }
    }

    if (timing.kind !== 'weekly' && weekdays != null) {
        throw new ScheduleTimingError('weekdays only apply to weekly schedules')
    }
    if (timing.kind !== 'monthly' && monthDay != null) {
        throw new ScheduleTimingError('monthDay only applies to monthly schedules')
    }
    if (timing.kind !== 'interval' && intervalMs != null) {
        throw new ScheduleTimingError('intervalMs only applies to interval schedules')
    }
}

type LocalParts = {
    year: number
    month: number
    day: number
    hour: number
    minute: number
    second: number
}

function localParts(epochMs: number, timeZone: string): LocalParts {
    const formatter = new Intl.DateTimeFormat('en-CA', {
        timeZone,
        year: 'numeric',
        month: '2-digit',
        day: '2-digit',
        hour: '2-digit',
        minute: '2-digit',
        second: '2-digit',
        hourCycle: 'h23'
    })
    const values: Record<string, string> = {}
    for (const part of formatter.formatToParts(new Date(epochMs))) {
        if (part.type !== 'literal') values[part.type] = part.value
    }
    return {
        year: Number(values.year),
        month: Number(values.month),
        day: Number(values.day),
        hour: Number(values.hour),
        minute: Number(values.minute),
        second: Number(values.second)
    }
}

function zoneOffsetMs(epochMs: number, timeZone: string): number {
    const parts = localParts(epochMs, timeZone)
    const asUtc = Date.UTC(
        parts.year,
        parts.month - 1,
        parts.day,
        parts.hour,
        parts.minute,
        parts.second
    )
    return asUtc - epochMs
}

/** Convert a wall-clock in `timeZone` to epoch ms; handles DST offsets iteratively. */
function zonedEpoch(
    timeZone: string,
    year: number,
    month: number,
    day: number,
    hour: number,
    minute: number
): number {
    const base = Date.UTC(year, month - 1, day, hour, minute, 0)
    let candidate = base
    for (let i = 0; i < 3; i++) {
        const offset = zoneOffsetMs(candidate, timeZone)
        const next = base - offset
        if (next === candidate) break
        candidate = next
    }
    return candidate
}

function addDays(parts: LocalParts, days: number): LocalParts {
    const date = new Date(Date.UTC(parts.year, parts.month - 1, parts.day + days))
    return {
        year: date.getUTCFullYear(),
        month: date.getUTCMonth() + 1,
        day: date.getUTCDate(),
        hour: parts.hour,
        minute: parts.minute,
        second: parts.second
    }
}

function isoWeekday(parts: LocalParts): number {
    const jsDay = new Date(Date.UTC(parts.year, parts.month - 1, parts.day)).getUTCDay()
    return ((jsDay + 6) % 7) + 1
}

function daysInMonth(year: number, month: number): number {
    return new Date(Date.UTC(year, month, 0)).getUTCDate()
}

/**
 * Compute the first occurrence strictly after `from`.
 *
 * Monthly day 31 in a short month resolves to that month's last day.
 * Interval schedules simply advance by `intervalMs`.
 * `logon` / `once` return null: the Windows collector supplies `next_at`.
 */
export function computeNextAt(timing: ScheduleTiming, from: number): number | null {
    assertScheduleTiming(timing)
    if (timing.kind === 'logon' || timing.kind === 'once') return null
    const zone = timing.timezone
    const nowParts = localParts(from, zone)

    if (timing.kind === 'interval') {
        return from + (timing.intervalMs as number)
    }

    const { hour, minute } = parseAtTime(timing.atTime)!
    if (timing.kind === 'daily') {
        const today = zonedEpoch(zone, nowParts.year, nowParts.month, nowParts.day, hour, minute)
        if (today > from) return today
        const tomorrow = addDays(nowParts, 1)
        return zonedEpoch(zone, tomorrow.year, tomorrow.month, tomorrow.day, hour, minute)
    }

    if (timing.kind === 'weekly') {
        const weekdays = parseWeekdays(timing.weekdays)
        for (let offset = 0; offset <= 7; offset++) {
            const day = addDays(nowParts, offset)
            if (!weekdays.includes(isoWeekday(day))) continue
            const candidate = zonedEpoch(zone, day.year, day.month, day.day, hour, minute)
            if (candidate > from) return candidate
        }
        throw new ScheduleTimingError('no weekly occurrence found')
    }

    const monthDay = timing.monthDay as number
    const baseMonth = nowParts.year * 12 + (nowParts.month - 1)
    for (let offset = 0; offset <= 12; offset++) {
        const total = baseMonth + offset
        const year = Math.floor(total / 12)
        const month = (total % 12) + 1
        const day = Math.min(monthDay, daysInMonth(year, month))
        const candidate = zonedEpoch(zone, year, month, day, hour, minute)
        if (candidate > from) return candidate
    }
    throw new ScheduleTimingError('no monthly occurrence found')
}

/** Local calendar day in `timeZone`, formatted `YYYY-MM-DD`. */
export function localDateKey(epochMs: number, timeZone: string): string {
    const parts = localParts(epochMs, timeZone)
    return `${parts.year.toString().padStart(4, '0')}-${parts.month.toString().padStart(2, '0')}-${parts.day.toString().padStart(2, '0')}`
}

/** Local wall-clock in `timeZone`, formatted `YYYY-MM-DD HH:mm`. */
export function localDateTime(epochMs: number, timeZone: string): string {
    const parts = localParts(epochMs, timeZone)
    const date = `${parts.year.toString().padStart(4, '0')}-${parts.month.toString().padStart(2, '0')}-${parts.day.toString().padStart(2, '0')}`
    const time = `${parts.hour.toString().padStart(2, '0')}:${parts.minute.toString().padStart(2, '0')}`
    return `${date} ${time}`
}

export function localHour(epochMs: number, timeZone: string): number {
    return localParts(epochMs, timeZone).hour
}

/** Hub/server local timezone; the digest uses this clock. */
export function hubTimeZone(): string {
    return Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC'
}
