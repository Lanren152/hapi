import { describe, expect, it } from 'bun:test'
import { normalizeRetimePayload } from './scheduleRetime'

describe('normalizeRetimePayload', () => {
    it('accepts daily with atTime only', () => {
        expect(normalizeRetimePayload('daily', { atTime: '09:05' })).toEqual({ atTime: '09:05' })
    })

    it('rejects weekly/monthly fields on daily', () => {
        expect(normalizeRetimePayload('daily', { atTime: '09:05', weekdays: [1] })).toBeNull()
        expect(normalizeRetimePayload('daily', { atTime: '09:05', monthDay: 1 })).toBeNull()
    })

    it('dedupes and sorts weekly days', () => {
        expect(normalizeRetimePayload('weekly', {
            atTime: '07:00',
            weekdays: [5, 1, 5, 3]
        })).toEqual({ atTime: '07:00', weekdays: [1, 3, 5] })
    })

    it('requires weekdays for weekly and rejects monthDay', () => {
        expect(normalizeRetimePayload('weekly', { atTime: '07:00' })).toBeNull()
        expect(normalizeRetimePayload('weekly', { atTime: '07:00', weekdays: [] })).toBeNull()
        expect(normalizeRetimePayload('weekly', { atTime: '07:00', weekdays: [0] })).toBeNull()
        expect(normalizeRetimePayload('weekly', { atTime: '07:00', weekdays: [8] })).toBeNull()
        expect(normalizeRetimePayload('weekly', {
            atTime: '07:00',
            weekdays: [1],
            monthDay: 2
        })).toBeNull()
    })

    it('requires monthDay for monthly and rejects weekdays', () => {
        expect(normalizeRetimePayload('monthly', { atTime: '07:00' })).toBeNull()
        expect(normalizeRetimePayload('monthly', { atTime: '07:00', monthDay: 0 })).toBeNull()
        expect(normalizeRetimePayload('monthly', { atTime: '07:00', monthDay: 32 })).toBeNull()
        expect(normalizeRetimePayload('monthly', { atTime: '07:00', monthDay: 3.5 })).toBeNull()
        expect(normalizeRetimePayload('monthly', {
            atTime: '07:00',
            monthDay: 31,
            weekdays: [1]
        })).toBeNull()
        expect(normalizeRetimePayload('monthly', { atTime: '07:00', monthDay: 31 }))
            .toEqual({ atTime: '07:00', monthDay: 31 })
    })

    it('validates the time format and payload shape', () => {
        for (const atTime of ['9:00', '24:00', '09:60', '', '09:0', 900]) {
            expect(normalizeRetimePayload('daily', { atTime })).toBeNull()
        }
        expect(normalizeRetimePayload('daily', null)).toBeNull()
        expect(normalizeRetimePayload('daily', [])).toBeNull()
        expect(normalizeRetimePayload('daily', { atTime: '09:00', extra: true })).toBeNull()
    })

    it('accepts once with a full nextAt timestamp', () => {
        expect(normalizeRetimePayload('once', { nextAt: 1_800_000_000_000 }))
            .toEqual({ nextAt: 1_800_000_000_000 })
        expect(normalizeRetimePayload('once', { nextAt: 0 })).toBeNull()
        expect(normalizeRetimePayload('once', { nextAt: -1 })).toBeNull()
        expect(normalizeRetimePayload('once', { nextAt: 1.5 })).toBeNull()
        expect(normalizeRetimePayload('once', {})).toBeNull()
        expect(normalizeRetimePayload('once', { atTime: '09:00' })).toBeNull()
        expect(normalizeRetimePayload('once', { nextAt: 1_800_000_000_000, atTime: '09:00' })).toBeNull()
    })

    it('accepts interval with a positive intervalMs only', () => {
        expect(normalizeRetimePayload('interval', { intervalMs: 60_000 }))
            .toEqual({ intervalMs: 60_000 })
        expect(normalizeRetimePayload('interval', { intervalMs: 0 })).toBeNull()
        expect(normalizeRetimePayload('interval', { intervalMs: -60_000 })).toBeNull()
        expect(normalizeRetimePayload('interval', { intervalMs: 1.5 })).toBeNull()
        expect(normalizeRetimePayload('interval', { atTime: '09:00' })).toBeNull()
        expect(normalizeRetimePayload('interval', { intervalMs: 60_000, nextAt: 1 })).toBeNull()
    })

    it('accepts logon delays from 0 through 24 hours', () => {
        expect(normalizeRetimePayload('logon', { logonDelayMs: 0 }))
            .toEqual({ logonDelayMs: 0 })
        expect(normalizeRetimePayload('logon', { logonDelayMs: 60_000 }))
            .toEqual({ logonDelayMs: 60_000 })
        expect(normalizeRetimePayload('logon', { logonDelayMs: 24 * 60 * 60 * 1000 }))
            .toEqual({ logonDelayMs: 24 * 60 * 60 * 1000 })
    })

    it('rejects invalid logon delay payloads', () => {
        expect(normalizeRetimePayload('logon', { logonDelayMs: -1 })).toBeNull()
        expect(normalizeRetimePayload('logon', { logonDelayMs: 24 * 60 * 60 * 1000 + 1 })).toBeNull()
        expect(normalizeRetimePayload('logon', { logonDelayMs: 1.5 })).toBeNull()
        expect(normalizeRetimePayload('logon', {})).toBeNull()
        expect(normalizeRetimePayload('logon', { atTime: '09:00' })).toBeNull()
        expect(normalizeRetimePayload('logon', { nextAt: 1_800_000_000_000 })).toBeNull()
        expect(normalizeRetimePayload('logon', {
            logonDelayMs: 60_000,
            atTime: '09:00'
        })).toBeNull()
    })
})
