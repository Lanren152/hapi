import { describe, expect, it } from 'bun:test'
import { RpcRegistry } from '../socket/rpcRegistry'
import { Store } from '../store'
import type { StoredScheduleRun } from '../store/types'
import { SyncEngine } from './syncEngine'

const NOW = Date.UTC(2026, 10, 24, 0, 0)

function createEngine(store: Store): SyncEngine {
    return new SyncEngine(store, {} as never, new RpcRegistry(), { broadcast() {} } as never)
}

function createAgentSchedule(store: Store, namespace = 'default') {
    return store.schedules.createManual(namespace, {
        title: '文件例程',
        kind: 'daily',
        atTime: '09:00',
        timezone: 'Asia/Shanghai',
        runMode: 'agent',
        prompt: '处理新文件'
    }, NOW)
}

function fakeRun(scheduleId: string): StoredScheduleRun {
    return {
        id: 'run-1',
        scheduleId,
        namespace: 'default',
        trigger: 'manual',
        status: 'running',
        startedAt: NOW,
        finishedAt: null,
        sessionId: null,
        summary: null,
        outputCount: null,
        outputLatestAt: null,
        error: null,
        triggeredByRunId: null,
        result: null
    }
}

describe('file trigger engine', () => {
    it('saves triggers only for manual agent routines', () => {
        const store = new Store(':memory:')
        const engine = createEngine(store)
        try {
            const agent = createAgentSchedule(store)
            const saved = engine.putFileTrigger(agent.id, 'default', { path: '/data/inbox' })
            expect(saved.outcome).toBe('saved')
            if (saved.outcome !== 'saved') throw new Error('unreachable')
            expect(saved.trigger.scheduleId).toBe(agent.id)

            const read = engine.getFileTrigger(agent.id, 'default')
            expect(read.outcome).toBe('ok')
            if (read.outcome !== 'ok') throw new Error('unreachable')
            expect(read.trigger?.id).toBe(saved.trigger.id)

            const reminder = store.schedules.createManual('default', {
                title: '提醒',
                kind: 'daily',
                atTime: '09:00',
                timezone: 'Asia/Shanghai'
            }, NOW)
            expect(engine.putFileTrigger(reminder.id, 'default', { path: '/x' }))
                .toEqual({ outcome: 'requires-agent' })

            const windows = engine.upsertWindowsSchedules('default', [{
                externalId: '\\A',
                title: 'A',
                kind: 'daily',
                atTime: '09:00',
                timezone: 'Asia/Shanghai',
                nextAt: NOW + 60_000
            }]).changedIds[0]!
            expect(engine.putFileTrigger(windows, 'default', { path: '/x' }))
                .toEqual({ outcome: 'requires-agent' })

            expect(engine.getFileTrigger('missing', 'default')).toEqual({ outcome: 'not-found' })
            expect(engine.putFileTrigger('missing', 'default', { path: '/x' }))
                .toEqual({ outcome: 'not-found' })

            expect(engine.deleteFileTrigger(agent.id, 'default')).toEqual({ outcome: 'deleted' })
            expect(engine.getFileTrigger(agent.id, 'default')).toEqual({ outcome: 'ok', trigger: null })
            expect(engine.deleteFileTrigger('missing', 'default')).toEqual({ outcome: 'not-found' })
        } finally {
            engine.stop()
            store.close()
        }
    })

    it('fires only configured events for agent schedules and namespace', () => {
        const store = new Store(':memory:')
        const engine = createEngine(store)
        const runCalls: string[] = []
        ;(engine as unknown as {
            runScheduleNow: (id: string, namespace: string) => { outcome: 'started'; run: StoredScheduleRun }
        }).runScheduleNow = (id) => {
            runCalls.push(id)
            return { outcome: 'started', run: fakeRun(id) }
        }
        try {
            const agent = createAgentSchedule(store)
            const trigger = engine.putFileTrigger(agent.id, 'default', {
                path: '/data/inbox',
                events: ['created', 'modified']
            })
            if (trigger.outcome !== 'saved') throw new Error('unreachable')

            expect(engine.triggerFileTrigger(trigger.trigger.id, 'default', 'deleted'))
                .toEqual({ outcome: 'invalid' })
            expect(runCalls).toHaveLength(0)

            const started = engine.triggerFileTrigger(trigger.trigger.id, 'default', 'created')
            expect(started.outcome).toBe('started')
            expect(runCalls).toEqual([agent.id])

            expect(engine.triggerFileTrigger(trigger.trigger.id, 'other', 'created'))
                .toEqual({ outcome: 'not-found' })

            // Disabled triggers disappear from the collector surface.
            engine.putFileTrigger(agent.id, 'default', {
                path: '/data/inbox',
                events: ['created'],
                enabled: false
            })
            expect(engine.triggerFileTrigger(trigger.trigger.id, 'default', 'created'))
                .toEqual({ outcome: 'not-found' })
            expect(engine.listFileTriggers('default')).toHaveLength(0)
        } finally {
            engine.stop()
            store.close()
        }
    })

    it('returns running-exists while the triggered run is in flight', async () => {
        const store = new Store(':memory:')
        const session = store.sessions.getOrCreateSession('file-trigger-target', {
            path: '/tmp/project'
        }, null, 'default')
        const schedule = store.schedules.createManual('default', {
            title: '文件例程',
            kind: 'daily',
            atTime: '09:00',
            timezone: 'Asia/Shanghai',
            runMode: 'agent',
            prompt: '处理新文件',
            targetSessionId: session.id
        }, NOW)
        const trigger = store.fileTriggers.upsert('default', schedule.id, {
            path: '/data/inbox',
            events: ['created']
        }, NOW)
        const engine = createEngine(store)
        ;(engine as unknown as { getSession: (id: string) => unknown }).getSession = (id: string) => ({
            id,
            namespace: 'default',
            active: true,
            metadata: { path: '/tmp/project' }
        })
        ;(engine as unknown as { sendMessage: () => Promise<void> }).sendMessage = async () => undefined
        try {
            const first = engine.triggerFileTrigger(trigger.id, 'default', 'created')
            expect(first.outcome).toBe('started')
            const second = engine.triggerFileTrigger(trigger.id, 'default', 'created')
            expect(second).toEqual({ outcome: 'running-exists' })
        } finally {
            engine.stop()
            store.close()
        }
    })

    it('rejects non-agent schedules at trigger time', () => {
        const store = new Store(':memory:')
        const engine = createEngine(store)
        const runCalls: string[] = []
        ;(engine as unknown as {
            runScheduleNow: (id: string) => { outcome: 'started'; run: StoredScheduleRun }
        }).runScheduleNow = (id) => {
            runCalls.push(id)
            return { outcome: 'started', run: fakeRun(id) }
        }
        try {
            const reminder = store.schedules.createManual('default', {
                title: '提醒',
                kind: 'daily',
                atTime: '09:00',
                timezone: 'Asia/Shanghai'
            }, NOW)
            const trigger = store.fileTriggers.upsert('default', reminder.id, {
                path: '/data/inbox',
                events: ['created']
            }, NOW)
            expect(engine.triggerFileTrigger(trigger.id, 'default', 'created'))
                .toEqual({ outcome: 'not-agent' })
            expect(runCalls).toHaveLength(0)
        } finally {
            engine.stop()
            store.close()
        }
    })
})
