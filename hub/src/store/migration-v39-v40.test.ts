import { expect, it } from 'bun:test'
import { Database } from 'bun:sqlite'
import { mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { Store } from '.'

const NOW = Date.UTC(2026, 10, 24, 0, 0)

/** Rebuild the v39 schedule_runs shape: no chain trigger, no triggered_by_run_id. */
function downgradeRunTable(db: Database): void {
    db.exec(`
        DROP INDEX IF EXISTS idx_schedule_runs_trigger_once;
        CREATE TABLE schedule_runs_v39 (
            id TEXT PRIMARY KEY,
            schedule_id TEXT NOT NULL,
            namespace TEXT NOT NULL,
            trigger TEXT NOT NULL CHECK (trigger IN ('schedule', 'manual')),
            status TEXT NOT NULL CHECK (status IN ('running', 'success', 'failed', 'timeout')),
            started_at INTEGER NOT NULL,
            finished_at INTEGER,
            session_id TEXT,
            summary TEXT,
            output_count INTEGER,
            output_latest_at INTEGER,
            error TEXT
        );
        INSERT INTO schedule_runs_v39 (
            id, schedule_id, namespace, trigger, status, started_at,
            finished_at, session_id, summary, output_count, output_latest_at, error
        )
        SELECT id, schedule_id, namespace, trigger, status, started_at,
            finished_at, session_id, summary, output_count, output_latest_at, error
        FROM schedule_runs;
        DROP TABLE schedule_runs;
        ALTER TABLE schedule_runs_v39 RENAME TO schedule_runs;
        CREATE INDEX idx_schedule_runs_schedule_started
            ON schedule_runs(schedule_id, started_at DESC);
        CREATE UNIQUE INDEX idx_schedule_runs_one_running
            ON schedule_runs(schedule_id) WHERE status = 'running';
        PRAGMA user_version = 39;
    `)
}

it('migrates v39 to v40: notification tiers, chain columns, run history preserved', () => {
    const dir = mkdtempSync(join(tmpdir(), 'hapi-schedules-v40-migration-'))
    try {
        const path = join(dir, 'hub.db')
        const before = new Store(path)
        const session = before.sessions.getOrCreateSession('schedule-v39', { path: '/tmp/schedule' }, null, 'default')
        const manual = before.schedules.createManual('default', {
            title: '手动日程',
            kind: 'daily',
            atTime: '09:00',
            timezone: 'Asia/Shanghai'
        }, NOW)
        const windowsSnapshot = before.schedules.upsertWindows('default', [{
            externalId: '\\DouyinMonitor',
            title: 'DouyinMonitor',
            kind: 'daily',
            atTime: '09:17',
            timezone: 'Asia/Shanghai',
            nextAt: NOW + 60_000,
            lastRunAt: NOW,
            lastResult: 0
        }], NOW)
        const windowsId = windowsSnapshot.changedIds[0]!
        const run = before.scheduleRuns.insertFinished({
            scheduleId: manual.id,
            namespace: 'default',
            trigger: 'manual',
            status: 'success',
            startedAt: NOW,
            finishedAt: NOW + 1_000,
            summary: '旧记录'
        })!
        before.close()

        const legacy = new Database(path)
        legacy.exec(`
            ALTER TABLE schedules DROP COLUMN notify_mode;
            ALTER TABLE schedules DROP COLUMN trigger_type;
            ALTER TABLE schedules DROP COLUMN after_schedule_id;
        `)
        downgradeRunTable(legacy)
        legacy.close()

        const migrated = new Store(path)
        try {
            const internalDb = (migrated as unknown as { db: Database }).db
            const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
            expect(version.user_version).toBe(48)

            const columns = (internalDb.prepare('PRAGMA table_info(schedules)').all() as Array<{ name: string }>)
                .map((column) => column.name)
            expect(columns).toContain('notify_mode')
            expect(columns).toContain('trigger_type')
            expect(columns).toContain('after_schedule_id')

            const manualRow = migrated.schedules.get(manual.id, 'default')!
            expect(manualRow.notifyMode).toBe('always')
            expect(manualRow.triggerType).toBe('time')
            expect(manualRow.afterScheduleId).toBeNull()

            const windowsRow = migrated.schedules.get(windowsId, 'default')!
            expect(windowsRow.source).toBe('windows')
            expect(windowsRow.notifyMode).toBe('failure')
            expect(windowsRow.triggerType).toBe('time')

            const migratedRun = migrated.scheduleRuns.get(run.id)!
            expect(migratedRun.status).toBe('success')
            expect(migratedRun.summary).toBe('旧记录')
            expect(migratedRun.trigger).toBe('manual')
            expect(migratedRun.triggeredByRunId).toBeNull()
            expect(migrated.sessions.getSession(session.id)?.id).toBe(session.id)

            const indexes = (internalDb.prepare(
                "SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'schedule_runs'"
            ).all() as Array<{ name: string }>).map((row) => row.name)
            expect(indexes).toContain('idx_schedule_runs_trigger_once')

            const chained = migrated.scheduleRuns.insertFinished({
                scheduleId: manual.id,
                namespace: 'default',
                trigger: 'chain',
                status: 'success',
                startedAt: NOW + 2_000,
                finishedAt: NOW + 3_000,
                triggeredByRunId: run.id
            })
            expect(chained?.trigger).toBe('chain')
            expect(chained?.triggeredByRunId).toBe(run.id)
        } finally {
            migrated.close()
        }

        // Reopening must be a no-op: same version, same backfill, no duplicate rows.
        const restarted = new Store(path)
        try {
            const internalDb = (restarted as unknown as { db: Database }).db
            const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
            expect(version.user_version).toBe(48)
            expect(restarted.schedules.get(manual.id, 'default')?.notifyMode).toBe('always')
            expect(restarted.schedules.get(windowsId, 'default')?.notifyMode).toBe('failure')
            expect(restarted.scheduleRuns.list(manual.id)).toHaveLength(2)
        } finally {
            restarted.close()
        }
    } finally {
        Bun.gc(true)
        rmSync(dir, { recursive: true, force: true, maxRetries: 10, retryDelay: 50 })
    }
})
