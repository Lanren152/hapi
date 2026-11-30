import { describe, expect, it } from 'bun:test'
import { Store } from './index'

const NOW = Date.UTC(2026, 10, 24, 0, 0)

function createStore(): Store {
    return new Store(':memory:')
}

describe('event triggers store', () => {
    it('upserts one trigger per schedule with defaults and stable identity', () => {
        const store = createStore()
        const schedule = store.schedules.createManual('ns', {
            title: '事件例程',
            kind: 'daily',
            atTime: '09:00',
            timezone: 'Asia/Shanghai',
            runMode: 'agent',
            prompt: '处理事件'
        }, NOW)

        const first = store.eventTriggers.upsert('ns', schedule.id, {}, NOW)
        expect(first).toMatchObject({
            namespace: 'ns',
            scheduleId: schedule.id,
            logName: 'Application',
            provider: null,
            eventId: null,
            level: null,
            cooldownMs: 60_000,
            enabled: true,
            createdAt: NOW,
            updatedAt: NOW
        })

        const second = store.eventTriggers.upsert('ns', schedule.id, {
            logName: 'System',
            provider: 'Service Control Manager',
            eventId: 7036,
            level: 'warning',
            cooldownMs: 30_000,
            enabled: false
        }, NOW + 10)
        expect(second.id).toBe(first.id)
        expect(second).toMatchObject({
            logName: 'System',
            provider: 'Service Control Manager',
            eventId: 7036,
            level: 'warning',
            cooldownMs: 30_000,
            enabled: false,
            createdAt: NOW,
            updatedAt: NOW + 10
        })
        store.close()
    })

    it('isolates namespaces, lists only enabled, and deletes', () => {
        const store = createStore()
        const schedule = store.schedules.createManual('ns', {
            title: 'A', kind: 'daily', atTime: '09:00', timezone: 'Asia/Shanghai',
            runMode: 'agent', prompt: 'a'
        }, NOW)
        const otherSchedule = store.schedules.createManual('other', {
            title: 'B', kind: 'daily', atTime: '09:00', timezone: 'Asia/Shanghai',
            runMode: 'agent', prompt: 'b'
        }, NOW)

        const enabled = store.eventTriggers.upsert('ns', schedule.id, { eventId: 1 }, NOW)
        store.eventTriggers.upsert('ns', schedule.id, { eventId: 1, enabled: false }, NOW + 1)
        store.eventTriggers.upsert('other', otherSchedule.id, { eventId: 2 }, NOW)

        expect(store.eventTriggers.listEnabled('ns')).toHaveLength(0)
        expect(store.eventTriggers.listEnabled('other')).toHaveLength(1)
        expect(store.eventTriggers.getBySchedule('other', schedule.id)).toBeNull()
        expect(store.eventTriggers.getById('other', enabled.id)).toBeNull()

        store.eventTriggers.upsert('ns', schedule.id, { eventId: 1 }, NOW + 2)
        expect(store.eventTriggers.listEnabled('ns')).toHaveLength(1)
        expect(store.eventTriggers.getById('ns', enabled.id)?.id).toBe(enabled.id)

        expect(store.eventTriggers.delete('ns', schedule.id)).toBe(true)
        expect(store.eventTriggers.delete('ns', schedule.id)).toBe(false)
        expect(store.eventTriggers.getBySchedule('ns', schedule.id)).toBeNull()
        store.close()
    })
})
