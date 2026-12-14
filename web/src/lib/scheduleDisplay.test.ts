import { describe, expect, it } from 'vitest'
import {
    formatInterval,
    isBackgroundService,
    scheduleDisplayTitle,
    scheduleNeedsAttention,
    scheduleRowState,
    scheduleTimingSummary,
    scheduleWeekdays,
    windowsResultFailed
} from './scheduleDisplay'
import type { ScheduleRecord } from '@/types/schedule'

function baseSchedule(overrides: Partial<ScheduleRecord> = {}): ScheduleRecord {
    return {
        id: 's1',
        namespace: 'default',
        source: 'manual',
        externalId: null,
        title: '晨间提醒',
        alias: null,
        note: null,
        kind: 'daily',
        atTime: '09:00',
        weekdays: null,
        monthDay: null,
        intervalMs: null,
        logonDelayMs: null,
        timezone: 'Asia/Shanghai',
        enabled: true,
        remindBeforeMin: 0,
        nextAt: null,
        lastFiredAt: null,
        lastRunAt: null,
        lastResult: null,
        removedAt: null,
        updatedAt: 0,
        runMode: 'reminder',
        notifyMode: 'always',
        triggerType: 'time',
        afterScheduleId: null,
        prompt: null,
        targetSessionId: null,
        workspace: null,
        description: null,
        action: null,
        taskPath: null,
        taskName: null,
        runAllowed: null,
        followUp: null,
        ignored: false,
        ignoredAt: null,
        outputPath: null,
        validUntil: null,
        lastOutputAt: null,
        lastOutputCount: null,
        ...overrides
    }
}

const t = (key: string, params?: Record<string, string | number>) =>
    params ? `${key}:${JSON.stringify(params)}` : key

describe('scheduleDisplay', () => {
    it('prefers the alias over the technical title', () => {
        expect(scheduleDisplayTitle(baseSchedule({ alias: ' 晨练 ' }))).toBe('晨练')
        expect(scheduleDisplayTitle(baseSchedule({ alias: null }))).toBe('晨间提醒')
    })

    it('accepts weekdays as a CSV string or an array', () => {
        expect(scheduleWeekdays(baseSchedule({ weekdays: '1,3,5' }))).toEqual([1, 3, 5])
        expect(scheduleWeekdays(baseSchedule({ weekdays: [2, 4, 9] }))).toEqual([2, 4])
    })

    it('treats classic Windows task results as non-failures', () => {
        expect(windowsResultFailed(0)).toBe(false)
        expect(windowsResultFailed(267009)).toBe(false)
        expect(windowsResultFailed(267011)).toBe(false)
        expect(windowsResultFailed(1)).toBe(true)
        expect(windowsResultFailed(null)).toBe(false)
    })

    it('maps row states in priority order', () => {
        expect(scheduleRowState(baseSchedule({ ignored: true, enabled: false }))).toBe('ignored')
        expect(scheduleRowState(baseSchedule({ enabled: false }))).toBe('disabled')
        expect(scheduleRowState(baseSchedule({ lastResult: 267009 }))).toBe('running')
        expect(scheduleRowState(baseSchedule({ lastResult: 1 }))).toBe('failed')
        expect(scheduleRowState(baseSchedule())).toBe('active')
    })

    it('flags enabled rows that failed or missed their next run', () => {
        const now = 1_000_000_000
        expect(scheduleNeedsAttention(baseSchedule({ nextAt: now - 60_000 }), now)).toBe(false)
        expect(scheduleNeedsAttention(baseSchedule({ nextAt: now - 16 * 60_000 }), now)).toBe(true)
        expect(scheduleNeedsAttention(baseSchedule({ lastResult: 2 }), now)).toBe(true)
        expect(scheduleNeedsAttention(baseSchedule({ enabled: false, lastResult: 2 }), now)).toBe(false)
    })

    it('hides Windows logon/interval tasks as background services', () => {
        expect(isBackgroundService(baseSchedule({ source: 'windows', kind: 'logon' }))).toBe(true)
        expect(isBackgroundService(baseSchedule({ source: 'windows', kind: 'interval' }))).toBe(true)
        expect(isBackgroundService(baseSchedule({ source: 'windows', kind: 'daily' }))).toBe(false)
        expect(isBackgroundService(baseSchedule({ source: 'manual', kind: 'interval' }))).toBe(false)
    })

    it('formats timing summaries for every kind', () => {
        expect(scheduleTimingSummary(baseSchedule({ kind: 'daily', atTime: '09:00' }), t)).toContain('09:00')
        expect(scheduleTimingSummary(baseSchedule({ kind: 'weekly', weekdays: '1,3', atTime: '08:00' }), t)).toContain('08:00')
        expect(scheduleTimingSummary(baseSchedule({ kind: 'monthly', monthDay: 15, atTime: '10:00' }), t)).toContain('15')
        expect(scheduleTimingSummary(baseSchedule({ kind: 'interval', intervalMs: 3_600_000 }), t)).toContain('1')
        expect(scheduleTimingSummary(baseSchedule({ kind: 'logon' }), t)).toBe('schedules.timing.logon')
    })

    it('formats intervals in the largest whole unit', () => {
        expect(formatInterval(30 * 60_000, t)).toBe('schedules.interval.minutes:{"n":30}')
        expect(formatInterval(2 * 3_600_000, t)).toBe('schedules.interval.hours:{"n":2}')
        expect(formatInterval(2 * 86_400_000, t)).toBe('schedules.interval.days:{"n":2}')
    })
})
