import { expect, it } from 'bun:test'
import { Database } from 'bun:sqlite'
import { mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { Store } from '.'

const NOW = Date.UTC(2026, 10, 24, 0, 0)

it('creates ignore/runAllowed columns at schema 42 on a fresh database', () => {
    const store = new Store(':memory:')
    try {
        const internalDb = (store as unknown as { db: Database }).db
        const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
        expect(version.user_version).toBe(49)
        const columns = (internalDb.prepare('PRAGMA table_info(schedules)').all() as Array<{ name: string }>)
            .map((column) => column.name)
        expect(columns).toContain('ignored')
        expect(columns).toContain('ignored_at')
        expect(columns).toContain('run_allowed')
    } finally {
        store.close()
    }
})

it('migrates v41 to v42, backfills ignored=0, and keeps data', () => {
    const dir = mkdtempSync(join(tmpdir(), 'hapi-schedules-v42-migration-'))
    try {
        const path = join(dir, 'hub.db')
        const before = new Store(path)
        const session = before.sessions.getOrCreateSession('schedule-v41', { path: '/tmp/schedule' }, null, 'default')
        const manual = before.schedules.createManual('default', {
            title: '手填',
            kind: 'daily',
            atTime: '09:00',
            timezone: 'Asia/Shanghai'
        }, NOW)
        const snapshot = before.schedules.upsertWindows('default', [{
            externalId: '\\DouyinMonitor',
            title: 'DouyinMonitor',
            kind: 'daily',
            atTime: '09:17',
            timezone: 'Asia/Shanghai',
            nextAt: NOW + 60_000,
            taskPath: '\\Hapi\\DouyinMonitor',
            taskName: 'DouyinMonitor',
            runAllowed: true
        }], NOW)
        const windowsId = snapshot.changedIds[0]!
        before.close()

        const legacy = new Database(path)
        legacy.exec(`
            ALTER TABLE schedules DROP COLUMN ignored;
            ALTER TABLE schedules DROP COLUMN ignored_at;
            ALTER TABLE schedules DROP COLUMN run_allowed;
            PRAGMA user_version = 41;
        `)
        legacy.close()

        const migrated = new Store(path)
        try {
            const internalDb = (migrated as unknown as { db: Database }).db
            const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
            expect(version.user_version).toBe(49)

            const manualRow = migrated.schedules.get(manual.id, 'default')!
            expect(manualRow.title).toBe('手填')
            expect(manualRow.ignored).toBe(false)
            expect(manualRow.ignoredAt).toBeNull()
            expect(manualRow.runAllowed).toBeNull()

            const windowsRow = migrated.schedules.get(windowsId, 'default')!
            expect(windowsRow.externalId).toBe('\\DouyinMonitor')
            expect(windowsRow.ignored).toBe(false)
            // The dropped column had no v41 value; a new snapshot repopulates it.
            expect(windowsRow.runAllowed).toBeNull()
            migrated.schedules.upsertWindows('default', [{
                externalId: '\\DouyinMonitor',
                title: 'DouyinMonitor',
                kind: 'daily',
                atTime: '09:17',
                timezone: 'Asia/Shanghai',
                nextAt: NOW + 60_000,
                taskPath: '\\Hapi\\DouyinMonitor',
                taskName: 'DouyinMonitor',
                runAllowed: false
            }], NOW + 10)
            expect(migrated.schedules.get(windowsId, 'default')?.runAllowed).toBe(false)
            expect(migrated.sessions.getSession(session.id)?.id).toBe(session.id)
        } finally {
            migrated.close()
        }

        // Reopening is a no-op and keeps the backfilled values.
        const restarted = new Store(path)
        try {
            const internalDb = (restarted as unknown as { db: Database }).db
            const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
            expect(version.user_version).toBe(49)
            expect(restarted.schedules.get(manual.id, 'default')?.ignored).toBe(false)
            expect(restarted.schedules.get(windowsId, 'default')?.runAllowed).toBe(false)
        } finally {
            restarted.close()
        }
    } finally {
        Bun.gc(true)
        rmSync(dir, { recursive: true, force: true, maxRetries: 10, retryDelay: 50 })
    }
})
