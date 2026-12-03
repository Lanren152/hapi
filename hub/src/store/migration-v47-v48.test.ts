import { expect, it } from 'bun:test'
import { Database } from 'bun:sqlite'
import { mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { Store } from '.'

it('creates schedule_runs.result_json at the current schema on a fresh database', () => {
    const store = new Store(':memory:')
    try {
        const internalDb = (store as unknown as { db: Database }).db
        const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
        expect(version.user_version).toBe(49)
        const columns = (internalDb.prepare('PRAGMA table_info(schedule_runs)').all() as Array<{ name: string }>)
            .map((column) => column.name)
        expect(columns).toContain('result_json')
    } finally {
        store.close()
    }
})

it('migrates v47 to v48 without losing summaries', () => {
    const dir = mkdtempSync(join(tmpdir(), 'hapi-schedule-result-v48-'))
    try {
        const path = join(dir, 'hub.db')
        const before = new Store(path)
        const schedule = before.schedules.createManual('default', {
            title: 'routine',
            kind: 'daily',
            atTime: '09:00',
            timezone: 'Asia/Shanghai'
        }, Date.UTC(2026, 10, 30, 0, 0))
        const run = before.scheduleRuns.start({
            scheduleId: schedule.id,
            namespace: 'default',
            trigger: 'schedule',
            startedAt: 1_000
        })!
        before.scheduleRuns.finish(run.id, {
            status: 'success',
            finishedAt: 2_000,
            summary: 'legacy summary'
        })
        before.close()

        const legacy = new Database(path)
        legacy.exec(`
            ALTER TABLE schedule_runs DROP COLUMN result_json;
            PRAGMA user_version = 47;
        `)
        legacy.close()

        const migrated = new Store(path)
        try {
            const internalDb = (migrated as unknown as { db: Database }).db
            const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
            expect(version.user_version).toBe(49)
            const columns = (internalDb.prepare('PRAGMA table_info(schedule_runs)').all() as Array<{ name: string }>)
                .map((column) => column.name)
            expect(columns).toContain('result_json')
            expect(migrated.scheduleRuns.get(run.id)).toMatchObject({
                status: 'success',
                summary: 'legacy summary',
                result: null
            })
        } finally {
            migrated.close()
        }
    } finally {
        Bun.gc(true)
        rmSync(dir, { recursive: true, force: true, maxRetries: 10, retryDelay: 50 })
    }
})
