import { expect, it } from 'bun:test'
import { Database } from 'bun:sqlite'
import { mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { Store } from '.'

it('upgrades a v35 database to the current schedules schema without losing data, idempotently', () => {
    const dir = mkdtempSync(join(tmpdir(), 'hapi-schedules-v36-migration-'))
    try {
        const path = join(dir, 'hub.db')
        const before = new Store(path)
        const session = before.sessions.getOrCreateSession('schedule-v35', { path: '/tmp/schedule' }, null, 'default')
        before.close()

        const legacy = new Database(path)
        legacy.exec('DROP TABLE schedules; PRAGMA user_version = 35;')
        legacy.close()

        const migrated = new Store(path)
        try {
            const internalDb = (migrated as unknown as { db: Database }).db
            const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
            expect(version.user_version).toBe(47)
            const tables = internalDb.prepare(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'schedules'"
            ).all() as Array<{ name: string }>
            expect(tables).toHaveLength(1)
            expect(migrated.sessions.getSession(session.id)?.id).toBe(session.id)

            const created = migrated.schedules.createManual('default', {
                title: '迁移后可用',
                kind: 'daily',
                atTime: '09:00',
                timezone: 'Asia/Shanghai'
            }, Date.UTC(2026, 10, 24, 0, 0))
            expect(migrated.schedules.list('default').map((row) => row.id)).toContain(created.id)
        } finally {
            migrated.close()
        }

        // Reopening a current DB must not attempt the migration again or fail.
        const restarted = new Store(path)
        try {
            const internalDb = (restarted as unknown as { db: Database }).db
            const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
            expect(version.user_version).toBe(47)
            expect(restarted.schedules.list('default')).toHaveLength(1)
        } finally {
            restarted.close()
        }
    } finally {
        Bun.gc(true)
        rmSync(dir, { recursive: true, force: true, maxRetries: 10, retryDelay: 50 })
    }
})
