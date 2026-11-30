import { describe, expect, it } from 'bun:test'
import { WindowsScheduleItemSchema } from './scheduleSchemas'

const BASE = {
    externalId: '\\DouyinMonitor',
    title: 'DouyinMonitor',
    kind: 'daily',
    atTime: '09:17',
    timezone: 'Asia/Shanghai',
    nextAt: 1_700_000_000_000
}

function withFollowUp(followUp: unknown) {
    return { ...BASE, followUp }
}

const OUTPUTS = Array.from({ length: 5 }, (_value, index) => ({
    name: `output-${index}.txt`,
    modifiedAt: 1_700_000_000_000 + index,
    size: 100 + index
}))

describe('Windows followUp.recentOutputs schema', () => {
    it('accepts up to five recent outputs', () => {
        const parsed = WindowsScheduleItemSchema.parse(withFollowUp({ recentOutputs: OUTPUTS }))
        expect(parsed.followUp?.recentOutputs).toEqual(OUTPUTS)
    })

    it('keeps old snapshots compatible', () => {
        expect(WindowsScheduleItemSchema.safeParse(BASE).success).toBe(true)
        expect(WindowsScheduleItemSchema.safeParse(withFollowUp({ reviewBatches: 2 })).success).toBe(true)
    })

    it('rejects more than five outputs', () => {
        expect(WindowsScheduleItemSchema.safeParse(withFollowUp({
            recentOutputs: [...OUTPUTS, { name: 'six.txt', modifiedAt: 1, size: 1 }]
        })).success).toBe(false)
    })

    it('rejects a negative size', () => {
        expect(WindowsScheduleItemSchema.safeParse(withFollowUp({
            recentOutputs: [{ name: 'a.txt', modifiedAt: 1, size: -1 }]
        })).success).toBe(false)
    })

    it('rejects entries with missing fields', () => {
        expect(WindowsScheduleItemSchema.safeParse(withFollowUp({
            recentOutputs: [{ name: 'a.txt', modifiedAt: 1 }]
        })).success).toBe(false)
        expect(WindowsScheduleItemSchema.safeParse(withFollowUp({
            recentOutputs: [{ modifiedAt: 1, size: 1 }]
        })).success).toBe(false)
        expect(WindowsScheduleItemSchema.safeParse(withFollowUp({
            recentOutputs: [{ name: 'a.txt', size: 1 }]
        })).success).toBe(false)
    })

    it('rejects unknown output fields and invalid names/types', () => {
        expect(WindowsScheduleItemSchema.safeParse(withFollowUp({
            recentOutputs: [{ name: 'a.txt', modifiedAt: 1, size: 1, extra: true }]
        })).success).toBe(false)
        expect(WindowsScheduleItemSchema.safeParse(withFollowUp({
            recentOutputs: [{ name: '', modifiedAt: 1, size: 1 }]
        })).success).toBe(false)
        expect(WindowsScheduleItemSchema.safeParse(withFollowUp({
            recentOutputs: [{ name: 'a.txt', modifiedAt: 'yesterday', size: 1 }]
        })).success).toBe(false)
    })
})
