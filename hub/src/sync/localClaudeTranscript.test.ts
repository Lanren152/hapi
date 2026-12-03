import { afterEach, describe, expect, it } from 'bun:test'
import { existsSync } from 'node:fs'
import { mkdir, mkdtemp, readFile, rm, writeFile } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { dirname, join } from 'node:path'
import {
    cleanupLocalClaudeTranscript,
    getClaudeProjectsRoot,
    isClaudeSessionIdReferencedByOtherSessions,
    parseDeleteLocalRecords,
} from './localClaudeTranscript'

const tempRoots: string[] = []

afterEach(async () => {
    await Promise.all(tempRoots.splice(0).map((root) => rm(root, { recursive: true, force: true })))
})

async function makeProjectsRoot(): Promise<string> {
    const home = await mkdtemp(join(tmpdir(), 'hapi-claude-cleanup-'))
    tempRoots.push(home)
    const projectsRoot = getClaudeProjectsRoot({ HOME: home })
    await mkdir(projectsRoot, { recursive: true })
    return projectsRoot
}

describe('cleanupLocalClaudeTranscript', () => {
    it('moves the matching transcript into .deleted without relying on the project dir name', async () => {
        const projectsRoot = await makeProjectsRoot()
        const claudeSessionId = '11111111-2222-3333-4444-555555555555'
        const source = join(projectsRoot, 'some-unrelated-encoding', 'nested', `${claudeSessionId}.jsonl`)
        await mkdir(dirname(source), { recursive: true })
        await writeFile(source, '{"type":"user"}\n')

        const result = await cleanupLocalClaudeTranscript({
            claudeSessionId,
            claudeProjectsRoot: projectsRoot,
            now: () => 1_700_000_000_000,
        })

        expect(result).toEqual({ status: 'done', movedCount: 1 })
        expect(existsSync(source)).toBe(false)
        const restored = await readFile(join(projectsRoot, '.deleted', `1700000000000-${claudeSessionId}.jsonl`), 'utf8')
        expect(restored).toBe('{"type":"user"}\n')
    })

    it('skips when no file named exactly <claudeSessionId>.jsonl exists', async () => {
        const projectsRoot = await makeProjectsRoot()
        const source = join(projectsRoot, 'project', 'other-session.jsonl')
        await mkdir(dirname(source), { recursive: true })
        await writeFile(source, '{}\n')

        const result = await cleanupLocalClaudeTranscript({
            claudeSessionId: 'missing-session',
            claudeProjectsRoot: projectsRoot,
        })

        expect(result).toEqual({ status: 'skipped', reason: 'transcript-not-found' })
        expect(existsSync(source)).toBe(true)
    })

    it('skips when the Claude projects directory does not exist', async () => {
        const home = await mkdtemp(join(tmpdir(), 'hapi-claude-cleanup-'))
        tempRoots.push(home)

        const result = await cleanupLocalClaudeTranscript({
            claudeSessionId: 'missing-session',
            claudeProjectsRoot: getClaudeProjectsRoot({ HOME: home }),
        })

        expect(result).toEqual({ status: 'skipped', reason: 'claude-projects-dir-not-found' })
    })

    it('rejects ids that could escape the transcript filename', async () => {
        const projectsRoot = await makeProjectsRoot()

        const result = await cleanupLocalClaudeTranscript({
            claudeSessionId: '../escape',
            claudeProjectsRoot: projectsRoot,
        })

        expect(result).toEqual({ status: 'skipped', reason: 'invalid-claude-session-id' })
    })
})

describe('isClaudeSessionIdReferencedByOtherSessions', () => {
    it('detects a current claudeSessionId on another session', () => {
        const sessions = [
            { id: 'self', metadata: { claudeSessionId: 'claude-1' } },
            { id: 'other', metadata: { claudeSessionId: 'claude-1' } },
        ]

        expect(isClaudeSessionIdReferencedByOtherSessions(sessions, 'self', 'claude-1')).toBe(true)
    })

    it('detects a historical claudeSessionId on another session', () => {
        const sessions = [
            { id: 'self', metadata: { claudeSessionId: 'claude-new', claudeSessionIdHistory: ['claude-old'] } },
            { id: 'other', metadata: { claudeSessionIdHistory: ['claude-old'] } },
        ]

        expect(isClaudeSessionIdReferencedByOtherSessions(sessions, 'self', 'claude-new')).toBe(false)
        expect(isClaudeSessionIdReferencedByOtherSessions(sessions, 'self', 'claude-old')).toBe(true)
    })

    it('ignores the session being deleted', () => {
        const sessions = [
            { id: 'self', metadata: { claudeSessionId: 'claude-1', claudeSessionIdHistory: ['claude-0'] } },
        ]

        expect(isClaudeSessionIdReferencedByOtherSessions(sessions, 'self', 'claude-1')).toBe(false)
        expect(isClaudeSessionIdReferencedByOtherSessions(sessions, 'self', 'claude-0')).toBe(false)
    })
})

describe('getClaudeProjectsRoot', () => {
    it('honors CLAUDE_CONFIG_DIR before HOME', () => {
        expect(getClaudeProjectsRoot({ CLAUDE_CONFIG_DIR: '/custom/claude', HOME: '/home/operator' }))
            .toBe(join('/custom/claude', 'projects'))
    })

    it('falls back to <home>/.claude/projects', () => {
        expect(getClaudeProjectsRoot({ HOME: '/home/operator' }))
            .toBe(join('/home/operator', '.claude', 'projects'))
    })
})

describe('parseDeleteLocalRecords', () => {
    it('accepts 1 and true only', () => {
        expect(parseDeleteLocalRecords('1')).toBe(true)
        expect(parseDeleteLocalRecords('true')).toBe(true)
        expect(parseDeleteLocalRecords('TRUE')).toBe(true)
        expect(parseDeleteLocalRecords(undefined)).toBe(false)
        expect(parseDeleteLocalRecords('0')).toBe(false)
        expect(parseDeleteLocalRecords('false')).toBe(false)
    })
})
