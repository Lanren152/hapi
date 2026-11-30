import { expect, it } from 'bun:test'
import { Database } from 'bun:sqlite'
import { mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { Store } from '.'

const NOW = Date.UTC(2026, 10, 24, 0, 0)

it('creates the command queue at schema 41 on a fresh database', () => {
    const store = new Store(':memory:')
    try {
        const internalDb = (store as unknown as { db: Database }).db
        const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
        expect(version.user_version).toBe(47)
        const scheduleColumns = (internalDb.prepare('PRAGMA table_info(schedules)').all() as Array<{ name: string }>)
            .map((column) => column.name)
        expect(scheduleColumns).toContain('task_path')
        expect(scheduleColumns).toContain('task_name')
        const tables = (internalDb.prepare(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'schedule_commands'"
        ).all() as Array<{ name: string }>)
        expect(tables).toHaveLength(1)
    } finally {
        store.close()
    }
})

it('migrates a v40 database to v41 and keeps schedules + commands working', () => {
    const dir = mkdtempSync(join(tmpdir(), 'hapi-schedules-v41-migration-'))
    try {
        const path = join(dir, 'hub.db')
        const before = new Store(path)
        const session = before.sessions.getOrCreateSession('schedule-v40', { path: '/tmp/schedule' }, null, 'default')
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
            taskName: 'DouyinMonitor'
        }], NOW)
        const windowsId = snapshot.changedIds[0]!
        const command = before.scheduleCommands.create({
            namespace: 'default',
            scheduleId: windowsId,
            action: 'disable',
            requestedVia: 'app',
            now: NOW
        }).command
        before.close()

        const legacy = new Database(path)
        legacy.exec(`
            DROP TABLE schedule_commands;
            ALTER TABLE schedules DROP COLUMN task_path;
            ALTER TABLE schedules DROP COLUMN task_name;
            PRAGMA user_version = 40;
        `)
        legacy.close()

        const migrated = new Store(path)
        try {
            const internalDb = (migrated as unknown as { db: Database }).db
            const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
            expect(version.user_version).toBe(47)
            const columns = (internalDb.prepare('PRAGMA table_info(schedules)').all() as Array<{ name: string }>)
                .map((column) => column.name)
            expect(columns).toContain('task_path')
            expect(columns).toContain('task_name')
            expect(migrated.schedules.get(manual.id, 'default')?.title).toBe('手填')
            expect(migrated.schedules.get(windowsId, 'default')?.externalId).toBe('\\DouyinMonitor')
            expect(migrated.sessions.getSession(session.id)?.id).toBe(session.id)

            // Old task identity was lost with the dropped columns; new
            // snapshots repopulate it.
            migrated.schedules.upsertWindows('default', [{
                externalId: '\\DouyinMonitor',
                title: 'DouyinMonitor',
                kind: 'daily',
                atTime: '09:17',
                timezone: 'Asia/Shanghai',
                nextAt: NOW + 60_000,
                taskPath: '\\Hapi\\DouyinMonitor',
                taskName: 'DouyinMonitor'
            }], NOW + 10)
            expect(migrated.schedules.get(windowsId, 'default')?.taskPath).toBe('\\Hapi\\DouyinMonitor')

            const fresh = migrated.scheduleCommands.create({
                namespace: 'default',
                scheduleId: windowsId,
                action: 'run',
                requestedVia: 'app',
                now: NOW + 20
            }).command
            expect(fresh.scheduleId).toBe(windowsId)
            expect(migrated.scheduleCommands.list(windowsId)).toHaveLength(1)
            expect(migrated.scheduleCommands.get(command.id, 'default')).toBeNull()

            // FK cascade: hard-deleting the schedule drops its commands.
            internalDb.prepare('DELETE FROM schedules WHERE id = ?').run(windowsId)
            expect(migrated.scheduleCommands.list(windowsId)).toHaveLength(0)
        } finally {
            migrated.close()
        }

        const restarted = new Store(path)
        try {
            const internalDb = (restarted as unknown as { db: Database }).db
            const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
            expect(version.user_version).toBe(47)
            expect(restarted.schedules.get(manual.id, 'default')?.title).toBe('手填')
            expect(restarted.scheduleCommands.list(manual.id)).toHaveLength(0)
        } finally {
            restarted.close()
        }
    } finally {
        Bun.gc(true)
        rmSync(dir, { recursive: true, force: true, maxRetries: 10, retryDelay: 50 })
    }
})
