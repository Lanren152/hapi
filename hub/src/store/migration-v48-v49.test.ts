import { expect, it } from 'bun:test'
import { Database } from 'bun:sqlite'
import { mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { Store } from '.'

it('creates session_redirects at schema 49 on a fresh database', () => {
    const store = new Store(':memory:')
    try {
        const internalDb = (store as unknown as { db: Database }).db
        const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
        expect(version.user_version).toBe(49)
        const table = internalDb.prepare(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'session_redirects'"
        ).get() as { name: string } | null
        expect(table?.name).toBe('session_redirects')
        const index = internalDb.prepare(
            "SELECT name FROM sqlite_master WHERE type = 'index' AND name = 'idx_session_redirects_namespace_new'"
        ).get() as { name: string } | null
        expect(index?.name).toBe('idx_session_redirects_namespace_new')
    } finally {
        store.close()
    }
})

it('upgrades a v48 database by adding session_redirects', () => {
    const dir = mkdtempSync(join(tmpdir(), 'hapi-session-redirects-v49-'))
    try {
        const path = join(dir, 'hub.db')
        const before = new Store(path)
        before.close()

        const legacy = new Database(path)
        legacy.exec(`
            DROP TABLE session_redirects;
            PRAGMA user_version = 48;
        `)
        legacy.close()

        const migrated = new Store(path)
        try {
            const internalDb = (migrated as unknown as { db: Database }).db
            const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
            expect(version.user_version).toBe(49)
            migrated.sessionRedirects.record('old', 'new', 'default', 1)
            expect(migrated.sessionRedirects.resolve('old', 'default')).toBe('new')
        } finally {
            migrated.close()
        }
    } finally {
        Bun.gc(true)
        rmSync(dir, { recursive: true, force: true, maxRetries: 10, retryDelay: 50 })
    }
})
