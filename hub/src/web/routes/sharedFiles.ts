import { createReadStream, promises as fs } from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import { Readable } from 'node:stream'
import { timingSafeEqual } from 'node:crypto'
import { Hono } from 'hono'
import type { WebAppEnv } from '../middleware/auth'

const DEFAULT_ROOT = path.join(os.homedir(), '.hapi', 'shared-files')
const TOKEN_TTL_MS = 7 * 24 * 60 * 60 * 1000

const MIME: Record<string, string> = {
    '.apk': 'application/vnd.android.package-archive',
    '.zip': 'application/zip',
    '.7z': 'application/x-7z-compressed',
    '.rar': 'application/vnd.rar',
    '.tar': 'application/x-tar',
    '.gz': 'application/gzip',
    '.pdf': 'application/pdf',
    '.mp4': 'video/mp4',
    '.webm': 'video/webm',
    '.mp3': 'audio/mpeg',
    '.wav': 'audio/wav',
    '.png': 'image/png',
    '.jpg': 'image/jpeg',
    '.jpeg': 'image/jpeg',
    '.gif': 'image/gif',
    '.svg': 'image/svg+xml',
    '.html': 'text/html; charset=utf-8',
    '.txt': 'text/plain; charset=utf-8',
    '.md': 'text/plain; charset=utf-8',
    '.json': 'application/json; charset=utf-8',
    '.csv': 'text/csv; charset=utf-8'
}

function safeName(raw: string): string | null {
    let name: string
    try {
        name = decodeURIComponent(raw)
    } catch {
        return null
    }
    if (!name || name === '.' || name === '..' || name.includes('/') || name.includes('\\') || name.includes('\0')) {
        return null
    }
    return path.basename(name) === name ? name : null
}

function tokenMatches(given: string, expected: string): boolean {
    const a = Buffer.from(given)
    const b = Buffer.from(expected)
    return a.length === b.length && timingSafeEqual(a, b)
}

function parseRange(header: string | undefined, size: number): { start: number; end: number } | null {
    if (!header) return { start: 0, end: size - 1 }
    const m = /^bytes=(\d*)-(\d*)$/.exec(header.trim())
    if (!m || (!m[1] && !m[2])) return null
    if (!m[1]) {
        const suffix = Number(m[2])
        if (!Number.isSafeInteger(suffix) || suffix <= 0) return null
        return { start: Math.max(0, size - suffix), end: size - 1 }
    }
    const start = Number(m[1])
    const end = m[2] ? Number(m[2]) : size - 1
    if (!Number.isSafeInteger(start) || !Number.isSafeInteger(end) || start > end || start >= size) return null
    return { start, end: Math.min(end, size - 1) }
}

export function sharedFilesRoot(): string {
    return path.resolve(process.env.HAPI_SHARED_FILES_DIR || DEFAULT_ROOT)
}

export function createSharedFilesRoutes(): Hono<WebAppEnv> {
    const app = new Hono<WebAppEnv>()
    const root = sharedFilesRoot()

    app.on(['GET', 'HEAD'], '/shared-files/:token/:name', async (c) => {
        const name = safeName(c.req.param('name'))
        if (!name) return c.json({ error: 'Invalid file name' }, 400)

        const token = c.req.param('token') ?? ''
        if (!token) return c.json({ error: 'Download token required' }, 401)

        const tokenPath = path.join(root, '.tokens', `${encodeURIComponent(name)}.json`)
        let record: { token?: unknown; expiresAt?: unknown }
        try {
            record = JSON.parse(await fs.readFile(tokenPath, 'utf8'))
        } catch {
            return c.json({ error: 'Download link expired or revoked' }, 404)
        }
        if (typeof record.token !== 'string' || !tokenMatches(token, record.token)) {
            return c.json({ error: 'Invalid download token' }, 403)
        }
        if (typeof record.expiresAt !== 'number' || record.expiresAt < Date.now()) {
            return c.json({ error: 'Download link expired' }, 410)
        }

        const filePath = path.resolve(root, name)
        if (!filePath.startsWith(root + path.sep)) {
            return c.json({ error: 'Invalid file name' }, 400)
        }

        let stat
        try {
            stat = await fs.stat(filePath)
        } catch {
            return c.json({ error: 'File not found' }, 404)
        }
        if (!stat.isFile()) return c.json({ error: 'File not found' }, 404)

        const etag = `"${stat.size.toString(16)}-${Math.trunc(stat.mtimeMs).toString(16)}"`
        if (c.req.header('if-none-match') === etag) {
            return c.body(null, 304, { ETag: etag, 'Cache-Control': 'private, max-age=3600' })
        }

        const range = parseRange(c.req.header('range'), stat.size)
        if (!range) {
            return c.body(null, 416, {
                'Content-Range': `bytes */${stat.size}`,
                'Accept-Ranges': 'bytes'
            })
        }

        const ifRange = c.req.header('if-range')
        const useRange = Boolean(c.req.header('range')) && (!ifRange || ifRange === etag)
        const start = useRange ? range.start : 0
        const end = useRange ? range.end : stat.size - 1
        const length = end - start + 1
        const mime = MIME[path.extname(name).toLowerCase()] ?? 'application/octet-stream'
        const headers: Record<string, string> = {
            'Content-Type': mime,
            'Content-Length': String(length),
            'Accept-Ranges': 'bytes',
            'Content-Disposition': `attachment; filename*=UTF-8''${encodeURIComponent(name)}`,
            'X-Content-Type-Options': 'nosniff',
            'Cache-Control': 'private, max-age=3600',
            ETag: etag,
            'Last-Modified': stat.mtime.toUTCString()
        }
        if (useRange) headers['Content-Range'] = `bytes ${start}-${end}/${stat.size}`

        if (c.req.method === 'HEAD') {
            return c.body(null, useRange ? 206 : 200, headers)
        }

        const nodeStream = createReadStream(filePath, { start, end })
        const webStream = Readable.toWeb(nodeStream) as ReadableStream
        return c.body(webStream, useRange ? 206 : 200, headers)
    })

    return app
}
