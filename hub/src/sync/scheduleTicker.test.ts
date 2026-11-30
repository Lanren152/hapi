import { describe, expect, it } from 'bun:test'
import type { SyncEvent } from '@hapi/protocol/types'
import { Store } from '../store'
import { hubTimeZone } from './scheduleTime'
import { tickDueSchedules, tickScheduleDigest } from './scheduleTicker'

const SHANGHAI = 'Asia/Shanghai'
const NOW = Date.UTC(2026, 10, 24, 0, 0) // 08:00 Shanghai
const DUE = Date.UTC(2026, 10, 24, 1, 0) // 09:00 Shanghai

function createDaily(store: Store, namespace = 'ns', now = NOW) {
    return store.schedules.createManual(namespace, {
        title: `${namespace} 任务`,
        kind: 'daily',
        atTime: '09:00',
        timezone: SHANGHAI
    }, now)
}

describe('schedule tick', () => {
    it('fires a due schedule exactly once and advances next_at', () => {
        const store = new Store(':memory:')
        const schedule = createDaily(store)
        const events: SyncEvent[] = []

        const first = tickDueSchedules(store, DUE + 5_000, (event) => events.push(event))
        expect(first).toEqual({ fired: 1, missed: 0 })
        expect(events).toHaveLength(1)
        expect(events[0]).toMatchObject({
            type: 'schedule-due',
            namespace: 'ns',
            id: schedule.id,
            title: 'ns 任务',
            dueAt: DUE,
            source: 'manual'
        })
        expect(store.schedules.get(schedule.id, 'ns')?.nextAt).toBe(DUE + 86_400_000)

        const second = tickDueSchedules(store, DUE + 10_000, (event) => events.push(event))
        expect(second).toEqual({ fired: 0, missed: 0 })
        expect(events).toHaveLength(1)
        store.close()
    })

    it('fires within the 15-minute restart grace window', () => {
        const store = new Store(':memory:')
        createDaily(store)
        const events: SyncEvent[] = []
        const result = tickDueSchedules(store, DUE + 15 * 60 * 1000, (event) => events.push(event))
        expect(result).toEqual({ fired: 1, missed: 0 })
        expect(events).toHaveLength(1)
        store.close()
    })

    it('marks an overdue occurrence missed without emitting an event', () => {
        const store = new Store(':memory:')
        const schedule = createDaily(store)
        const events: SyncEvent[] = []
        const result = tickDueSchedules(store, DUE + 16 * 60 * 1000, (event) => events.push(event))
        expect(result).toEqual({ fired: 0, missed: 1 })
        expect(events).toHaveLength(0)
        const after = store.schedules.get(schedule.id, 'ns')!
        expect(after.lastFiredAt).toBe(DUE + 16 * 60 * 1000)
        expect(after.nextAt).toBe(DUE + 86_400_000)
        store.close()
    })

    it('routes agent due to the runner callback instead of schedule-due', () => {
        const store = new Store(':memory:')
        const schedule = store.schedules.createManual('ns', {
            title: 'agent 任务',
            kind: 'daily',
            atTime: '09:00',
            timezone: SHANGHAI,
            runMode: 'agent',
            prompt: 'do it',
            targetSessionId: 'session-1'
        }, NOW)
        const events: SyncEvent[] = []
        const started: string[] = []
        expect(tickDueSchedules(store, DUE + 1_000, (event) => events.push(event), (due) => {
            started.push(due.id)
        })).toEqual({ fired: 1, missed: 0 })
        expect(events).toHaveLength(0)
        expect(started).toEqual([schedule.id])
        store.close()
    })

    it('does not fire or run ignored rows', () => {
        const store = new Store(':memory:')
        const reminder = createDaily(store)
        store.schedules.updateManual(reminder.id, 'ns', { ignored: true }, NOW)
        const agent = store.schedules.createManual('ns', {
            title: 'agent 任务',
            kind: 'daily',
            atTime: '09:00',
            timezone: SHANGHAI,
            runMode: 'agent',
            prompt: 'do it',
            targetSessionId: 'session-1'
        }, NOW)
        store.schedules.updateManual(agent.id, 'ns', { ignored: true }, NOW)

        const events: SyncEvent[] = []
        const started: string[] = []
        expect(tickDueSchedules(store, DUE + 1_000, (event) => events.push(event), (due) => {
            started.push(due.id)
        })).toEqual({ fired: 0, missed: 0 })
        expect(events).toHaveLength(0)
        expect(started).toHaveLength(0)

        // Unignore: the stored next_at still drives the next occurrence.
        store.schedules.updateManual(reminder.id, 'ns', { ignored: false }, NOW + 1)
        expect(store.schedules.listDue(DUE + 2_000).map((row) => row.id)).toEqual([reminder.id])
        store.close()
    })

    it('does not fire logon/once rows with null next_at', () => {
        const store = new Store(':memory:')
        store.schedules.upsertWindows('ns', [{
            externalId: '\\cc-connect',
            title: 'cc-connect',
            kind: 'logon',
            timezone: SHANGHAI,
            nextAt: null
        }], NOW)
        const events: SyncEvent[] = []
        expect(tickDueSchedules(store, DUE + 1_000, (event) => events.push(event)))
            .toEqual({ fired: 0, missed: 0 })
        expect(events).toHaveLength(0)
        store.close()
    })

    it('emits due events per namespace', () => {
        const store = new Store(':memory:')
        createDaily(store, 'ns-a')
        createDaily(store, 'ns-b')
        const events: SyncEvent[] = []
        tickDueSchedules(store, DUE + 1_000, (event) => events.push(event))
        expect(events.map((event) => (event as Extract<SyncEvent, { type: 'schedule-due' }>).namespace).sort())
            .toEqual(['ns-a', 'ns-b'])
        store.close()
    })
})

describe('schedule digest', () => {
    it('emits once per namespace per local day at/after 08:00', () => {
        const store = new Store(':memory:')
        const zone = hubTimeZone()
        const now = new Date(2026, 10, 24, 8, 5).getTime()
        store.schedules.createManual('ns', {
            title: '早报任务',
            kind: 'daily',
            atTime: '09:00',
            timezone: zone
        }, now)

        const events: SyncEvent[] = []
        const last = new Map<string, string>()
        expect(tickScheduleDigest(store, now, last, (event) => events.push(event))).toBe(true)
        expect(events).toHaveLength(1)
        expect(events[0]).toMatchObject({
            type: 'schedule-digest',
            namespace: 'ns',
            count: 1,
            nextTitle: '早报任务'
        })

        expect(tickScheduleDigest(store, now + 5_000, last, (event) => events.push(event))).toBe(false)
        expect(events).toHaveLength(1)
        store.close()
    })

    it('does not emit a late digest outside the 08:00 local hour', () => {
        const store = new Store(':memory:')
        const zone = hubTimeZone()
        const now = new Date(2026, 10, 24, 9, 5).getTime()
        store.schedules.createManual('ns', {
            title: '早报任务',
            kind: 'daily',
            atTime: '10:00',
            timezone: zone
        }, now)
        const events: SyncEvent[] = []
        expect(tickScheduleDigest(store, now, new Map(), (event) => events.push(event))).toBe(false)
        expect(events).toHaveLength(0)
        store.close()
    })

    it('reports silent and failed/needs-action counts', () => {
        const store = new Store(':memory:')
        const zone = hubTimeZone()
        const now = new Date(2026, 10, 24, 8, 5).getTime()
        const silent = store.schedules.createManual('ns', {
            title: '静默任务',
            kind: 'daily',
            atTime: '09:00',
            timezone: zone,
            notifyMode: 'silent'
        }, now)
        const normal = store.schedules.createManual('ns', {
            title: '普通任务',
            kind: 'daily',
            atTime: '10:00',
            timezone: zone,
            notifyMode: 'always'
        }, now)
        store.scheduleRuns.insertFinished({
            scheduleId: silent.id,
            namespace: 'ns',
            trigger: 'schedule',
            status: 'timeout',
            startedAt: now - 3_000,
            finishedAt: now - 2_000,
            error: 'timeout'
        })
        store.scheduleRuns.insertFinished({
            scheduleId: normal.id,
            namespace: 'ns',
            trigger: 'schedule',
            status: 'failed',
            startedAt: now - 2_000,
            finishedAt: now - 1_000,
            error: '1'
        })
        // Outside the 24h window: must not count.
        store.scheduleRuns.insertFinished({
            scheduleId: normal.id,
            namespace: 'ns',
            trigger: 'schedule',
            status: 'failed',
            startedAt: now - 26 * 3_600_000,
            finishedAt: now - 25 * 3_600_000,
            error: 'old'
        })

        const events: SyncEvent[] = []
        expect(tickScheduleDigest(store, now, new Map(), (event) => events.push(event))).toBe(true)
        expect(events[0]).toMatchObject({
            type: 'schedule-digest',
            namespace: 'ns',
            count: 2,
            silentCount: 1,
            failedCount: 2,
            needsActionCount: 1
        })
        store.close()
    })

    it('excludes ignored rows from digest counts and failure stats', () => {
        const store = new Store(':memory:')
        const zone = hubTimeZone()
        const now = new Date(2026, 10, 24, 8, 5).getTime()
        const ignored = store.schedules.createManual('ns', {
            title: '已收纳',
            kind: 'daily',
            atTime: '09:00',
            timezone: zone
        }, now)
        store.schedules.updateManual(ignored.id, 'ns', { ignored: true }, now)

        const events: SyncEvent[] = []
        // Only ignored rows: no digest at all.
        expect(tickScheduleDigest(store, now, new Map(), (event) => events.push(event))).toBe(false)
        expect(events).toHaveLength(0)

        const normal = store.schedules.createManual('ns', {
            title: '在用',
            kind: 'daily',
            atTime: '10:00',
            timezone: zone
        }, now)
        store.scheduleRuns.insertFinished({
            scheduleId: ignored.id,
            namespace: 'ns',
            trigger: 'schedule',
            status: 'failed',
            startedAt: now - 2_000,
            finishedAt: now - 1_000,
            error: '1'
        })
        store.scheduleRuns.insertFinished({
            scheduleId: normal.id,
            namespace: 'ns',
            trigger: 'schedule',
            status: 'failed',
            startedAt: now - 3_000,
            finishedAt: now - 2_000,
            error: '1'
        })

        expect(tickScheduleDigest(store, now, new Map(), (event) => events.push(event))).toBe(true)
        expect(events).toHaveLength(1)
        expect(events[0]).toMatchObject({
            type: 'schedule-digest',
            count: 1,
            silentCount: 0,
            failedCount: 1,
            needsActionCount: 1
        })
        store.close()
    })
})
