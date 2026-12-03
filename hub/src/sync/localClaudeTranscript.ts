import { copyFile, mkdir, readdir, rename, stat, unlink } from 'node:fs/promises'
import { homedir } from 'node:os'
import { join } from 'node:path'

/**
 * Optional cleanup of the on-disk Claude Code transcript when a HAPI session
 * is deleted. Claude stores transcripts as
 * `<claude config dir>/projects/<project>/<claudeSessionId>.jsonl`; the hub
 * deletes only its own row, so the file survives unless asked otherwise.
 *
 * The transcript is moved (never unlinked) into `<projects>/.deleted/` so the
 * operation is reversible by hand.
 */

export type LocalCleanupStatus = 'done' | 'skipped' | 'failed'

export interface LocalCleanupResult {
    status: LocalCleanupStatus
    reason?: string
    movedCount?: number
}

export interface ClaudeSessionReference {
    id: string
    metadata?: {
        claudeSessionId?: string
        claudeSessionIdHistory?: string[]
    } | null
}

export interface ClaudeTranscriptCleanupOptions {
    claudeSessionId: string
    /** Session working directory, used only for diagnostics. */
    directory?: string | null
    /** Test hook; production callers use the Claude config dir. */
    claudeProjectsRoot?: string
    now?: () => number
    logger?: Pick<Console, 'warn'>
}

/** `deleteLocalRecords=1` or `=true` opts in; everything else keeps the old behavior. */
export function parseDeleteLocalRecords(value: string | undefined): boolean {
    return value === '1' || value?.toLowerCase() === 'true'
}

/**
 * Resolve `<config dir>/projects`. Claude Code honors CLAUDE_CONFIG_DIR; tests
 * override HOME (or pass an explicit root) instead of touching the real home.
 */
export function getClaudeProjectsRoot(env: NodeJS.ProcessEnv = process.env): string {
    const configDir = env.CLAUDE_CONFIG_DIR?.trim()
    if (configDir) {
        return join(configDir, 'projects')
    }
    const home = env.HOME?.trim() || env.USERPROFILE?.trim() || homedir()
    return join(home, '.claude', 'projects')
}

/**
 * True when a HAPI session other than the one being deleted still points at
 * this Claude session id. Such a transcript must not be moved: the other
 * session may resume it.
 */
export function isClaudeSessionIdReferencedByOtherSessions(
    sessions: Iterable<ClaudeSessionReference>,
    deletingSessionId: string,
    claudeSessionId: string
): boolean {
    for (const session of sessions) {
        if (session.id === deletingSessionId) continue
        const metadata = session.metadata
        if (!metadata) continue
        if (metadata.claudeSessionId === claudeSessionId) return true
        if (metadata.claudeSessionIdHistory?.includes(claudeSessionId)) return true
    }
    return false
}

/** Claude ids are UUID-like; reject anything that could escape the filename position. */
function isSafeSessionId(value: string): boolean {
    return /^[A-Za-z0-9._-]+$/.test(value) && value !== '.' && value !== '..'
}

export async function cleanupLocalClaudeTranscript(
    options: ClaudeTranscriptCleanupOptions
): Promise<LocalCleanupResult> {
    const logger = options.logger ?? console
    const claudeSessionId = options.claudeSessionId
    if (!isSafeSessionId(claudeSessionId)) {
        return { status: 'skipped', reason: 'invalid-claude-session-id' }
    }

    const projectsRoot = options.claudeProjectsRoot ?? getClaudeProjectsRoot()

    try {
        const projectsRootExists = await isDirectory(projectsRoot)
        if (!projectsRootExists) {
            return { status: 'skipped', reason: 'claude-projects-dir-not-found' }
        }

        const matches = await findTranscriptFiles(projectsRoot, `${claudeSessionId}.jsonl`)
        if (matches.length === 0) {
            return { status: 'skipped', reason: 'transcript-not-found' }
        }

        const trashDir = join(projectsRoot, '.deleted')
        await mkdir(trashDir, { recursive: true })
        const stamp = options.now?.() ?? Date.now()

        let movedCount = 0
        for (const source of matches) {
            const destination = await uniqueDestination(trashDir, `${stamp}-${claudeSessionId}.jsonl`)
            await moveFile(source, destination)
            movedCount += 1
        }

        return { status: 'done', movedCount }
    } catch (error) {
        logger.warn('[local-claude-cleanup] failed to move transcript', {
            claudeSessionId,
            directory: options.directory ?? null,
            error
        })
        return { status: 'failed', reason: 'transcript-move-failed' }
    }
}

async function findTranscriptFiles(root: string, fileName: string): Promise<string[]> {
    const matches: string[] = []
    const pending = [root]

    while (pending.length > 0) {
        const dir = pending.pop()!
        let entries
        try {
            entries = await readdir(dir, { withFileTypes: true })
        } catch (error) {
            if (dir === root && isErrnoCode(error, 'ENOENT')) return []
            throw error
        }

        for (const entry of entries) {
            if (entry.isDirectory()) {
                // Never re-scan our own trash: its names are prefixed, but a
                // user-restored bare file there must not be moved twice.
                if (entry.name === '.deleted') continue
                pending.push(join(dir, entry.name))
            } else if (entry.isFile() && entry.name === fileName) {
                matches.push(join(dir, entry.name))
            }
        }
    }

    return matches.sort()
}

async function uniqueDestination(dir: string, fileName: string): Promise<string> {
    let candidate = join(dir, fileName)
    let attempt = 0
    while (await pathExists(candidate)) {
        attempt += 1
        candidate = join(dir, fileName.replace(/\.jsonl$/, `-${attempt}.jsonl`))
    }
    return candidate
}

async function moveFile(source: string, destination: string): Promise<void> {
    try {
        await rename(source, destination)
    } catch (error) {
        // Moving within the same home should not cross devices, but keep the
        // operation working when projects live on another mount.
        if (!isErrnoCode(error, 'EXDEV')) throw error
        await copyFile(source, destination)
        await unlink(source)
    }
}

async function isDirectory(path: string): Promise<boolean> {
    try {
        return (await stat(path)).isDirectory()
    } catch (error) {
        if (isErrnoCode(error, 'ENOENT') || isErrnoCode(error, 'ENOTDIR')) return false
        throw error
    }
}

async function pathExists(path: string): Promise<boolean> {
    try {
        await stat(path)
        return true
    } catch (error) {
        if (isErrnoCode(error, 'ENOENT') || isErrnoCode(error, 'ENOTDIR')) return false
        throw error
    }
}

function isErrnoCode(error: unknown, code: string): boolean {
    return typeof error === 'object' && error !== null && (error as NodeJS.ErrnoException).code === code
}
