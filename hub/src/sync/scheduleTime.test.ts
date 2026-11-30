import { describe, expect, it } from 'bun:test'
import {
    computeNextAt,
    localDateKey,
    normalizeWeekdays,
    ScheduleTimingError
} from './scheduleTime'

const SHANGHAI = 'Asia/Shanghai'

describe('schedule next_at', () => {
    it('daily: today when the wall-clock is still ahead, tomorrow otherwise', () => {
        const before = Date.UTC(2026, 10, 24, 0, 30) // 08:30 Shanghai
        expect(computeNextAt({
            kind: 'daily',
            atTime: '09:00',
            timezone: SHANGHAI
        }, before)).toBe(Date.UTC(2026, 10, 24, 1, 0))

        const after = Date.UTC(2026, 10, 24, 2, 0) // 10:00 Shanghai
        expect(computeNextAt({
            kind: 'daily',
            atTime: '09:00',
            timezone: SHANGHAI
        }, after)).toBe(Date.UTC(2026, 10, 25, 1, 0))
    })

    it('applies the IANA zone offset (New York, EST)', () => {
        const before = Date.UTC(2026, 10, 24, 13, 0) // 08:00 New York
        expect(computeNextAt({
            kind: 'daily',
            atTime: '09:00',
            timezone: 'America/New_York'
        }, before)).toBe(Date.UTC(2026, 10, 24, 14, 0))
    })

    it('weekly: finds the next matching ISO weekday', () => {
        // 2026-11-24 is Tuesday; next Monday is 2026-11-30.
        const tuesday = Date.UTC(2026, 10, 24, 2, 0)
        expect(computeNextAt({
            kind: 'weekly',
            atTime: '09:00',
            weekdays: '1',
            timezone: SHANGHAI
        }, tuesday)).toBe(Date.UTC(2026, 10, 30, 1, 0))
    })

    it('monthly: day 31 falls back to the last day of a short month', () => {
        const jan30 = Date.UTC(2026, 0, 30, 2, 0) // 10:00 Shanghai
        expect(computeNextAt({
            kind: 'monthly',
            atTime: '09:00',
            monthDay: 31,
            timezone: SHANGHAI
        }, jan30)).toBe(Date.UTC(2026, 0, 31, 1, 0))

        const jan31 = Date.UTC(2026, 0, 31, 2, 0) // after January's 09:00
        expect(computeNextAt({
            kind: 'monthly',
            atTime: '09:00',
            monthDay: 31,
            timezone: SHANGHAI
        }, jan31)).toBe(Date.UTC(2026, 1, 28, 1, 0))
    })

    it('monthly: 29/30/31 clamp differently across short months and leap years', () => {
        const nextFor = (monthDay: number, from: number) => computeNextAt({
            kind: 'monthly',
            atTime: '09:00',
            monthDay,
            timezone: SHANGHAI
        }, from)

        // February 2027 (28 days): every 29/30/31 request lands on the 28th.
        const feb1_2027 = Date.UTC(2027, 1, 1, 0, 0)
        expect(nextFor(29, feb1_2027)).toBe(Date.UTC(2027, 1, 28, 1, 0))
        expect(nextFor(30, feb1_2027)).toBe(Date.UTC(2027, 1, 28, 1, 0))
        expect(nextFor(31, feb1_2027)).toBe(Date.UTC(2027, 1, 28, 1, 0))

        // February 2028 (leap, 29 days).
        const feb1_2028 = Date.UTC(2028, 1, 1, 0, 0)
        expect(nextFor(29, feb1_2028)).toBe(Date.UTC(2028, 1, 29, 1, 0))
        expect(nextFor(30, feb1_2028)).toBe(Date.UTC(2028, 1, 29, 1, 0))
        expect(nextFor(31, feb1_2028)).toBe(Date.UTC(2028, 1, 29, 1, 0))

        // April has 30 days.
        const apr1_2027 = Date.UTC(2027, 3, 1, 0, 0)
        expect(nextFor(30, apr1_2027)).toBe(Date.UTC(2027, 3, 30, 1, 0))
        expect(nextFor(31, apr1_2027)).toBe(Date.UTC(2027, 3, 30, 1, 0))

        // After April's clamped occurrence, day 31 resumes on May 31.
        const apr30_after = Date.UTC(2027, 3, 30, 2, 0) // 10:00 Shanghai
        expect(nextFor(31, apr30_after)).toBe(Date.UTC(2027, 4, 31, 1, 0))
    })

    it('interval: advances by intervalMs', () => {
        expect(computeNextAt({
            kind: 'interval',
            intervalMs: 120_000,
            timezone: SHANGHAI
        }, 1_000_000)).toBe(1_120_000)
    })

    it('logon/once return null and ignore timing fields', () => {
        expect(computeNextAt({
            kind: 'logon',
            timezone: SHANGHAI
        }, 1_000_000)).toBeNull()
        expect(computeNextAt({
            kind: 'once',
            atTime: '09:00',
            timezone: SHANGHAI
        }, 1_000_000)).toBeNull()
    })

    it('rejects invalid timezone, missing weekdays, and bad combinations', () => {
        expect(() => computeNextAt({
            kind: 'daily',
            atTime: '09:00',
            timezone: 'Not/AZone'
        }, 0)).toThrow(ScheduleTimingError)

        expect(() => computeNextAt({
            kind: 'weekly',
            atTime: '09:00',
            weekdays: '',
            timezone: SHANGHAI
        }, 0)).toThrow(ScheduleTimingError)

        expect(() => computeNextAt({
            kind: 'interval',
            atTime: '09:00',
            intervalMs: 60_000,
            timezone: SHANGHAI
        }, 0)).toThrow(ScheduleTimingError)
    })

    it('normalizes weekdays and local date keys', () => {
        expect(normalizeWeekdays('5,1,3,1')).toBe('1,3,5')
        expect(localDateKey(Date.UTC(2026, 10, 24, 1, 0), SHANGHAI)).toBe('2026-11-24')
        expect(localDateKey(Date.UTC(2026, 10, 24, 20, 0), SHANGHAI)).toBe('2026-11-25')
    })
})
