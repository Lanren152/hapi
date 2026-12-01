import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises'
import os from 'node:os'
import path from 'node:path'
import { preparePeerHandoff } from './peerHandoff'

describe('preparePeerHandoff', () => {
    let root: string
    let previousRoot: string | undefined

    beforeEach(async () => {
        root = await mkdtemp(path.join(os.tmpdir(), 'hapi-peer-handoff-'))
        previousRoot = process.env.HAPI_SHARED_FILES_DIR
        process.env.HAPI_SHARED_FILES_DIR = root
    })

    afterEach(async () => {
        if (previousRoot === undefined) {
            delete process.env.HAPI_SHARED_FILES_DIR
        } else {
            process.env.HAPI_SHARED_FILES_DIR = previousRoot
        }
        await rm(root, { recursive: true, force: true })
    })

    it('copies the document into the shared root and returns a short pointer', async () => {
        const source = path.join(root, 'source.md')
        await writeFile(source, '# 交接\n正文\n', 'utf8')

        const result = await preparePeerHandoff(
            { filePath: source, summary: '供需公式已修正' },
            'aaaaaaaa-1111-2222-3333-444444444444',
            'bbbbbbbb-1111-2222-3333-444444444444',
            1_700_000_000_000
        )

        expect(result.path).toContain(path.join('peer-handoffs', '20231114'))
        expect(result.path).toContain('aaaaaaaa-to-bbbbbbbb')
        expect(await readFile(result.path, 'utf8')).toBe('# 交接\n正文\n')
        expect(result.message).toContain('交接文档：')
        expect(result.message).toContain('摘要：供需公式已修正')
        expect(result.bytes).toBeGreaterThan(0)
    })
})
