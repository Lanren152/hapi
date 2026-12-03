import { expect, it } from 'bun:test'
import { Database } from 'bun:sqlite'
import { mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { Store } from '.'

const NOW = Date.UTC(2026, 10, 24, 0, 0)

it('creates schedule_commands.payload at schema 43 on a fresh database', () => {
    const store = new Store(':memory:')
    try {
        const internalDb = (store as unknown as { db: Database }).db
        const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
        expect(version.user_version).toBe(49)
        const columns = (internalDb.prepare('PRAGMA table_info(schedule_commands)').all() as Array<{ name: string }>)
            .map((column) => column.name)
        expect(columns).toContain('payload')
    } finally {
        store.close()
    }
})

it('migrates v42 to v43: rebuilds the action CHECK and keeps command rows', () => {
    const dir = mkdtempSync(join(tmpdir(), 'hapi-schedules-v43-migration-'))
    try {
        const path = join(dir, 'hub.db')
        const before = new Store(path)
        const snapshot = before.schedules.upsertWindows('default', [{
            externalId: '\\DouyinMonitor',
            title: 'DouyinMonitor',
            kind: 'daily',
            atTime: '09:17',
            timezone: 'Asia/Shanghai',
            nextAt: NOW + 60_000
        }], NOW)
        const scheduleId = snapshot.changedIds[0]!
        const command = before.scheduleCommands.create({
            namespace: 'default',
            scheduleId,
            action: 'enable',
            requestedVia: 'app',
            now: NOW
        }).command
        before.close()

        const legacy = new Database(path)
        legacy.exec(`
            DROP INDEX IF EXISTS idx_schedule_commands_namespace_status;
            DROP INDEX IF EXISTS idx_schedule_commands_schedule_created;
            CREATE TABLE schedule_commands_v42 (
                id TEXT PRIMARY KEY,
                namespace TEXT NOT NULL,
                schedule_id TEXT NOT NULL REFERENCES schedules(id) ON DELETE CASCADE,
                action TEXT NOT NULL CHECK (action IN ('enable', 'disable', 'run')),
                status TEXT NOT NULL CHECK (status IN ('pending', 'dispatched', 'done', 'failed')),
                requested_via TEXT,
                created_at INTEGER NOT NULL,
                dispatched_at INTEGER,
                finished_at INTEGER,
                result TEXT
            );
            INSERT INTO schedule_commands_v42 (
                id, namespace, schedule_id, action, status, requested_via,
                created_at, dispatched_at, finished_at, result
            )
            SELECT id, namespace, schedule_id, action, status, requested_via,
                created_at, dispatched_at, finished_at, result
            FROM schedule_commands;
            DROP TABLE schedule_commands;
            ALTER TABLE schedule_commands_v42 RENAME TO schedule_commands;
            CREATE INDEX idx_schedule_commands_namespace_status
                ON schedule_commands(namespace, status, created_at);
            CREATE INDEX idx_schedule_commands_schedule_created
                ON schedule_commands(schedule_id, created_at DESC);
            PRAGMA user_version = 42;
        `)
        legacy.close()

        const migrated = new Store(path)
        try {
            const internalDb = (migrated as unknown as { db: Database }).db
            const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
            expect(version.user_version).toBe(49)
            const columns = (internalDb.prepare('PRAGMA table_info(schedule_commands)').all() as Array<{ name: string }>)
                .map((column) => column.name)
            expect(columns).toContain('payload')

            const kept = migrated.scheduleCommands.get(command.id, 'default')!
            expect(kept.status).toBe('pending')
            expect(kept.payload).toBeNull()

            // The rebuilt CHECK must accept retime.
            const retime = migrated.scheduleCommands.create({
                namespace: 'default',
                scheduleId,
                action: 'retime',
                payload: { atTime: '08:30' },
                requestedVia: 'app',
                now: NOW + 10
            })
            expect(retime.command.action).toBe('retime')
            expect(retime.command.payload).toEqual({ atTime: '08:30' })
        } finally {
            migrated.close()
        }

        const restarted = new Store(path)
        try {
            const internalDb = (restarted as unknown as { db: Database }).db
            const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
            expect(version.user_version).toBe(49)
            expect(restarted.scheduleCommands.get(command.id, 'default')?.payload).toBeNull()
        } finally {
            restarted.close()
        }
    } finally {
        Bun.gc(true)
        rmSync(dir, { recursive: true, force: true, maxRetries: 10, retryDelay: 50 })
    }
})
