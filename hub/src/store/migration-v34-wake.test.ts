import { expect, it } from 'bun:test'
import { Database } from 'bun:sqlite'
import { mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { Store } from '.'

it('adds the #1489 wake columns to a production v34 DB and keeps existing rows', () => {
    const dir = mkdtempSync(join(tmpdir(), 'hapi-wake-v34-migration-'))
    try {
        const path = join(dir, 'hub.db')
        // Build the current shape first so sessions/session_jobs are real, then
        // strip the wake columns and pin user_version = 34 — the production P1
        // shape (run_id present, wake columns absent).
        const before = new Store(path)
        const session = before.sessions.getOrCreateSession('wake-v34', { path: '/tmp/wake-v34' }, null, 'default')
        const created = before.sessionJobs.upsert(session.id, 'batch', {
            label: 'legacy batch',
            status: 'running',
            done: 2,
            total: 5,
            detail: 'chunk 2',
            runId: 'run-legacy',
            wakeOnTerminal: true,
            wakePrompt: 'Continue legacy.'
        })
        expect(created.outcome).toBe('upserted')
        before.close()

        const legacy = new Database(path)
        legacy.exec(`
            ALTER TABLE session_jobs DROP COLUMN wake_on_terminal;
            ALTER TABLE session_jobs DROP COLUMN wake_prompt;
            ALTER TABLE session_jobs DROP COLUMN wake_emitted_run_id;
            PRAGMA user_version = 34;
        `)
        const rawColumns = (legacy.prepare('PRAGMA table_info(session_jobs)').all() as Array<{ name: string }>)
            .map((column) => column.name)
        expect(rawColumns).not.toContain('wake_on_terminal')
        expect(rawColumns).not.toContain('wake_prompt')
        expect(rawColumns).not.toContain('wake_emitted_run_id')
        legacy.close()

        const migrated = new Store(path)
        try {
            const internalDb = (migrated as unknown as { db: Database }).db
            const version = internalDb.prepare('PRAGMA user_version').get() as { user_version: number }
            expect(version.user_version).toBe(47)
            const columns = (internalDb.prepare('PRAGMA table_info(session_jobs)').all() as Array<{ name: string }>)
                .map((column) => column.name)
            expect(columns).toContain('wake_on_terminal')
            expect(columns).toContain('wake_prompt')
            expect(columns).toContain('wake_emitted_run_id')

            // Existing row survives; the re-added opt-in column defaults to off.
            const job = migrated.sessionJobs.get(session.id, 'batch')
            expect(job).not.toBeNull()
            expect(job?.label).toBe('legacy batch')
            expect(job?.status).toBe('running')
            expect(job?.done).toBe(2)
            expect(job?.total).toBe(5)
            expect(job?.detail).toBe('chunk 2')
            expect(job?.runId).toBe('run-legacy')
            expect(job?.wakeOnTerminal).toBe(false)
            expect(job?.wakeEmittedRunId).toBeUndefined()

            // INSERT/UPDATE statements with wake columns now work on the upgraded DB.
            const upserted = migrated.sessionJobs.upsert(session.id, 'fresh', {
                label: 'fresh batch',
                status: 'completed',
                runId: 'run-fresh',
                wakeOnTerminal: true,
                wakePrompt: 'Continue fresh.'
            })
            expect(upserted.outcome).toBe('upserted')
            const patched = migrated.sessionJobs.patch(session.id, 'batch', {
                status: 'failed',
                expectedRunId: 'run-legacy'
            })
            expect(patched.outcome).toBe('patched')

            const claimed = migrated.sessionJobs.claimTerminalWake(session.id, 'fresh')
            expect(claimed?.wakeEmittedRunId).toBe('pending:run-fresh')
            expect(claimed?.wakePrompt).toBe('Continue fresh.')
        } finally { migrated.close() }
    } finally { Bun.gc(true); rmSync(dir, { recursive: true, force: true, maxRetries: 10, retryDelay: 50 }) }
})
