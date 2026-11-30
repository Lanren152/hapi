import { describe, expect, it } from 'bun:test'
import { Store } from './index'

const NOW = Date.UTC(2026, 10, 24, 0, 0)
const SHANGHAI = 'Asia/Shanghai'

function createWindowsSchedule(store: Store, namespace = 'ns'): string {
    const result = store.schedules.upsertWindows(namespace, [{
        externalId: '\\DouyinMonitor',
        title: 'DouyinMonitor',
        kind: 'daily',
        atTime: '09:17',
        timezone: SHANGHAI,
        nextAt: NOW + 60_000,
        taskPath: '\\Hapi\\DouyinMonitor',
        taskName: 'DouyinMonitor'
    }], NOW)
    return result.changedIds[0]!
}

describe('schedule command queue store', () => {
    it('deduplicates pending commands and runs the full lifecycle', () => {
        const store = new Store(':memory:')
        const scheduleId = createWindowsSchedule(store)

        const first = store.scheduleCommands.create({
            namespace: 'ns',
            scheduleId,
            action: 'enable',
            requestedVia: 'app',
            now: NOW
        })
        expect(first.deduped).toBe(false)
        expect(first.command).toMatchObject({
            scheduleId,
            action: 'enable',
            status: 'pending',
            requestedVia: 'app',
            createdAt: NOW,
            dispatchedAt: null,
            finishedAt: null,
            result: null
        })

        const duplicate = store.scheduleCommands.create({
            namespace: 'ns',
            scheduleId,
            action: 'enable',
            requestedVia: 'app',
            now: NOW + 1
        })
        expect(duplicate.deduped).toBe(true)
        expect(duplicate.command.id).toBe(first.command.id)

        const run = store.scheduleCommands.create({
            namespace: 'ns',
            scheduleId,
            action: 'run',
            requestedVia: 'app',
            now: NOW + 2
        })
        expect(run.command.id).not.toBe(first.command.id)

        const claimed = store.scheduleCommands.claim('ns', 'pending', 50, NOW + 10)
        expect(claimed).toHaveLength(2)
        expect(claimed[0]).toMatchObject({
            scheduleId,
            externalId: '\\DouyinMonitor',
            taskPath: '\\Hapi\\DouyinMonitor',
            taskName: 'DouyinMonitor'
        })
        expect(store.scheduleCommands.get(first.command.id, 'ns')?.status).toBe('dispatched')
        expect(store.scheduleCommands.get(first.command.id, 'ns')?.dispatchedAt).toBe(NOW + 10)

        // Claiming again returns nothing: rows are already dispatched.
        expect(store.scheduleCommands.claim('ns', 'pending', 50, NOW + 11)).toHaveLength(0)
        expect(store.scheduleCommands.claim('ns', 'dispatched', 50, NOW + 12)).toHaveLength(2)

        const done = store.scheduleCommands.finish({
            namespace: 'ns',
            id: first.command.id,
            status: 'done',
            result: { code: 0, message: 'ok' },
            now: NOW + 20
        })
        expect(done.outcome).toBe('finished')
        if (done.outcome !== 'finished') throw new Error('unreachable')
        expect(done.scheduleChanged).toBe(true)
        expect(done.command).toMatchObject({
            status: 'done',
            finishedAt: NOW + 20,
            result: { code: 0, message: 'ok' }
        })
        expect(store.schedules.get(scheduleId, 'ns')?.enabled).toBe(true)
        expect(store.schedules.get(scheduleId, 'ns')?.updatedAt).toBe(NOW + 20)

        const repeated = store.scheduleCommands.finish({
            namespace: 'ns',
            id: first.command.id,
            status: 'failed',
            result: { message: 'late' },
            now: NOW + 30
        })
        expect(repeated.outcome).toBe('already-finished')
        if (repeated.outcome !== 'already-finished') throw new Error('unreachable')
        expect(repeated.command.status).toBe('done')
        store.close()
    })

    it('mirrors disable and ignores enabled for failed/run commands', () => {
        const store = new Store(':memory:')
        const scheduleId = createWindowsSchedule(store)

        const disable = store.scheduleCommands.create({
            namespace: 'ns',
            scheduleId,
            action: 'disable',
            requestedVia: 'app',
            now: NOW
        })
        const finished = store.scheduleCommands.finish({
            namespace: 'ns',
            id: disable.command.id,
            status: 'done',
            result: null,
            now: NOW + 1
        })
        expect(finished.outcome).toBe('finished')
        expect(store.schedules.get(scheduleId, 'ns')?.enabled).toBe(false)

        const failedEnable = store.scheduleCommands.create({
            namespace: 'ns',
            scheduleId,
            action: 'enable',
            requestedVia: 'app',
            now: NOW + 2
        })
        store.scheduleCommands.finish({
            namespace: 'ns',
            id: failedEnable.command.id,
            status: 'failed',
            result: { code: 1, message: 'denied' },
            now: NOW + 3
        })
        expect(store.schedules.get(scheduleId, 'ns')?.enabled).toBe(false)

        const run = store.scheduleCommands.create({
            namespace: 'ns',
            scheduleId,
            action: 'run',
            requestedVia: 'app',
            now: NOW + 4
        })
        const runDone = store.scheduleCommands.finish({
            namespace: 'ns',
            id: run.command.id,
            status: 'done',
            result: null,
            now: NOW + 5
        })
        expect(runDone.outcome).toBe('finished')
        if (runDone.outcome !== 'finished') throw new Error('unreachable')
        expect(runDone.scheduleChanged).toBe(false)
        store.close()
    })

    it('stores retime payloads and dedupes by action', () => {
        const store = new Store(':memory:')
        const scheduleId = createWindowsSchedule(store)

        const first = store.scheduleCommands.create({
            namespace: 'ns',
            scheduleId,
            action: 'retime',
            payload: { atTime: '08:30' },
            requestedVia: 'app',
            now: NOW
        })
        expect(first.deduped).toBe(false)
        expect(first.command.payload).toEqual({ atTime: '08:30' })
        expect(store.scheduleCommands.get(first.command.id, 'ns')?.payload).toEqual({ atTime: '08:30' })

        // Dedupe ignores a different payload while one is still in flight.
        const duplicate = store.scheduleCommands.create({
            namespace: 'ns',
            scheduleId,
            action: 'retime',
            payload: { atTime: '09:45' },
            requestedVia: 'app',
            now: NOW + 1
        })
        expect(duplicate.deduped).toBe(true)
        expect(duplicate.command.id).toBe(first.command.id)
        expect(duplicate.command.payload).toEqual({ atTime: '08:30' })

        const claimed = store.scheduleCommands.claim('ns', 'pending', 50, NOW + 2)
        expect(claimed).toHaveLength(1)
        expect(claimed[0]).toMatchObject({
            id: first.command.id,
            action: 'retime',
            payload: { atTime: '08:30' }
        })
        store.close()
    })

    it('keeps commands inside their namespace', () => {
        const store = new Store(':memory:')
        const scheduleId = createWindowsSchedule(store)
        const command = store.scheduleCommands.create({
            namespace: 'ns',
            scheduleId,
            action: 'run',
            requestedVia: 'app',
            now: NOW
        }).command

        expect(store.scheduleCommands.claim('other', 'pending', 50, NOW + 1)).toHaveLength(0)
        expect(store.scheduleCommands.get(command.id, 'other')).toBeNull()
        expect(store.scheduleCommands.finish({
            namespace: 'other',
            id: command.id,
            status: 'done',
            result: null,
            now: NOW + 2
        })).toEqual({ outcome: 'not-found' })
        expect(store.scheduleCommands.get(command.id, 'ns')?.status).toBe('pending')
        store.close()
    })

    it('fails pending and dispatched commands after 15 minutes', () => {
        const store = new Store(':memory:')
        const scheduleId = createWindowsSchedule(store)
        const pending = store.scheduleCommands.create({
            namespace: 'ns',
            scheduleId,
            action: 'run',
            requestedVia: 'app',
            now: NOW
        }).command
        const dispatched = store.scheduleCommands.create({
            namespace: 'ns',
            scheduleId,
            action: 'enable',
            requestedVia: 'app',
            now: NOW + 1
        }).command
        // Only the first command is claimed; the other stays pending.
        const claimed = store.scheduleCommands.claim('ns', 'pending', 1, NOW + 2)
        expect(claimed).toHaveLength(1)
        expect(claimed[0]?.id).toBe(pending.id)

        expect(store.scheduleCommands.failStale(NOW + 14 * 60_000)).toHaveLength(0)
        const failed = store.scheduleCommands.failStale(NOW + 16 * 60_000)
        expect(failed).toHaveLength(2)
        expect(failed.every((command) => command.status === 'failed')).toBe(true)
        expect(failed[0]?.result).toEqual({
            code: 'timeout',
            message: '电脑端 15 分钟未响应'
        })
        expect(store.scheduleCommands.get(dispatched.id, 'ns')?.status).toBe('failed')
        expect(store.scheduleCommands.failStale(NOW + 20 * 60_000)).toHaveLength(0)
        store.close()
    })
})
