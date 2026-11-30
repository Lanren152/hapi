import { describe, expect, it } from 'bun:test'
import { mkdirSync, mkdtempSync, rmSync, utimesSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { scanScheduleOutput } from './scheduleOutput'

describe('scanScheduleOutput', () => {
    it('counts files in the 24h window and returns the newest mtime', async () => {
        const dir = mkdtempSync(join(tmpdir(), 'hapi-schedule-scan-'))
        try {
            const nested = join(dir, 'nested')
            mkdirSync(nested)
            const now = Date.now()
            const old = join(dir, 'old.txt')
            const fresh = join(nested, 'fresh.txt')
            writeFileSync(old, 'old')
            writeFileSync(fresh, 'fresh')
            const twoDaysAgo = new Date(now - 2 * 24 * 60 * 60 * 1000)
            utimesSync(old, twoDaysAgo, twoDaysAgo)

            const result = await scanScheduleOutput(dir, now - 24 * 60 * 60 * 1000)
            expect(result.count).toBe(1)
            expect(result.latestAt).toBeGreaterThan(now - 60_000)
            expect(result.error).toBeUndefined()
        } finally {
            rmSync(dir, { recursive: true, force: true, maxRetries: 10, retryDelay: 50 })
        }
    })

    it('rejects relative paths and tolerates missing directories', async () => {
        expect(await scanScheduleOutput('relative/out', Date.now())).toMatchObject({
            count: 0,
            latestAt: null,
            error: 'outputPath must be absolute'
        })
        const result = await scanScheduleOutput(join(tmpdir(), 'hapi-missing-output-dir-xyz'), Date.now())
        expect(result.count).toBe(0)
        expect(result.latestAt).toBeNull()
    })
})
