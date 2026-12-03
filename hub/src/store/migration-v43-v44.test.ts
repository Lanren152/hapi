import { expect, it } from 'bun:test'
import { Database } from 'bun:sqlite'
import { mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { Store } from '.'

const NOW = Date.UTC(2026, 10, 24, 0, 0)

it('creates schedules.follow_up at schema 44 on a fresh database', () => {
    const store = new Store(':memory:')
    try {
        const internalDb = (store as unknown as { db: Database }).db
        const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
        expect(version.user_version).toBe(49)
        const columns = (internalDb.prepare('PRAGMA table_info(schedules)').all() as Array<{ name: string }>)
            .map((column) => column.name)
        expect(columns).toContain('follow_up')
    } finally {
        store.close()
    }
})

it('migrates v43 to v44 without losing schedules or Windows state', () => {
    const dir = mkdtempSync(join(tmpdir(), 'hapi-schedules-v44-migration-'))
    try {
        const path = join(dir, 'hub.db')
        const before = new Store(path)
        const session = before.sessions.getOrCreateSession('schedule-v43', { path: '/tmp/schedule' }, null, 'default')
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
            ALTER TABLE schedules DROP COLUMN follow_up;
            PRAGMA user_version = 43;
        `)
        legacy.close()

        const migrated = new Store(path)
        try {
            const internalDb = (migrated as unknown as { db: Database }).db
            const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
            expect(version.user_version).toBe(49)

            expect(migrated.schedules.get(manual.id, 'default')).toMatchObject({
                title: '手填',
                followUp: null
            })
            expect(migrated.schedules.get(windowsId, 'default')).toMatchObject({
                externalId: '\\DouyinMonitor',
                taskPath: '\\Hapi\\DouyinMonitor',
                runAllowed: true,
                followUp: null
            })
            expect(migrated.sessions.getSession(session.id)?.id).toBe(session.id)

            migrated.schedules.upsertWindows('default', [{
                externalId: '\\DouyinMonitor',
                title: 'DouyinMonitor',
                kind: 'daily',
                atTime: '09:17',
                timezone: 'Asia/Shanghai',
                nextAt: NOW + 60_000,
                followUp: { reviewBatches: 2, reviewItems: 5, fillPending: 1 }
            }], NOW + 10)
            expect(migrated.schedules.get(windowsId, 'default')?.followUp).toEqual({
                reviewBatches: 2,
                reviewItems: 5,
                fillPending: 1
            })
        } finally {
            migrated.close()
        }

        const restarted = new Store(path)
        try {
            const internalDb = (restarted as unknown as { db: Database }).db
            const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
            expect(version.user_version).toBe(49)
            expect(restarted.schedules.get(manual.id, 'default')?.followUp).toBeNull()
            expect(restarted.schedules.get(windowsId, 'default')?.followUp).toEqual({
                reviewBatches: 2,
                reviewItems: 5,
                fillPending: 1
            })
        } finally {
            restarted.close()
        }
    } finally {
        Bun.gc(true)
        rmSync(dir, { recursive: true, force: true, maxRetries: 10, retryDelay: 50 })
    }
})
