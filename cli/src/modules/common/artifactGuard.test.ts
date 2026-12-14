import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import { mkdtemp, rm, writeFile } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { checkArtifactContent } from './artifactGuard'

describe('checkArtifactContent', () => {
    let dir: string

    beforeEach(async () => {
        dir = await mkdtemp(join(tmpdir(), 'hapi-artifact-guard-'))
    })

    afterEach(async () => {
        await rm(dir, { recursive: true, force: true })
    })

    async function check(name: string, bytes: Buffer) {
        const path = join(dir, name)
        await writeFile(path, bytes)
        return checkArtifactContent(path)
    }

    it('accepts a text report', async () => {
        expect(await check('report.md', Buffer.from('# report\n'))).toEqual({ ok: true })
    })

    it.each([
        ['shot.png', Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 0, 0]), 'a PNG image'],
        ['shot.jpg', Buffer.from([0xff, 0xd8, 0xff, 0xe0, 0, 0]), 'a JPEG image'],
        ['doc.pdf', Buffer.from('%PDF-1.7\n'), 'a PDF document'],
        ['build.apk', Buffer.from([0x50, 0x4b, 0x03, 0x04, 0, 0]), 'a ZIP/APK/Office archive'],
        ['clip.mp4', Buffer.from([0, 0, 0, 0x18, 0x66, 0x74, 0x79, 0x70, 0x69, 0x73, 0x6f, 0x6d]), 'a media file'],
        ['track.mp3', Buffer.from('ID3\u0004\u0000\u0000', 'binary'), 'an MP3 audio file'],
        ['raw.bin', Buffer.from([0x00, 0x01, 0x02, 0x03]), 'binary data'],
    ])('rejects %s', async (name, bytes, reason) => {
        const result = await check(name, bytes)
        expect(result.ok).toBe(false)
        if (!result.ok) {
            expect(result.reason).toBe(reason)
            expect(result.fileName).toBe(name)
        }
    })
})
