/**
 * Per-call usage for the remote (SDK) Claude path.
 *
 * Some Claude Code versions emit zeroed `message.usage` in stream-json
 * assistant events while writing the real per-call usage to the on-disk
 * transcript (`~/.claude/projects/<project>/<session>.jsonl`). The `result`
 * message only carries the whole-turn cumulative usage, which is useless as a
 * context-size numerator (it exceeds the window on multi-call turns).
 *
 * This index tails the transcript and maps `message.id` → usage, so the
 * converter can attach real numbers (and `context_tokens`) to assistant
 * messages, and expose the last main-chain call's context size on the round
 * summary. Reads are incremental after the first 4 MB tail; a missing or
 * unreadable transcript degrades to null (no enrichment).
 */

import { closeSync, openSync, readSync, statSync } from 'node:fs'
import { join } from 'node:path'
import { getProjectPath } from '@/claude/utils/path'

const INITIAL_TAIL_BYTES = 4 * 1024 * 1024

export type TranscriptUsage = Record<string, unknown>

function isObject(value: unknown): value is Record<string, unknown> {
    return typeof value === 'object' && value !== null
}

/** input + cache_read + cache_creation for one API call. */
export function computeContextTokens(usage: Record<string, unknown> | null | undefined): number | null {
    if (!usage) return null
    const input = typeof usage.input_tokens === 'number' ? usage.input_tokens : 0
    const cacheRead = typeof usage.cache_read_input_tokens === 'number' ? usage.cache_read_input_tokens : 0
    const cacheCreation = typeof usage.cache_creation_input_tokens === 'number' ? usage.cache_creation_input_tokens : 0
    const total = input + cacheRead + cacheCreation
    return total > 0 ? total : null
}

export class TranscriptUsageIndex {
    private path: string | null = null
    private offset = 0
    private remainder = ''
    private loaded = false
    private usageById = new Map<string, TranscriptUsage>()
    private latestMainUsage: TranscriptUsage | null = null

    setPath(path: string | null): void {
        if (path === this.path) return
        this.path = path
        this.offset = 0
        this.remainder = ''
        this.loaded = false
        this.usageById.clear()
        this.latestMainUsage = null
    }

    lookup(messageId: string | null | undefined): TranscriptUsage | null {
        if (!messageId) return null
        this.refresh()
        return this.usageById.get(messageId) ?? null
    }

    /** Last assistant usage on the main chain (sidechains excluded). */
    latest(): TranscriptUsage | null {
        this.refresh()
        return this.latestMainUsage
    }

    private refresh(): void {
        if (!this.path) return
        let size: number
        try {
            size = statSync(this.path).size
        } catch {
            return
        }
        if (size < this.offset) {
            // Truncated/replaced file: start over.
            this.offset = 0
            this.remainder = ''
            this.loaded = false
            this.usageById.clear()
            this.latestMainUsage = null
        }
        if (!this.loaded) {
            const start = Math.max(0, size - INITIAL_TAIL_BYTES)
            const chunk = readRange(this.path, start, size - start)
            this.offset = size
            this.loaded = true
            this.consume(chunk, start > 0)
            return
        }
        if (size > this.offset) {
            const chunk = readRange(this.path, this.offset, size - this.offset)
            this.offset = size
            this.consume(chunk, false)
        }
    }

    private consume(chunk: string, dropFirstLine: boolean): void {
        let data = this.remainder + chunk
        const lines = data.split('\n')
        this.remainder = lines.pop() ?? ''
        if (dropFirstLine && lines.length > 0) {
            // The tail window may start mid-line; that fragment is not a JSON row.
            lines.shift()
        }
        for (const line of lines) {
            if (!line.trim()) continue
            let entry: unknown
            try {
                entry = JSON.parse(line)
            } catch {
                continue
            }
            if (!isObject(entry) || entry.type !== 'assistant') continue
            const message = isObject(entry.message) ? entry.message : null
            const usage = message && isObject(message.usage) ? message.usage : null
            if (!usage) continue
            const id = typeof message?.id === 'string' ? message.id : null
            if (id) {
                this.usageById.set(id, usage)
            }
            if (entry.isSidechain !== true) {
                this.latestMainUsage = usage
            }
        }
    }
}

function readRange(path: string, start: number, length: number): string {
    if (length <= 0) return ''
    let fd: number | null = null
    try {
        fd = openSync(path, 'r')
        const buffer = Buffer.alloc(length)
        const read = readSync(fd, buffer, 0, length, start)
        return buffer.subarray(0, read).toString('utf8')
    } catch {
        return ''
    } finally {
        if (fd !== null) {
            try {
                closeSync(fd)
            } catch {
                // ignore
            }
        }
    }
}

/** Transcript path for a Claude session under the configured config dir. */
export function resolveClaudeTranscriptPath(cwd: string, sessionId: string | null | undefined): string | null {
    if (!cwd || !sessionId || sessionId === 'unknown') return null
    return join(getProjectPath(cwd), `${sessionId}.jsonl`)
}
