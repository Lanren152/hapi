import { expect, it } from 'bun:test'
import { Database } from 'bun:sqlite'
import { mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { Store } from '.'

it('adds routine-center columns and schedule_runs to a v37 DB without losing rows', () => {
    const dir = mkdtempSync(join(tmpdir(), 'hapi-schedules-v38-migration-'))
    try {
        const path = join(dir, 'hub.db')
        const before = new Store(path)
        const session = before.sessions.getOrCreateSession('schedule-v37', { path: '/tmp/schedule' }, null, 'default')
        before.close()

        const legacy = new Database(path)
        legacy.exec(`
            DROP TABLE schedule_runs;
            DROP TABLE schedules;
            CREATE TABLE schedules (
                id TEXT PRIMARY KEY,
                namespace TEXT NOT NULL,
                source TEXT NOT NULL CHECK (source IN ('manual', 'windows')),
                external_id TEXT,
                title TEXT NOT NULL,
                note TEXT,
                kind TEXT NOT NULL CHECK (kind IN ('daily', 'weekly', 'monthly', 'interval', 'logon', 'once')),
                at_time TEXT,
                weekdays TEXT,
                month_day INTEGER,
                interval_ms INTEGER,
                timezone TEXT NOT NULL,
                enabled INTEGER NOT NULL DEFAULT 1,
                remind_before_min INTEGER NOT NULL DEFAULT 0,
                next_at INTEGER,
                last_fired_at INTEGER,
                last_run_at INTEGER,
                last_result INTEGER,
                removed_at INTEGER,
                updated_at INTEGER NOT NULL,
                UNIQUE(namespace, source, external_id)
            );
            INSERT INTO schedules (
                id, namespace, source, external_id, title, note, kind, at_time,
                weekdays, month_day, interval_ms, timezone, enabled, remind_before_min,
                next_at, last_fired_at, last_run_at, last_result, removed_at, updated_at
            ) VALUES
                ('manual-1', 'default', 'manual', NULL, '旧手填', NULL, 'daily', '09:00',
                 NULL, NULL, NULL, 'Asia/Shanghai', 1, 0, 1760000000000, NULL, NULL, NULL, NULL, 1760000000000),
                ('windows-1', 'default', 'windows', '\\Task', '旧任务', NULL, 'daily', '10:00',
                 NULL, NULL, NULL, 'Asia/Shanghai', 1, 0, 1760000000000, NULL, NULL, NULL, NULL, 1760000000000);
            PRAGMA user_version = 37;
        `)
        legacy.close()

        const migrated = new Store(path)
        try {
            const internalDb = (migrated as unknown as { db: Database }).db
            const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
            expect(version.user_version).toBe(49)
            const columns = (internalDb.prepare('PRAGMA table_info(schedules)').all() as Array<{ name: string }>)
                .map((column) => column.name)
            expect(columns).toEqual(expect.arrayContaining([
                'run_mode', 'prompt', 'target_session_id', 'workspace', 'description',
                'action', 'output_path', 'valid_until', 'last_output_at', 'last_output_count'
            ]))
            expect(migrated.sessions.getSession(session.id)?.id).toBe(session.id)
            expect(migrated.schedules.get('manual-1', 'default')?.runMode).toBe('reminder')
            expect(migrated.schedules.get('windows-1', 'default')?.runMode).toBe('mirror')
            expect(migrated.scheduleRuns.list('manual-1')).toHaveLength(0)
        } finally {
            migrated.close()
        }

        const restarted = new Store(path)
        try {
            expect(restarted.schedules.get('manual-1', 'default')?.title).toBe('旧手填')
        } finally {
            restarted.close()
        }
    } finally {
        Bun.gc(true)
        rmSync(dir, { recursive: true, force: true, maxRetries: 10, retryDelay: 50 })
    }
})
