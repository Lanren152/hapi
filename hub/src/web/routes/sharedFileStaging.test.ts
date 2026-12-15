import { afterEach, beforeEach, describe, expect, it } from 'bun:test'
import { mkdtemp, readFile, rm, stat, writeFile } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { stageSharedFile } from './sharedFileStaging'

describe('stageSharedFile', () => {
    let root: string
    let sourceDir: string

    beforeEach(async () => {
        root = await mkdtemp(join(tmpdir(), 'hapi-share-root-'))
        sourceDir = await mkdtemp(join(tmpdir(), 'hapi-share-source-'))
    })

    afterEach(async () => {
        await rm(root, { recursive: true, force: true })
        await rm(sourceDir, { recursive: true, force: true })
    })

    it('stages a file and writes a matching token', async () => {
        const source = join(sourceDir, '剪辑-0.2.15.apk')
        await writeFile(source, Buffer.alloc(2048, 7))

        const staged = await stageSharedFile({ path: source }, root)

        expect(staged.name).toBe('剪辑-0.2.15.apk')
        expect(staged.size).toBe(2048)
        expect(staged.expiresAt).toBeGreaterThan(Date.now())
        expect(staged.urlPath).toMatch(/^\/api\/shared-files\/[\w-]+\/%E5%89%AA%E8%BE%91-0\.2\.15\.apk$/)

        const token = staged.urlPath.split('/')[3]
        const record = JSON.parse(
            await readFile(join(root, '.tokens', `${encodeURIComponent(staged.name)}.json`), 'utf8')
        ) as { token: string; expiresAt: number }
        expect(record.token).toBe(token)
        expect(record.expiresAt).toBeGreaterThan(Date.now())

        expect((await stat(join(root, staged.name))).size).toBe(2048)
    })

    it('reuses the live token when the same file is staged again', async () => {
        const source = join(sourceDir, 'app.apk')
        await writeFile(source, 'v1')

        const first = await stageSharedFile({ path: source }, root)
        const second = await stageSharedFile({ path: source }, root)

        expect(second.urlPath).toBe(first.urlPath)
        expect(second.expiresAt).toBe(first.expiresAt)
    })

    it('keeps a new version instead of overwriting a staged file', async () => {
        const source = join(sourceDir, 'app.apk')
        await writeFile(source, 'v1')
        const first = await stageSharedFile({ path: source }, root)

        // Unlink first: rewriting in place would mutate the hardlinked copy.
        await rm(source)
        await writeFile(source, 'v2-longer')
        const second = await stageSharedFile({ path: source }, root)

        expect(second.name).not.toBe(first.name)
        expect((await stat(join(root, first.name))).size).toBe(2)
    })

    it('rejects relative paths, directories, and empty files', async () => {
        await expect(stageSharedFile({ path: 'relative.txt' }, root)).rejects.toThrow(/absolute/i)
        await expect(stageSharedFile({ path: sourceDir }, root)).rejects.toThrow(/regular file/i)

        const empty = join(sourceDir, 'empty.bin')
        await writeFile(empty, '')
        await expect(stageSharedFile({ path: empty }, root)).rejects.toThrow(/empty/i)
    })

    it('accepts a Chinese display fileName that ends with the source extension', async () => {
        const source = join(sourceDir, 'zhiyin-2.6.7.apk')
        await writeFile(source, 'apk')

        const staged = await stageSharedFile({
            path: source,
            fileName: '知音-2.6.7.apk'
        }, root)

        expect(staged.name).toBe('知音-2.6.7.apk')
        expect(staged.urlPath).toMatch(/%E7%9F%A5%E9%9F%B3-2\.6\.7\.apk$/)
    })

    it('rejects a display fileName with text after the extension', async () => {
        const source = join(sourceDir, 'zhiyin-2.6.7.apk')
        await writeFile(source, 'apk')

        await expect(stageSharedFile({
            path: source,
            fileName: 'zhiyin-2.6.7.apk（无内置音频，23.3 MB）'
        }, root)).rejects.toThrow(/end with the source extension \(\.apk\)/i)
    })
})
