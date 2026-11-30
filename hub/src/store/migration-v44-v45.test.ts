import { expect, it } from 'bun:test'
import { Database } from 'bun:sqlite'
import { mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { Store } from '.'

const NOW = Date.UTC(2026, 10, 24, 0, 0)

it('creates schedules.logon_delay_ms at schema 45 on a fresh database', () => {
    const store = new Store(':memory:')
    try {
        const internalDb = (store as unknown as { db: Database }).db
        const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
        expect(version.user_version).toBe(47)
        const columns = (internalDb.prepare('PRAGMA table_info(schedules)').all() as Array<{ name: string }>)
            .map((column) => column.name)
        expect(columns).toContain('logon_delay_ms')
    } finally {
        store.close()
    }
})

it('migrates a v44 database to v45 idempotently', () => {
    const dir = mkdtempSync(join(tmpdir(), 'hapi-schedules-v45-migration-'))
    const path = join(dir, 'hub.db')
    console.log('[migration-v44-v45] temp db:', path)
    try {
        const before = new Store(path)
        const manual = before.schedules.createManual('default', {
            title: '手填',
            kind: 'daily',
            atTime: '09:00',
            timezone: 'Asia/Shanghai'
        }, NOW)
        const logon = before.schedules.upsertWindows('default', [{
            externalId: '\\cc-connect',
            title: 'cc-connect',
            kind: 'logon',
            timezone: 'Asia/Shanghai',
            nextAt: null
        }], NOW).changedIds[0]!
        before.close()

        // Roll the temp DB back to the v44 shape: no logon_delay_ms.
        const legacy = new Database(path)
        legacy.exec(`
            ALTER TABLE schedules DROP COLUMN logon_delay_ms;
            PRAGMA user_version = 44;
        `)
        legacy.close()

        const migrated = new Store(path)
        try {
            const internalDb = (migrated as unknown as { db: Database }).db
            const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
            expect(version.user_version).toBe(47)
            const columns = (internalDb.prepare('PRAGMA table_info(schedules)').all() as Array<{ name: string }>)
                .map((column) => column.name)
            expect(columns).toContain('logon_delay_ms')

            expect(migrated.schedules.get(manual.id, 'default')?.title).toBe('手填')
            expect(migrated.schedules.get(logon, 'default')).toMatchObject({
                externalId: '\\cc-connect',
                kind: 'logon',
                logonDelayMs: null
            })

            // The collector can report the delay after the command is applied.
            migrated.schedules.upsertWindows('default', [{
                externalId: '\\cc-connect',
                title: 'cc-connect',
                kind: 'logon',
                timezone: 'Asia/Shanghai',
                nextAt: null,
                logonDelayMs: 60_000
            }], NOW + 10)
            expect(migrated.schedules.get(logon, 'default')?.logonDelayMs).toBe(60_000)
        } finally {
            migrated.close()
        }

        const restarted = new Store(path)
        try {
            const internalDb = (restarted as unknown as { db: Database }).db
            const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
            expect(version.user_version).toBe(47)
            expect(restarted.schedules.get(manual.id, 'default')?.logonDelayMs).toBeNull()
            expect(restarted.schedules.get(logon, 'default')?.logonDelayMs).toBe(60_000)
        } finally {
            restarted.close()
        }
    } finally {
        Bun.gc(true)
        rmSync(dir, { recursive: true, force: true, maxRetries: 10, retryDelay: 50 })
    }
})
