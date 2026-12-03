import { expect, it } from 'bun:test'
import { Database } from 'bun:sqlite'
import { mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { Store } from '.'

const NOW = Date.UTC(2026, 10, 24, 0, 0)

it('creates event_triggers at schema 47 on a fresh database', () => {
    const store = new Store(':memory:')
    try {
        const internalDb = (store as unknown as { db: Database }).db
        const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
        expect(version.user_version).toBe(49)
        const tables = internalDb.prepare(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'event_triggers'"
        ).all() as Array<{ name: string }>
        expect(tables).toHaveLength(1)
        const indexes = internalDb.prepare(
            "SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'event_triggers'"
        ).all() as Array<{ name: string }>
        expect(indexes.map((row) => row.name)).toContain('idx_event_triggers_namespace_enabled')
    } finally {
        store.close()
    }
})

it('migrates v46 to v47 on a temp database and is idempotent', () => {
    const dir = mkdtempSync(join(tmpdir(), 'hapi-schedules-v47-migration-'))
    const path = join(dir, 'hub.db')
    console.log('[migration-v46-v47] temp db:', path)
    try {
        const before = new Store(path)
        const schedule = before.schedules.createManual('default', {
            title: '事件例程',
            kind: 'daily',
            atTime: '09:00',
            timezone: 'Asia/Shanghai',
            runMode: 'agent',
            prompt: '处理事件'
        }, NOW)
        before.eventTriggers.upsert('default', schedule.id, {
            logName: 'System',
            provider: 'Service Control Manager',
            eventId: 7036,
            level: 'error',
            cooldownMs: 30_000
        }, NOW)
        before.close()

        // Roll the temp DB back to v46 (no event_triggers table).
        const legacy = new Database(path)
        legacy.exec('DROP TABLE event_triggers; PRAGMA user_version = 46;')
        legacy.close()

        const migrated = new Store(path)
        let triggerId = ''
        try {
            const internalDb = (migrated as unknown as { db: Database }).db
            const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
            expect(version.user_version).toBe(49)
            expect(migrated.schedules.get(schedule.id, 'default')?.title).toBe('事件例程')
            expect(migrated.eventTriggers.getBySchedule('default', schedule.id)).toBeNull()

            const trigger = migrated.eventTriggers.upsert('default', schedule.id, {
                logName: 'Application',
                eventId: 1000
            }, NOW + 10)
            triggerId = trigger.id
            expect(trigger).toMatchObject({
                scheduleId: schedule.id,
                logName: 'Application',
                provider: null,
                eventId: 1000,
                level: null,
                cooldownMs: 60_000,
                enabled: true
            })
        } finally {
            migrated.close()
        }

        const restarted = new Store(path)
        try {
            const internalDb = (restarted as unknown as { db: Database }).db
            const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
            expect(version.user_version).toBe(49)
            expect(restarted.eventTriggers.getById('default', triggerId)?.eventId).toBe(1000)
        } finally {
            restarted.close()
        }
    } finally {
        Bun.gc(true)
        rmSync(dir, { recursive: true, force: true, maxRetries: 10, retryDelay: 50 })
    }
})
