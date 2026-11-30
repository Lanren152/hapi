import { promises as fs } from 'node:fs'
import { isAbsolute } from 'node:path'

export type ScheduleOutputScan = {
    count: number
    latestAt: number | null
    error?: string
}

const DEFAULT_MAX_DEPTH = 4
const DEFAULT_MAX_ENTRIES = 2000

/**
 * Count files under `root` modified in the last 24h (or since `since`), and
 * return the newest mtime. Hub-local filesystem only; symlinks are skipped so
 * a routine cannot make the scanner loop or escape its output directory.
 */
export async function scanScheduleOutput(
    root: string | null,
    since: number,
    options: { maxDepth?: number; maxEntries?: number } = {}
): Promise<ScheduleOutputScan> {
    if (!root?.trim()) return { count: 0, latestAt: null }
    if (!isAbsolute(root)) return { count: 0, latestAt: null, error: 'outputPath must be absolute' }

    const maxDepth = options.maxDepth ?? DEFAULT_MAX_DEPTH
    const maxEntries = options.maxEntries ?? DEFAULT_MAX_ENTRIES
    let count = 0
    let latestAt: number | null = null
    let visited = 0
    let truncated = false

    const considerFile = (mtimeMs: number): void => {
        if (mtimeMs < since) return
        count += 1
        if (latestAt == null || mtimeMs > latestAt) latestAt = mtimeMs
    }

    try {
        const rootStat = await fs.lstat(root)
        if (rootStat.isSymbolicLink()) return { count: 0, latestAt: null }
        if (rootStat.isFile()) {
            considerFile(rootStat.mtimeMs)
            return { count, latestAt }
        }
        if (!rootStat.isDirectory()) return { count: 0, latestAt: null }

        const stack: Array<{ path: string; depth: number }> = [{ path: root, depth: 0 }]
        while (stack.length > 0) {
            const current = stack.pop()!
            let entries
            try {
                entries = await fs.readdir(current.path, { withFileTypes: true })
            } catch {
                continue
            }
            for (const entry of entries) {
                visited += 1
                if (visited > maxEntries) {
                    truncated = true
                    break
                }
                if (entry.isSymbolicLink()) continue
                const child = `${current.path}${current.path.endsWith('/') || current.path.endsWith('\\') ? '' : '/'}${entry.name}`
                if (entry.isDirectory()) {
                    if (current.depth < maxDepth) stack.push({ path: child, depth: current.depth + 1 })
                    continue
                }
                if (!entry.isFile()) continue
                try {
                    const stat = await fs.stat(child)
                    considerFile(stat.mtimeMs)
                } catch {
                    // A file can disappear mid-scan; ignore it.
                }
            }
            if (truncated) break
        }
        return {
            count,
            latestAt,
            ...(truncated ? { error: `scan truncated at ${maxEntries} entries` } : {})
        }
    } catch (error) {
        return {
            count: 0,
            latestAt: null,
            error: error instanceof Error ? error.message : String(error)
        }
    }
}
