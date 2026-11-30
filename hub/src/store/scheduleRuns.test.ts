import { describe, expect, it } from 'bun:test'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { RoutineResultSchema } from '@hapi/protocol/routineResult'
import { Store } from './index'

const fixture = RoutineResultSchema.parse(JSON.parse(readFileSync(
    join(import.meta.dir, '..', '..', '..', 'shared', 'src', 'fixtures', 'routine-result.example.json'),
    'utf8'
)))

describe('schedule_runs store', () => {
    it('allows one running run per schedule and lists newest first', () => {
        const store = new Store(':memory:')
        const session = store.sessions.getOrCreateSession('run-store', { path: '/tmp' }, null, 'default')
        const schedule = store.schedules.createManual('default', {
            title: 'agent',
            kind: 'daily',
            atTime: '09:00',
            timezone: 'Asia/Shanghai',
            runMode: 'agent',
            prompt: 'do it',
            targetSessionId: session.id
        }, Date.UTC(2026, 10, 24, 0, 0))

        const first = store.scheduleRuns.start({
            scheduleId: schedule.id,
            namespace: 'default',
            trigger: 'manual',
            startedAt: 1_000,
            sessionId: session.id
        })
        expect(first).not.toBeNull()
        expect(store.scheduleRuns.start({
            scheduleId: schedule.id,
            namespace: 'default',
            trigger: 'manual',
            startedAt: 2_000
        })).toBeNull()

        expect(store.scheduleRuns.finish(first!.id, {
            status: 'success',
            finishedAt: 3_000,
            summary: 'done',
            outputCount: 2,
            outputLatestAt: 2_500
        })?.status).toBe('success')
        expect(store.scheduleRuns.list(schedule.id)).toHaveLength(1)
        expect(store.scheduleRuns.getRunning(schedule.id)).toBeNull()
        store.close()
    })

    it('persists a parsed result and never carries it into a failed run', () => {
        const store = new Store(':memory:')
        const session = store.sessions.getOrCreateSession('run-result', { path: '/tmp' }, null, 'default')
        const schedule = store.schedules.createManual('default', {
            title: 'agent',
            kind: 'daily',
            atTime: '09:00',
            timezone: 'Asia/Shanghai',
            runMode: 'agent',
            prompt: 'do it',
            targetSessionId: session.id
        }, Date.UTC(2026, 10, 24, 0, 0))

        const success = store.scheduleRuns.start({
            scheduleId: schedule.id,
            namespace: 'default',
            trigger: 'schedule',
            startedAt: 1_000
        })!
        store.scheduleRuns.finish(success.id, {
            status: 'success',
            finishedAt: 2_000,
            summary: 'plain fallback',
            result: fixture
        })
        expect(store.scheduleRuns.get(success.id)).toMatchObject({
            status: 'success',
            summary: 'plain fallback',
            result: fixture
        })

        const failed = store.scheduleRuns.start({
            scheduleId: schedule.id,
            namespace: 'default',
            trigger: 'schedule',
            startedAt: 3_000
        })!
        store.scheduleRuns.finish(failed.id, {
            status: 'failed',
            finishedAt: 4_000,
            error: 'boom'
        })
        expect(store.scheduleRuns.get(failed.id)).toMatchObject({
            status: 'failed',
            error: 'boom',
            result: null
        })
        expect(store.scheduleRuns.list(schedule.id).find((run) => run.id === success.id)?.result).toEqual(fixture)
        store.close()
    })

    it('fails all running rows on hub restart', () => {
        const store = new Store(':memory:')
        const session = store.sessions.getOrCreateSession('run-restart', { path: '/tmp' }, null, 'default')
        const schedule = store.schedules.createManual('default', {
            title: 'agent',
            kind: 'daily',
            atTime: '09:00',
            timezone: 'Asia/Shanghai',
            runMode: 'agent',
            prompt: 'do it',
            targetSessionId: session.id
        }, Date.UTC(2026, 10, 24, 0, 0))
        const run = store.scheduleRuns.start({
            scheduleId: schedule.id,
            namespace: 'default',
            trigger: 'schedule',
            startedAt: 1_000
        })!
        const failed = store.scheduleRuns.failAllRunning(2_000, 'interrupted')
        expect(failed.map((row) => row.id)).toContain(run.id)
        expect(store.scheduleRuns.get(run.id)?.status).toBe('timeout')
        expect(store.scheduleRuns.get(run.id)?.error).toBe('interrupted')
        store.close()
    })
})
