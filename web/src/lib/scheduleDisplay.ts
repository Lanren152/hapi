import type { ScheduleRecord } from '@/types/schedule'

type Translate = (key: string, params?: Record<string, string | number>) => string

export const WIN_TASK_RUNNING_RESULT = 267009
export const WIN_TASK_NEVER_RUN_RESULT = 267011
export const WIN_TASK_STOPPED_RESULT = 267014
export const WIN_TASK_TERMINATED_RESULT = 3221225786
export const SCHEDULE_MISSED_GRACE_MS = 15 * 60 * 1000

export type ScheduleRowState = 'ignored' | 'disabled' | 'running' | 'failed' | 'active'

export function scheduleDisplayTitle(schedule: Pick<ScheduleRecord, 'alias' | 'title'>): string {
    return schedule.alias?.trim() || schedule.title
}

/** Hub may encode weekdays as `"1,3,5"` or `[1,3,5]`; accept both. */
export function scheduleWeekdays(schedule: Pick<ScheduleRecord, 'weekdays'>): number[] {
    const raw = schedule.weekdays
    if (Array.isArray(raw)) {
        return raw.filter((day): day is number => Number.isInteger(day) && day >= 1 && day <= 7)
    }
    if (typeof raw === 'string') {
        return raw
            .split(',')
            .map((part) => Number(part.trim()))
            .filter((day) => Number.isInteger(day) && day >= 1 && day <= 7)
    }
    return []
}

export function windowsResultFailed(result: number | null | undefined): boolean {
    return result != null
        && result !== 0
        && result !== WIN_TASK_RUNNING_RESULT
        && result !== WIN_TASK_NEVER_RUN_RESULT
        && result !== WIN_TASK_STOPPED_RESULT
        && result !== WIN_TASK_TERMINATED_RESULT
}

export function scheduleRowState(schedule: ScheduleRecord): ScheduleRowState {
    if (schedule.ignored) return 'ignored'
    if (!schedule.enabled) return 'disabled'
    if (schedule.lastResult === WIN_TASK_RUNNING_RESULT) return 'running'
    if (windowsResultFailed(schedule.lastResult)) return 'failed'
    return 'active'
}

/** Enabled rows that failed or clearly missed their next run. */
export function scheduleNeedsAttention(schedule: ScheduleRecord, serverNow: number): boolean {
    if (schedule.ignored || !schedule.enabled) return false
    if (windowsResultFailed(schedule.lastResult)) return true
    if (schedule.nextAt == null) return false
    return serverNow - schedule.nextAt > SCHEDULE_MISSED_GRACE_MS
}

/** Windows logon/interval tasks are background services, hidden by default. */
export function isBackgroundService(schedule: ScheduleRecord): boolean {
    return schedule.source === 'windows' && (schedule.kind === 'logon' || schedule.kind === 'interval')
}

export function formatInterval(ms: number, t: Translate): string {
    const minutes = Math.max(1, Math.round(ms / 60_000))
    if (minutes % 1440 === 0) return t('schedules.interval.days', { n: minutes / 1440 })
    if (minutes % 60 === 0) return t('schedules.interval.hours', { n: minutes / 60 })
    return t('schedules.interval.minutes', { n: minutes })
}

export function scheduleTimingSummary(schedule: ScheduleRecord, t: Translate): string {
    const time = schedule.atTime ?? '—'
    switch (schedule.kind) {
        case 'daily':
            return t('schedules.timing.daily', { time })
        case 'weekly': {
            const days = scheduleWeekdays(schedule)
                .map((day) => t(`schedules.weekday.${day}`))
                .join(' ')
            return t('schedules.timing.weekly', { days: days || '—', time })
        }
        case 'monthly':
            return t('schedules.timing.monthly', { day: schedule.monthDay ?? '—', time })
        case 'interval':
            return t('schedules.timing.interval', {
                duration: formatInterval(schedule.intervalMs ?? 0, t)
            })
        case 'logon':
            return schedule.logonDelayMs && schedule.logonDelayMs > 0
                ? t('schedules.timing.logonDelay', { duration: formatInterval(schedule.logonDelayMs, t) })
                : t('schedules.timing.logon')
        case 'once':
            return t('schedules.timing.once', { time })
    }
}

/** Absolute date/time rendered in the schedule's own IANA zone. */
export function formatScheduleMoment(epochMs: number, locale: string, timeZone: string): string {
    try {
        return new Intl.DateTimeFormat(locale, {
            timeZone,
            month: 'numeric',
            day: 'numeric',
            hour: '2-digit',
            minute: '2-digit',
            hourCycle: 'h23'
        }).format(new Date(epochMs))
    } catch {
        return new Date(epochMs).toLocaleString(locale)
    }
}

export function formatScheduleRelative(epochMs: number, serverNow: number, t: Translate): string {
    const diff = epochMs - serverNow
    const minutes = Math.floor(Math.abs(diff) / 60_000)
    if (diff <= 0) {
        if (minutes < 1) return t('schedules.relative.overdue')
        if (minutes < 60) return t('schedules.relative.overdueMinutes', { n: minutes })
        if (minutes < 1440) return t('schedules.relative.overdueHours', { n: Math.floor(minutes / 60) })
        return t('schedules.relative.overdueDays', { n: Math.floor(minutes / 1440) })
    }
    if (minutes < 1) return t('schedules.relative.inMoments')
    if (minutes < 60) return t('schedules.relative.inMinutes', { n: minutes })
    if (minutes < 1440) return t('schedules.relative.inHours', { n: Math.floor(minutes / 60) })
    return t('schedules.relative.inDays', { n: Math.floor(minutes / 1440) })
}

export function scheduleRunModeKey(schedule: Pick<ScheduleRecord, 'source' | 'runMode'>): string {
    if (schedule.source === 'windows' || schedule.runMode === 'mirror') return 'schedules.mode.windows'
    if (schedule.runMode === 'agent') return 'schedules.mode.agent'
    return 'schedules.mode.reminder'
}
