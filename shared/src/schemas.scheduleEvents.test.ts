import { describe, expect, it } from 'bun:test'
import { SyncEventSchema } from './schemas'

describe('schedule SyncEvents', () => {
    it('parses the schedule event shapes', () => {
        expect(SyncEventSchema.parse({
            type: 'schedule-updated',
            namespace: 'default',
            id: 's1'
        })).toEqual({ type: 'schedule-updated', namespace: 'default', id: 's1' })

        expect(SyncEventSchema.parse({
            type: 'schedule-due',
            namespace: 'default',
            id: 's1',
            title: '吃药',
            dueAt: 1_700_000_000_000,
            source: 'manual'
        })).toMatchObject({ type: 'schedule-due', source: 'manual' })

        expect(SyncEventSchema.parse({
            type: 'schedule-failed',
            namespace: 'default',
            id: 's1',
            title: 'DouyinMonitor',
            result: 1,
            finishedAt: 1_700_000_000_000
        })).toMatchObject({ type: 'schedule-failed', result: 1 })

        expect(SyncEventSchema.parse({
            type: 'schedule-digest',
            namespace: 'default',
            date: '2026-11-24',
            count: 3,
            silentCount: 1,
            failedCount: 2,
            needsActionCount: 1,
            nextId: 's1',
            nextTitle: '吃药',
            nextAt: 1_700_000_000_000
        })).toMatchObject({
            type: 'schedule-digest',
            count: 3,
            silentCount: 1,
            failedCount: 2,
            needsActionCount: 1
        })

        expect(SyncEventSchema.parse({
            type: 'schedule-run-finished',
            namespace: 'default',
            scheduleId: 's1',
            runId: 'r1',
            status: 'success',
            notifyMode: 'always',
            summary: 'done',
            outputCount: 2,
            outputLatestAt: 1_700_000_000_000
        })).toMatchObject({
            type: 'schedule-run-finished',
            status: 'success',
            notifyMode: 'always'
        })

        expect(SyncEventSchema.parse({
            type: 'schedule-command-updated',
            namespace: 'default',
            id: 'c1',
            scheduleId: 's1',
            action: 'enable',
            status: 'done',
            result: { code: 0, message: 'ok' },
            finishedAt: 1_700_000_000_000
        })).toMatchObject({
            type: 'schedule-command-updated',
            action: 'enable',
            status: 'done',
            result: { code: 0, message: 'ok' }
        })
    })

    it('requires a namespace so SSE can route schedule events', () => {
        expect(() => SyncEventSchema.parse({
            type: 'schedule-due',
            id: 's1',
            title: 'x',
            dueAt: 1,
            source: 'manual'
        })).toThrow()
    })
})
