import { constants } from 'node:fs'
import { copyFile, link, mkdir, readFile, stat, writeFile } from 'node:fs/promises'
import { randomBytes } from 'node:crypto'
import path from 'node:path'
import { z } from 'zod'
import { sharedFilesRoot } from './sharedFiles'

const TOKEN_TTL_MS = 7 * 24 * 60 * 60 * 1000

export const StageSharedFileRequestSchema = z.object({
    path: z.string().trim().min(1).max(4096),
    fileName: z.string().trim().max(255).optional()
}).strict()

export type StageSharedFileRequest = z.infer<typeof StageSharedFileRequestSchema>

export type StagedSharedFile = {
    /** Relative URL; the caller composes the origin the phone can actually reach. */
    urlPath: string
    name: string
    size: number
    expiresAt: number
}

function safeFileName(raw: string | undefined, fallback: string): string {
    const candidate = (raw ?? '').trim() || fallback
    const name = path.basename(candidate)
    if (!name || name === '.' || name === '..' || name.includes('\0')) {
        throw new Error('Invalid file name')
    }
    return name.slice(0, 255)
}

function timestampSuffix(): string {
    return new Date().toISOString().replace(/[-:]/g, '').replace(/\.\d+Z$/, 'Z').replace('T', '-')
}

/**
 * Stage a file the CLI already has on disk into the hub's shared directory and
 * mint a download token. Hardlink when the volumes match (no extra bytes), copy
 * otherwise. The token is what `/api/shared-files/:token/:name` checks.
 */
export async function stageSharedFile(
    request: StageSharedFileRequest,
    root: string = sharedFilesRoot()
): Promise<StagedSharedFile> {
    if (!path.isAbsolute(request.path)) {
        throw new Error('Path must be absolute')
    }
    const source = path.resolve(request.path)
    const info = await stat(source)
    if (!info.isFile()) {
        throw new Error('Path is not a regular file')
    }
    if (info.size <= 0) {
        throw new Error('File is empty')
    }

    await mkdir(root, { recursive: true })
    const baseName = safeFileName(request.fileName, path.basename(source))
    let name = baseName
    let dest = path.join(root, name)
    const existing = await stat(dest).catch(() => null)
    if (existing) {
        const sameFile = existing.dev === info.dev && existing.ino === info.ino && existing.size === info.size
        if (!sameFile) {
            const ext = path.extname(baseName)
            name = `${baseName.slice(0, baseName.length - ext.length)}-${timestampSuffix()}${ext}`
            dest = path.join(root, name)
        }
    }

    if (!(await stat(dest).catch(() => null))) {
        try {
            await link(source, dest)
        } catch {
            await copyFile(source, dest, constants.COPYFILE_EXCL)
        }
    }

    // Reuse a live token for the same staged name: re-sending a file must not
    // invalidate links already sitting in the chat (403 hit 2026-12-06).
    const tokenDir = path.join(root, '.tokens')
    const tokenPath = path.join(tokenDir, `${encodeURIComponent(name)}.json`)
    const existingToken = await readFile(tokenPath, 'utf8')
        .then((raw) => JSON.parse(raw) as { token?: unknown; expiresAt?: unknown })
        .catch(() => null)
    if (existingToken
        && typeof existingToken.token === 'string'
        && typeof existingToken.expiresAt === 'number'
        && existingToken.expiresAt > Date.now()) {
        return {
            urlPath: `/api/shared-files/${existingToken.token}/${encodeURIComponent(name)}`,
            name,
            size: info.size,
            expiresAt: existingToken.expiresAt
        }
    }

    const token = randomBytes(24).toString('base64url')
    const expiresAt = Date.now() + TOKEN_TTL_MS
    await mkdir(tokenDir, { recursive: true })
    await writeFile(tokenPath, JSON.stringify({ token, expiresAt }), { encoding: 'utf8', mode: 0o600 })

    return {
        urlPath: `/api/shared-files/${token}/${encodeURIComponent(name)}`,
        name,
        size: info.size,
        expiresAt
    }
}
