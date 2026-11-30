import { describe, expect, it } from 'bun:test'
import type { SyncEvent } from '@hapi/protocol/types'
import { RpcRegistry } from '../socket/rpcRegistry'
import { Store } from '../store'
import { SyncEngine } from './syncEngine'

function createEngine(store: Store) {
    return new SyncEngine(
        store,
        { of: () => ({ to: () => ({ emit() {} }) }) } as never,
        new RpcRegistry(),
        { broadcast() {} } as never
    )
}

describe('SyncEngine schedule commands', () => {
    it('emits dispatched/done events and mirrors enabled state', () => {
        const store = new Store(':memory:')
        const engine = createEngine(store)
        const events: SyncEvent[] = []
        const unsubscribe = engine.subscribe((event) => events.push(event))
        try {
            const snapshot = engine.upsertWindowsSchedules('default', [{
                externalId: '\\DouyinMonitor',
                title: 'DouyinMonitor',
                kind: 'daily',
                atTime: '09:17',
                timezone: 'Asia/Shanghai',
                nextAt: 1_700_000_000_000,
                taskPath: '\\Hapi\\DouyinMonitor',
                taskName: 'DouyinMonitor'
            }])
            const scheduleId = snapshot.changedIds[0]!

            const created = engine.createScheduleCommand(scheduleId, 'default', 'enable')
            expect(created.outcome).toBe('created')
            if (created.outcome !== 'created') throw new Error('unreachable')
            expect(events.some((event) => event.type === 'schedule-command-updated')).toBe(false)

            const claimed = engine.claimScheduleCommands('default', 'pending', 50)
            expect(claimed).toHaveLength(1)
            expect(claimed[0]).toMatchObject({
                id: created.command.id,
                externalId: '\\DouyinMonitor',
                taskPath: '\\Hapi\\DouyinMonitor',
                taskName: 'DouyinMonitor'
            })
            expect(events).toContainEqual(expect.objectContaining({
                type: 'schedule-command-updated',
                namespace: 'default',
                id: created.command.id,
                status: 'dispatched'
            }))

            const finished = engine.finishScheduleCommand(
                'default',
                created.command.id,
                'done',
                { code: 0, message: 'ok' }
            )
            expect(finished.outcome).toBe('finished')
            if (finished.outcome !== 'finished') throw new Error('unreachable')
            expect(finished.scheduleChanged).toBe(true)
            expect(store.schedules.get(scheduleId, 'default')?.enabled).toBe(true)
            expect(events).toContainEqual(expect.objectContaining({
                type: 'schedule-command-updated',
                id: created.command.id,
                status: 'done',
                result: { code: 0, message: 'ok' }
            }))
            expect(events.some((event) =>
                event.type === 'schedule-updated' && event.id === scheduleId
            )).toBe(true)

            // A terminal command no longer dedupes: the user can ask again.
            const again = engine.createScheduleCommand(scheduleId, 'default', 'enable')
            expect(again.outcome).toBe('created')
            if (again.outcome !== 'created') throw new Error('unreachable')

            const failed = engine.finishScheduleCommand(
                'default',
                again.command.id,
                'failed',
                { code: 1, message: 'denied' }
            )
            expect(failed.outcome).toBe('finished')
            expect(events).toContainEqual(expect.objectContaining({
                type: 'schedule-command-updated',
                id: again.command.id,
                status: 'failed',
                result: { code: 1, message: 'denied' }
            }))
        } finally {
            unsubscribe()
            engine.stop()
            store.close()
        }
    })

    it('rejects non-Windows schedules', () => {
        const store = new Store(':memory:')
        const engine = createEngine(store)
        try {
            const manual = engine.createSchedule('default', {
                title: '手填',
                kind: 'daily',
                atTime: '09:00',
                timezone: 'Asia/Shanghai'
            })
            expect(engine.createScheduleCommand(manual.id, 'default', 'run'))
                .toEqual({ outcome: 'unsupported-source' })
            expect(engine.createScheduleCommand(manual.id, 'default', 'retime', 'app', {
                atTime: '08:00'
            })).toEqual({ outcome: 'unsupported-source' })
        } finally {
            engine.stop()
            store.close()
        }
    })

    it('queues retime with a normalized payload and rejects unsupported kinds', () => {
        const store = new Store(':memory:')
        const engine = createEngine(store)
        try {
            const daily = engine.upsertWindowsSchedules('default', [{
                externalId: '\\DailyTask',
                title: 'DailyTask',
                kind: 'daily',
                atTime: '09:00',
                timezone: 'Asia/Shanghai',
                nextAt: 1_700_000_000_000
            }]).changedIds[0]!
            const created = engine.createScheduleCommand(daily, 'default', 'retime', 'app', {
                atTime: '08:30'
            })
            expect(created.outcome).toBe('created')
            if (created.outcome !== 'created') throw new Error('unreachable')
            expect(created.command).toMatchObject({
                action: 'retime',
                status: 'pending',
                payload: { atTime: '08:30' }
            })

            // Dedupe stays keyed on schedule+action, not on the payload.
            const duplicate = engine.createScheduleCommand(daily, 'default', 'retime', 'app', {
                atTime: '09:45'
            })
            expect(duplicate.outcome).toBe('existing')
            if (duplicate.outcome !== 'existing') throw new Error('unreachable')
            expect(duplicate.command.id).toBe(created.command.id)
            expect(duplicate.command.payload).toEqual({ atTime: '08:30' })

            expect(engine.createScheduleCommand(daily, 'default', 'retime', 'app', {
                atTime: '08:30',
                weekdays: [1]
            })).toEqual({ outcome: 'invalid-payload' })
            expect(engine.createScheduleCommand(daily, 'default', 'retime', 'app', {
                atTime: '8:30'
            })).toEqual({ outcome: 'invalid-payload' })

            const weekly = engine.upsertWindowsSchedules('default', [{
                externalId: '\\WeeklyTask',
                title: 'WeeklyTask',
                kind: 'weekly',
                atTime: '09:00',
                weekdays: '1',
                timezone: 'Asia/Shanghai',
                nextAt: 1_700_000_000_000
            }]).changedIds[0]!
            const weeklyCommand = engine.createScheduleCommand(weekly, 'default', 'retime', 'app', {
                atTime: '07:00',
                weekdays: [5, 1, 5]
            })
            expect(weeklyCommand.outcome).toBe('created')
            if (weeklyCommand.outcome !== 'created') throw new Error('unreachable')
            expect(weeklyCommand.command.payload).toEqual({ atTime: '07:00', weekdays: [1, 5] })

            const once = engine.upsertWindowsSchedules('default', [{
                externalId: '\\OnceTask',
                title: 'OnceTask',
                kind: 'once',
                timezone: 'Asia/Shanghai',
                nextAt: null
            }]).changedIds[0]!
            const onceCommand = engine.createScheduleCommand(once, 'default', 'retime', 'app', {
                nextAt: 1_800_000_000_000
            })
            expect(onceCommand.outcome).toBe('created')
            if (onceCommand.outcome !== 'created') throw new Error('unreachable')
            expect(onceCommand.command.payload).toEqual({ nextAt: 1_800_000_000_000 })
            expect(engine.createScheduleCommand(once, 'default', 'retime', 'app', {
                atTime: '08:30'
            })).toEqual({ outcome: 'invalid-payload' })

            const interval = engine.upsertWindowsSchedules('default', [{
                externalId: '\\IntervalTask',
                title: 'IntervalTask',
                kind: 'interval',
                intervalMs: 60_000,
                timezone: 'Asia/Shanghai',
                nextAt: 1_700_000_000_000
            }]).changedIds[0]!
            const intervalCommand = engine.createScheduleCommand(interval, 'default', 'retime', 'app', {
                intervalMs: 120_000
            })
            expect(intervalCommand.outcome).toBe('created')
            if (intervalCommand.outcome !== 'created') throw new Error('unreachable')
            expect(intervalCommand.command.payload).toEqual({ intervalMs: 120_000 })
            expect(engine.createScheduleCommand(interval, 'default', 'retime', 'app', {
                atTime: '08:30'
            })).toEqual({ outcome: 'invalid-payload' })

            const logon = engine.upsertWindowsSchedules('default', [{
                externalId: '\\LogonTask',
                title: 'LogonTask',
                kind: 'logon',
                timezone: 'Asia/Shanghai',
                nextAt: null
            }]).changedIds[0]!
            const logonCommand = engine.createScheduleCommand(logon, 'default', 'retime', 'app', {
                logonDelayMs: 60_000
            })
            expect(logonCommand.outcome).toBe('created')
            if (logonCommand.outcome !== 'created') throw new Error('unreachable')
            expect(logonCommand.command.payload).toEqual({ logonDelayMs: 60_000 })
            expect(engine.createScheduleCommand(logon, 'default', 'retime', 'app', {
                atTime: '08:30'
            })).toEqual({ outcome: 'invalid-payload' })
            expect(engine.createScheduleCommand(logon, 'default', 'retime', 'app', {
                logonDelayMs: -1
            })).toEqual({ outcome: 'invalid-payload' })

            const claimed = engine.claimScheduleCommands('default', 'pending', 50)
            expect(claimed.find((command) => command.id === created.command.id)?.payload)
                .toEqual({ atTime: '08:30' })
            expect(claimed.find((command) => command.id === logonCommand.command.id)?.payload)
                .toEqual({ logonDelayMs: 60_000 })
        } finally {
            engine.stop()
            store.close()
        }
    })

    it('fails stale commands on the 5s sweep and emits the event', () => {
        const store = new Store(':memory:')
        const engine = createEngine(store)
        const events: SyncEvent[] = []
        const unsubscribe = engine.subscribe((event) => events.push(event))
        try {
            const snapshot = engine.upsertWindowsSchedules('default', [{
                externalId: '\\A',
                title: 'A',
                kind: 'daily',
                atTime: '09:00',
                timezone: 'Asia/Shanghai',
                nextAt: 1_700_000_000_000
            }])
            const scheduleId = snapshot.changedIds[0]!
            const now = Date.now()
            const command = store.scheduleCommands.create({
                namespace: 'default',
                scheduleId,
                action: 'run',
                requestedVia: 'app',
                now: now - 16 * 60_000
            }).command
            ;(engine as unknown as { tickSchedules: (at: number) => void }).tickSchedules(now)
            expect(store.scheduleCommands.get(command.id, 'default')).toMatchObject({
                status: 'failed',
                result: { code: 'timeout', message: '电脑端 15 分钟未响应' }
            })
            expect(events).toContainEqual(expect.objectContaining({
                type: 'schedule-command-updated',
                id: command.id,
                status: 'failed',
                result: { code: 'timeout', message: '电脑端 15 分钟未响应' }
            }))
        } finally {
            unsubscribe()
            engine.stop()
            store.close()
        }
    })
})

describe('SyncEngine schedule events', () => {
    it('emits schedule-updated for manual CRUD and Windows snapshot changes', () => {
        const store = new Store(':memory:')
        const engine = createEngine(store)
        const events: SyncEvent[] = []
        const unsubscribe = engine.subscribe((event) => events.push(event))
        try {
            const created = engine.createSchedule('default', {
                title: '吃药',
                kind: 'daily',
                atTime: '09:00',
                timezone: 'Asia/Shanghai'
            })
            expect(events).toContainEqual({
                type: 'schedule-updated',
                namespace: 'default',
                id: created.id
            })

            const updated = engine.updateSchedule(created.id, 'default', { title: '吃药 2' })
            expect(updated.outcome).toBe('updated')
            expect(events.filter((event) => event.type === 'schedule-updated')).toHaveLength(2)

            const snapshot = engine.upsertWindowsSchedules('default', [{
                externalId: '\\DouyinMonitor',
                title: 'DouyinMonitor',
                kind: 'daily',
                atTime: '09:17',
                timezone: 'Asia/Shanghai',
                nextAt: 1_700_000_000_000
            }])
            expect(snapshot.upserted).toBe(1)
            expect(events.some((event) =>
                event.type === 'schedule-updated' && event.id === snapshot.changedIds[0]
            )).toBe(true)

            engine.deleteSchedule(created.id, 'default')
            expect(events.at(-1)).toMatchObject({ type: 'schedule-updated', id: created.id })

            const restored = engine.restoreSchedule(created.id, 'default')
            expect(restored.outcome).toBe('restored')
            expect(events.at(-1)).toMatchObject({ type: 'schedule-updated', id: created.id })
        } finally {
            unsubscribe()
            engine.stop()
            store.close()
        }
    })
})
