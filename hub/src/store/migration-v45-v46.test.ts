import { expect, it } from 'bun:test'
import { Database } from 'bun:sqlite'
import { mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { Store } from '.'

const NOW = Date.UTC(2026, 10, 24, 0, 0)

it('creates file_triggers at schema 46 on a fresh database', () => {
    const store = new Store(':memory:')
    try {
        const internalDb = (store as unknown as { db: Database }).db
        const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
        expect(version.user_version).toBe(47)
        const tables = internalDb.prepare(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'file_triggers'"
        ).all() as Array<{ name: string }>
        expect(tables).toHaveLength(1)
        const indexes = internalDb.prepare(
            "SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'file_triggers'"
        ).all() as Array<{ name: string }>
        expect(indexes.map((row) => row.name)).toContain('idx_file_triggers_namespace_enabled')
    } finally {
        store.close()
    }
})

it('migrates v45 to v46 on a temp database and is idempotent', () => {
    const dir = mkdtempSync(join(tmpdir(), 'hapi-schedules-v46-migration-'))
    const path = join(dir, 'hub.db')
    console.log('[migration-v45-v46] temp db:', path)
    try {
        const before = new Store(path)
        const schedule = before.schedules.createManual('default', {
            title: '文件例程',
            kind: 'daily',
            atTime: '09:00',
            timezone: 'Asia/Shanghai',
            runMode: 'agent',
            prompt: '整理新文件'
        }, NOW)
        before.fileTriggers.upsert('default', schedule.id, {
            path: '/data/inbox',
            events: ['created', 'modified'],
            debounceMs: 3000
        }, NOW)
        before.close()

        // Roll the temp DB back to v45 (no file_triggers table).
        const legacy = new Database(path)
        legacy.exec('DROP TABLE file_triggers; PRAGMA user_version = 45;')
        legacy.close()

        const migrated = new Store(path)
        let triggerId = ''
        try {
            const internalDb = (migrated as unknown as { db: Database }).db
            const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
            expect(version.user_version).toBe(47)
            expect(migrated.schedules.get(schedule.id, 'default')?.title).toBe('文件例程')
            expect(migrated.fileTriggers.getBySchedule('default', schedule.id)).toBeNull()

            const trigger = migrated.fileTriggers.upsert('default', schedule.id, {
                path: '/data/inbox',
                pattern: '**/*.md',
                events: ['deleted', 'created'],
                debounceMs: 5000
            }, NOW + 10)
            triggerId = trigger.id
            expect(trigger).toMatchObject({
                scheduleId: schedule.id,
                path: '/data/inbox',
                pattern: '**/*.md',
                events: ['created', 'deleted'],
                debounceMs: 5000,
                enabled: true
            })
        } finally {
            migrated.close()
        }

        const restarted = new Store(path)
        try {
            const internalDb = (restarted as unknown as { db: Database }).db
            const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
            expect(version.user_version).toBe(47)
            expect(restarted.fileTriggers.getById('default', triggerId)?.path).toBe('/data/inbox')
        } finally {
            restarted.close()
        }
    } finally {
        Bun.gc(true)
        rmSync(dir, { recursive: true, force: true, maxRetries: 10, retryDelay: 50 })
    }
})
