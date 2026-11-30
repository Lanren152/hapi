import { expect, it } from 'bun:test'
import { Database } from 'bun:sqlite'
import { mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { Store } from '.'

it('adds schedules.alias to a v38 DB and keeps existing rows', () => {
    const dir = mkdtempSync(join(tmpdir(), 'hapi-schedules-v39-migration-'))
    try {
        const path = join(dir, 'hub.db')
        const before = new Store(path)
        const session = before.sessions.getOrCreateSession('schedule-v38', { path: '/tmp/schedule' }, null, 'default')
        const created = before.schedules.createManual('default', {
            title: '旧日程',
            kind: 'daily',
            atTime: '09:00',
            timezone: 'Asia/Shanghai'
        }, Date.UTC(2026, 10, 24, 0, 0))
        before.close()

        const legacy = new Database(path)
        legacy.exec('ALTER TABLE schedules DROP COLUMN alias; PRAGMA user_version = 38;')
        legacy.close()

        const migrated = new Store(path)
        try {
            const internalDb = (migrated as unknown as { db: Database }).db
            const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
            expect(version.user_version).toBe(47)
            const columns = (internalDb.prepare('PRAGMA table_info(schedules)').all() as Array<{ name: string }>)
                .map((column) => column.name)
            expect(columns).toContain('alias')
            expect(migrated.sessions.getSession(session.id)?.id).toBe(session.id)
            expect(migrated.schedules.get(created.id, 'default')?.title).toBe('旧日程')
            expect(migrated.schedules.get(created.id, 'default')?.alias).toBeNull()

            const updated = migrated.schedules.updateManual(created.id, 'default', { alias: '大白话' })
            expect(updated.outcome).toBe('updated')
            if (updated.outcome !== 'updated') throw new Error('unreachable')
            expect(updated.schedule.alias).toBe('大白话')
        } finally {
            migrated.close()
        }

        const restarted = new Store(path)
        try {
            expect(restarted.schedules.get(created.id, 'default')?.alias).toBe('大白话')
        } finally {
            restarted.close()
        }
    } finally {
        Bun.gc(true)
        rmSync(dir, { recursive: true, force: true, maxRetries: 10, retryDelay: 50 })
    }
})
