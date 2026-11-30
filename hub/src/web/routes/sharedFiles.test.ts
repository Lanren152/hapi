import { afterEach, beforeEach, describe, expect, it } from 'bun:test'
import { promises as fs } from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import { Hono } from 'hono'
import type { WebAppEnv } from '../middleware/auth'
import { createSharedFilesRoutes } from './sharedFiles'

let root: string
let oldRoot: string | undefined

beforeEach(async () => {
    oldRoot = process.env.HAPI_SHARED_FILES_DIR
    root = await fs.mkdtemp(path.join(os.tmpdir(), 'hapi-shared-files-'))
    process.env.HAPI_SHARED_FILES_DIR = root
    await fs.mkdir(path.join(root, '.tokens'), { recursive: true })
})

afterEach(async () => {
    if (oldRoot === undefined) delete process.env.HAPI_SHARED_FILES_DIR
    else process.env.HAPI_SHARED_FILES_DIR = oldRoot
    await fs.rm(root, { recursive: true, force: true })
})

function app() {
    const a = new Hono<WebAppEnv>()
    a.route('/api', createSharedFilesRoutes())
    return a
}

async function stage(name: string, content: string, expiresAt = Date.now() + 60_000) {
    await fs.writeFile(path.join(root, name), content)
    await fs.writeFile(
        path.join(root, '.tokens', `${encodeURIComponent(name)}.json`),
        JSON.stringify({ token: 'secret-token', expiresAt })
    )
}

describe('shared files route', () => {
    it('serves a staged file with a valid token', async () => {
        await stage('hello.txt', 'hello world')
        const res = await app().request('/api/shared-files/secret-token/hello.txt')
        expect(res.status).toBe(200)
        expect(res.headers.get('accept-ranges')).toBe('bytes')
        expect(res.headers.get('content-disposition')).toContain('hello.txt')
        expect(await res.text()).toBe('hello world')
    })

    it('supports byte ranges', async () => {
        await stage('hello.txt', 'hello world')
        const res = await app().request('/api/shared-files/secret-token/hello.txt', {
            headers: { Range: 'bytes=6-10' }
        })
        expect(res.status).toBe(206)
        expect(res.headers.get('content-range')).toBe('bytes 6-10/11')
        expect(await res.text()).toBe('world')
    })

    it('supports HEAD without a body', async () => {
        await stage('hello.txt', 'hello world')
        const res = await app().request('/api/shared-files/secret-token/hello.txt', { method: 'HEAD' })
        expect(res.status).toBe(200)
        expect(res.headers.get('content-length')).toBe('11')
        expect(await res.text()).toBe('')
    })

    it('rejects a bad token', async () => {
        await stage('hello.txt', 'hello world')
        const res = await app().request('/api/shared-files/wrong/hello.txt')
        expect(res.status).toBe(403)
    })

    it('rejects an expired link', async () => {
        await stage('hello.txt', 'hello world', Date.now() - 1)
        const res = await app().request('/api/shared-files/secret-token/hello.txt')
        expect(res.status).toBe(410)
    })

    it('returns 416 for an invalid range', async () => {
        await stage('hello.txt', 'hello world')
        const res = await app().request('/api/shared-files/secret-token/hello.txt', {
            headers: { Range: 'bytes=99-100' }
        })
        expect(res.status).toBe(416)
        expect(res.headers.get('content-range')).toBe('bytes */11')
    })

    it('returns 404 when the file is missing', async () => {
        await fs.writeFile(
            path.join(root, '.tokens', 'missing.txt.json'),
            JSON.stringify({ token: 'secret-token', expiresAt: Date.now() + 60_000 })
        )
        const res = await app().request('/api/shared-files/secret-token/missing.txt')
        expect(res.status).toBe(404)
    })
})
