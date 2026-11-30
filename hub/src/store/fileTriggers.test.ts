import { describe, expect, it } from 'bun:test'
import { Store } from './index'

const NOW = Date.UTC(2026, 10, 24, 0, 0)

function createStore(): Store {
    return new Store(':memory:')
}

describe('file triggers store', () => {
    it('upserts one trigger per schedule with defaults and stable identity', () => {
        const store = createStore()
        const schedule = store.schedules.createManual('ns', {
            title: '文件例程',
            kind: 'daily',
            atTime: '09:00',
            timezone: 'Asia/Shanghai',
            runMode: 'agent',
            prompt: '处理新文件'
        }, NOW)

        const first = store.fileTriggers.upsert('ns', schedule.id, {
            path: '/data/inbox'
        }, NOW)
        expect(first).toMatchObject({
            namespace: 'ns',
            scheduleId: schedule.id,
            path: '/data/inbox',
            pattern: '*',
            events: ['created', 'deleted', 'modified'],
            debounceMs: 5000,
            enabled: true,
            createdAt: NOW,
            updatedAt: NOW
        })

        const second = store.fileTriggers.upsert('ns', schedule.id, {
            path: '/data/inbox/v2',
            pattern: '**/*.md',
            events: ['modified', 'created', 'modified'],
            debounceMs: 3000,
            enabled: false
        }, NOW + 10)
        expect(second.id).toBe(first.id)
        expect(second).toMatchObject({
            path: '/data/inbox/v2',
            pattern: '**/*.md',
            events: ['created', 'modified'],
            debounceMs: 3000,
            enabled: false,
            createdAt: NOW,
            updatedAt: NOW + 10
        })
        store.close()
    })

    it('isolates namespaces and lists only enabled triggers', () => {
        const store = createStore()
        const schedule = store.schedules.createManual('ns', {
            title: 'A', kind: 'daily', atTime: '09:00', timezone: 'Asia/Shanghai',
            runMode: 'agent', prompt: 'a'
        }, NOW)
        const otherSchedule = store.schedules.createManual('other', {
            title: 'B', kind: 'daily', atTime: '09:00', timezone: 'Asia/Shanghai',
            runMode: 'agent', prompt: 'b'
        }, NOW)

        const enabled = store.fileTriggers.upsert('ns', schedule.id, {
            path: '/data/a', events: ['created']
        }, NOW)
        store.fileTriggers.upsert('ns', schedule.id, {
            path: '/data/a', events: ['created'], enabled: false
        }, NOW + 1)
        store.fileTriggers.upsert('other', otherSchedule.id, {
            path: '/data/b', events: ['deleted']
        }, NOW)

        expect(store.fileTriggers.listEnabled('ns')).toHaveLength(0)
        expect(store.fileTriggers.listEnabled('other')).toHaveLength(1)
        expect(store.fileTriggers.listEnabled('other')[0]?.scheduleId).toBe(otherSchedule.id)
        expect(store.fileTriggers.getBySchedule('other', schedule.id)).toBeNull()

        store.fileTriggers.upsert('ns', schedule.id, { path: '/data/a' }, NOW + 2)
        expect(store.fileTriggers.listEnabled('ns')).toHaveLength(1)
        expect(store.fileTriggers.getBySchedule('ns', schedule.id)?.id).toBe(enabled.id)

        expect(store.fileTriggers.delete('ns', schedule.id)).toBe(true)
        expect(store.fileTriggers.delete('ns', schedule.id)).toBe(false)
        expect(store.fileTriggers.getBySchedule('ns', schedule.id)).toBeNull()
        store.close()
    })
})
