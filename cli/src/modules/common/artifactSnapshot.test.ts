import { mkdir, mkdtemp, readFile, rm, stat, writeFile } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import { snapshotArtifactPath } from './artifactSnapshot'

let root: string
let workspace: string

beforeEach(async () => {
    root = await mkdtemp(join(tmpdir(), 'hapi-artifact-'))
    workspace = join(root, 'workspace')
    await mkdir(workspace, { recursive: true })
})

afterEach(async () => {
    await rm(root, { recursive: true, force: true })
})

describe('snapshotArtifactPath', () => {
    it('leaves a file inside the workspace alone', async () => {
        const file = join(workspace, 'report.md')
        await writeFile(file, '# report')

        const result = await snapshotArtifactPath('report.md', workspace)

        expect(result).toEqual({ ok: true, path: 'report.md', copied: false })
    })

    it('copies an outside file into .hapi/artifacts and returns a relative path', async () => {
        const outside = join(root, 'outside', '流程.md')
        await mkdir(join(root, 'outside'), { recursive: true })
        await writeFile(outside, '# 流程\n正文')

        const result = await snapshotArtifactPath(outside, workspace)

        expect(result.ok).toBe(true)
        if (!result.ok) return
        expect(result.copied).toBe(true)
        expect(result.path).toContain('.hapi/artifacts/')
        expect(result.path).not.toMatch(/^([A-Za-z]:|\/)/)
        const copy = join(workspace, result.path)
        expect(await readFile(copy, 'utf8')).toBe('# 流程\n正文')
        expect((await stat(copy)).isFile()).toBe(true)
    })

    it('dedupes the same source file', async () => {
        const outside = join(root, 'outside', 'report.md')
        await mkdir(join(root, 'outside'), { recursive: true })
        await writeFile(outside, 'same')

        const first = await snapshotArtifactPath(outside, workspace)
        const second = await snapshotArtifactPath(outside, workspace)

        expect(first.ok && second.ok).toBe(true)
        if (!first.ok || !second.ok) return
        expect(second.path).toBe(first.path)
    })

    it('rejects a missing file', async () => {
        const result = await snapshotArtifactPath('nope.md', workspace)
        expect(result.ok).toBe(false)
        if (result.ok) return
        expect(result.error).toContain('not found')
    })

    it('rejects a directory', async () => {
        await mkdir(join(workspace, 'reports'))
        const result = await snapshotArtifactPath('reports', workspace)
        expect(result.ok).toBe(false)
        if (result.ok) return
        expect(result.error).toContain('not a regular file')
    })

    it('rejects a file over the size limit', async () => {
        const outside = join(root, 'outside', 'big.md')
        await mkdir(join(root, 'outside'), { recursive: true })
        await writeFile(outside, '12345')

        const result = await snapshotArtifactPath(outside, workspace, { maxBytes: 4 })

        expect(result.ok).toBe(false)
        if (result.ok) return
        expect(result.error).toContain('too large')
    })
})
