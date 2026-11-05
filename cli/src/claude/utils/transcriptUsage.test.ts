import { appendFileSync, mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { dirname, join } from 'node:path'
import { afterEach, describe, expect, it } from 'vitest'
import {
    TranscriptUsageIndex,
    computeContextTokens,
    resolveClaudeTranscriptPath
} from './transcriptUsage'

const dirs: string[] = []

afterEach(() => {
    for (const dir of dirs.splice(0)) {
        rmSync(dir, { recursive: true, force: true })
    }
    delete process.env.CLAUDE_CONFIG_DIR
})

function setup(cwd = '/work/project', sessionId = 'sess-1'): string {
    const configDir = mkdtempSync(join(tmpdir(), 'hapi-transcript-'))
    dirs.push(configDir)
    process.env.CLAUDE_CONFIG_DIR = configDir
    const path = resolveClaudeTranscriptPath(cwd, sessionId)
    if (!path) throw new Error('no transcript path')
    mkdirSync(dirname(path), { recursive: true })
    return path
}

function assistantLine(id: string, usage: Record<string, unknown>, sidechain = false): string {
    return JSON.stringify({ type: 'assistant', isSidechain: sidechain, message: { id, usage } }) + '\n'
}

describe('resolveClaudeTranscriptPath', () => {
    it('builds the project transcript path and rejects unknown ids', () => {
        const path = setup('/work/project', 'abc-123')
        expect(path).toContain('projects')
        expect(path.endsWith('abc-123.jsonl')).toBe(true)
        expect(resolveClaudeTranscriptPath('/work/project', 'unknown')).toBeNull()
        expect(resolveClaudeTranscriptPath('', 'abc')).toBeNull()
    })
})

describe('TranscriptUsageIndex', () => {
    it('indexes usage by message id and keeps the last main-chain usage', () => {
        const path = setup()
        writeFileSync(path, [
            assistantLine('m1', { input_tokens: 10, cache_read_input_tokens: 90, cache_creation_input_tokens: 0 }),
            assistantLine('m2', { input_tokens: 5 }, true),
            assistantLine('m3', { input_tokens: 20, cache_read_input_tokens: 80 })
        ].join(''))

        const index = new TranscriptUsageIndex()
        index.setPath(path)

        expect(index.lookup('m1')).toEqual({ input_tokens: 10, cache_read_input_tokens: 90, cache_creation_input_tokens: 0 })
        expect(index.lookup('m2')).toEqual({ input_tokens: 5 })
        // Sidechain (subagent) usage never becomes the main context size.
        expect(computeContextTokens(index.latest())).toBe(100)
    })

    it('picks up lines appended after the first read', () => {
        const path = setup()
        writeFileSync(path, assistantLine('m1', { input_tokens: 1 }))
        const index = new TranscriptUsageIndex()
        index.setPath(path)
        expect(index.lookup('m1')).toEqual({ input_tokens: 1 })
        expect(index.lookup('m2')).toBeNull()

        appendFileSync(path, assistantLine('m2', { input_tokens: 2, cache_read_input_tokens: 3 }))
        expect(index.lookup('m2')).toEqual({ input_tokens: 2, cache_read_input_tokens: 3 })
        expect(computeContextTokens(index.latest())).toBe(5)
    })

    it('returns null for a missing transcript and ignores malformed lines', () => {
        const index = new TranscriptUsageIndex()
        index.setPath(join(tmpdir(), 'hapi-transcript-does-not-exist', 'x.jsonl'))
        expect(index.lookup('m1')).toBeNull()
        expect(index.latest()).toBeNull()

        const path = setup()
        writeFileSync(path, 'not json\n' + assistantLine('m1', { input_tokens: 4 }))
        const fresh = new TranscriptUsageIndex()
        fresh.setPath(path)
        expect(fresh.lookup('m1')).toEqual({ input_tokens: 4 })
    })

    it('resets when the transcript is replaced by a shorter file', () => {
        const path = setup()
        writeFileSync(path, assistantLine('m1', { input_tokens: 1 }) + assistantLine('m2', { input_tokens: 2 }))
        const index = new TranscriptUsageIndex()
        index.setPath(path)
        expect(index.lookup('m2')).toEqual({ input_tokens: 2 })

        writeFileSync(path, assistantLine('m3', { input_tokens: 3 }))
        expect(index.lookup('m2')).toBeNull()
        expect(index.lookup('m3')).toEqual({ input_tokens: 3 })
    })
})

describe('computeContextTokens', () => {
    it('sums input, cache read, and cache creation', () => {
        expect(computeContextTokens({ input_tokens: 10, cache_read_input_tokens: 20, cache_creation_input_tokens: 30 })).toBe(60)
        expect(computeContextTokens({ input_tokens: 0, cache_read_input_tokens: 0, cache_creation_input_tokens: 0 })).toBeNull()
        expect(computeContextTokens(null)).toBeNull()
    })
})
