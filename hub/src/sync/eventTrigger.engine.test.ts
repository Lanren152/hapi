import { describe, expect, it } from 'bun:test'
import { RpcRegistry } from '../socket/rpcRegistry'
import { Store } from '../store'
import type { StoredScheduleRun } from '../store/types'
import { SyncEngine } from './syncEngine'

const NOW = Date.UTC(2026, 10, 24, 0, 0)

function createEngine(store: Store): SyncEngine {
    return new SyncEngine(store, {} as never, new RpcRegistry(), { broadcast() {} } as never)
}

function createAgentSchedule(store: Store) {
    return store.schedules.createManual('default', {
        title: '事件例程',
        kind: 'daily',
        atTime: '09:00',
        timezone: 'Asia/Shanghai',
        runMode: 'agent',
        prompt: '处理事件'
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

describe('event log trigger engine', () => {
    it('saves triggers only for manual agent routines', () => {
        const store = new Store(':memory:')
        const engine = createEngine(store)
        try {
            const agent = createAgentSchedule(store)
            const saved = engine.putEventTrigger(agent.id, 'default', { eventId: 1000 })
            expect(saved.outcome).toBe('saved')
            if (saved.outcome !== 'saved') throw new Error('unreachable')
            expect(saved.trigger.scheduleId).toBe(agent.id)

            const read = engine.getEventTrigger(agent.id, 'default')
            expect(read.outcome).toBe('ok')
            if (read.outcome !== 'ok') throw new Error('unreachable')
            expect(read.trigger?.id).toBe(saved.trigger.id)

            const reminder = store.schedules.createManual('default', {
                title: '提醒',
                kind: 'daily',
                atTime: '09:00',
                timezone: 'Asia/Shanghai'
            }, NOW)
            expect(engine.putEventTrigger(reminder.id, 'default', {}))
                .toEqual({ outcome: 'requires-agent' })

            const windows = engine.upsertWindowsSchedules('default', [{
                externalId: '\\A',
                title: 'A',
                kind: 'daily',
                atTime: '09:00',
                timezone: 'Asia/Shanghai',
                nextAt: NOW + 60_000
            }]).changedIds[0]!
            expect(engine.putEventTrigger(windows, 'default', {}))
                .toEqual({ outcome: 'requires-agent' })

            expect(engine.getEventTrigger('missing', 'default')).toEqual({ outcome: 'not-found' })
            expect(engine.putEventTrigger('missing', 'default', {}))
                .toEqual({ outcome: 'not-found' })

            expect(engine.deleteEventTrigger(agent.id, 'default')).toEqual({ outcome: 'deleted' })
            expect(engine.getEventTrigger(agent.id, 'default')).toEqual({ outcome: 'ok', trigger: null })
            expect(engine.deleteEventTrigger('missing', 'default')).toEqual({ outcome: 'not-found' })
        } finally {
            engine.stop()
            store.close()
        }
    })

    it('matches configured log/provider/event/level and fires the schedule once', () => {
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
            const agent = createAgentSchedule(store)
            const saved = engine.putEventTrigger(agent.id, 'default', {
                logName: 'System',
                provider: 'Service Control Manager',
                eventId: 7036,
                level: 'error'
            })
            if (saved.outcome !== 'saved') throw new Error('unreachable')
            const triggerId = saved.trigger.id

            expect(engine.triggerEventTrigger(triggerId, 'default', {
                logName: 'Application',
                provider: 'Service Control Manager',
                eventId: 7036,
                level: 'error'
            })).toEqual({ outcome: 'invalid' })
            expect(engine.triggerEventTrigger(triggerId, 'default', {
                logName: 'System',
                provider: 'Other',
                eventId: 7036,
                level: 'error'
            })).toEqual({ outcome: 'invalid' })
            expect(engine.triggerEventTrigger(triggerId, 'default', {
                logName: 'System',
                provider: 'Service Control Manager',
                eventId: 7035,
                level: 'error'
            })).toEqual({ outcome: 'invalid' })
            expect(engine.triggerEventTrigger(triggerId, 'default', {
                logName: 'System',
                provider: 'Service Control Manager',
                eventId: 7036,
                level: 'warning'
            })).toEqual({ outcome: 'invalid' })
            expect(runCalls).toHaveLength(0)

            const started = engine.triggerEventTrigger(triggerId, 'default', {
                logName: 'System',
                provider: 'Service Control Manager',
                eventId: 7036,
                level: 'error'
            })
            expect(started.outcome).toBe('started')
            expect(runCalls).toEqual([agent.id])

            expect(engine.triggerEventTrigger(triggerId, 'other', {
                logName: 'System',
                provider: 'Service Control Manager',
                eventId: 7036,
                level: 'error'
            })).toEqual({ outcome: 'not-found' })

            engine.putEventTrigger(agent.id, 'default', { enabled: false })
            expect(engine.triggerEventTrigger(triggerId, 'default', {
                logName: 'Application',
                eventId: 1
            })).toEqual({ outcome: 'not-found' })
            expect(engine.listEventTriggers('default')).toHaveLength(0)
        } finally {
            engine.stop()
            store.close()
        }
    })

    it('returns running-exists while the triggered run is in flight', async () => {
        const store = new Store(':memory:')
        const session = store.sessions.getOrCreateSession('event-trigger-target', {
            path: '/tmp/project'
        }, null, 'default')
        const schedule = store.schedules.createManual('default', {
            title: '事件例程',
            kind: 'daily',
            atTime: '09:00',
            timezone: 'Asia/Shanghai',
            runMode: 'agent',
            prompt: '处理事件',
            targetSessionId: session.id
        }, NOW)
        const trigger = store.eventTriggers.upsert('default', schedule.id, {
            logName: 'Application',
            eventId: 1000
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
            const first = engine.triggerEventTrigger(trigger.id, 'default', {
                logName: 'Application',
                eventId: 1000
            })
            expect(first.outcome).toBe('started')
            const second = engine.triggerEventTrigger(trigger.id, 'default', {
                logName: 'Application',
                eventId: 1000
            })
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
            const trigger = store.eventTriggers.upsert('default', reminder.id, {
                logName: 'Application',
                eventId: 1
            }, NOW)
            expect(engine.triggerEventTrigger(trigger.id, 'default', {
                logName: 'Application',
                eventId: 1
            })).toEqual({ outcome: 'not-agent' })
            expect(runCalls).toHaveLength(0)
        } finally {
            engine.stop()
            store.close()
        }
    })
})
