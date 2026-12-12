import { createHash } from 'node:crypto'
import { createReadStream } from 'node:fs'
import { copyFile, mkdir, realpath, stat } from 'node:fs/promises'
import { basename, extname, join, relative, resolve, sep } from 'node:path'

/** Matches the ReadFile RPC cap; an artifact the phone cannot read is not worth copying. */
const DEFAULT_MAX_BYTES = 10 * 1024 * 1024
const SNAPSHOT_DIR = join('.hapi', 'artifacts')

export type ArtifactSnapshotResult =
    | { ok: true; path: string; copied: boolean }
    | { ok: false; error: string }

/**
 * Make an artifact path readable by the phone.
 *
 * The ReadFile RPC only accepts paths inside the session working directory.
 * A card for a file elsewhere would render fine and then fail on tap, so the
 * tool that emits it snapshots the file into `.hapi/artifacts/` and rewrites
 * the card to the copy. The original stays untouched, the read sandbox stays
 * exactly as narrow as before, and the card keeps working if the source moves.
 */
export async function snapshotArtifactPath(
    artifactPath: string,
    workingDirectory: string,
    options: { maxBytes?: number } = {}
): Promise<ArtifactSnapshotResult> {
    const cwd = resolve(workingDirectory)
    const target = resolve(cwd, artifactPath)

    let realCwd: string
    let realTarget: string
    try {
        ;[realCwd, realTarget] = await Promise.all([realpath(cwd), realpath(target)])
    } catch {
        return { ok: false, error: `artifact file not found: ${artifactPath}. Write the file first, then emit the card.` }
    }

    const info = await stat(realTarget).catch(() => null)
    if (!info) {
        return { ok: false, error: `artifact file not found: ${artifactPath}. Write the file first, then emit the card.` }
    }
    if (!info.isFile()) {
        return { ok: false, error: `artifact path is not a regular file: ${artifactPath}.` }
    }
    const maxBytes = options.maxBytes ?? DEFAULT_MAX_BYTES
    if (info.size > maxBytes) {
        return {
            ok: false,
            error: `artifact file is too large (${info.size} bytes; limit ${maxBytes}). Move it to a file card instead.`,
        }
    }

    if (isWithin(realTarget, realCwd)) {
        return { ok: true, path: artifactPath, copied: false }
    }

    try {
        const hash = await hashFile(realTarget)
        const dir = join(cwd, SNAPSHOT_DIR)
        await mkdir(dir, { recursive: true })
        const destination = join(dir, `${hash.slice(0, 12)}-${safeFileName(basename(realTarget))}`)
        const existing = await stat(destination).catch(() => null)
        if (!existing || existing.size !== info.size) {
            await copyFile(realTarget, destination)
        }
        return {
            ok: true,
            path: relative(cwd, destination).split(sep).join('/'),
            copied: true,
        }
    } catch (error) {
        const message = error instanceof Error ? error.message : String(error)
        return { ok: false, error: `could not snapshot artifact into ${SNAPSHOT_DIR}: ${message}` }
    }
}

function isWithin(target: string, root: string): boolean {
    const left = process.platform === 'win32' ? target.toLowerCase() : target
    const right = process.platform === 'win32' ? root.toLowerCase() : root
    if (left === right) return true
    return left.startsWith(right.endsWith(sep) ? right : right + sep)
}

async function hashFile(path: string): Promise<string> {
    const hash = createHash('sha256')
    for await (const chunk of createReadStream(path)) {
        hash.update(chunk as Buffer)
    }
    return hash.digest('hex')
}

/** Keep the extension, drop characters Windows rejects, cap the stem. */
function safeFileName(name: string): string {
    const cleaned = name.replace(/[<>:"/\\|?*\u0000-\u001f]/g, '_').trim()
    const base = cleaned || 'artifact'
    const extension = extname(base).slice(0, 16)
    const stem = extension ? base.slice(0, base.length - extension.length) : base
    return `${stem.slice(0, 64) || 'artifact'}${extension}`
}
