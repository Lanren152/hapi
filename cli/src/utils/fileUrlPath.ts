import { fileURLToPath } from 'node:url'

/**
 * Convert a file:// URL to a path without assuming the URL was produced on
 * the host platform. Codex/ACP sessions can emit POSIX file URLs while the
 * CLI runs on Windows; native fileURLToPath rejects those as non-absolute.
 */
export function fileUrlToPathPortable(value: string): string | null {
    try {
        return fileURLToPath(value)
    } catch {
        // Fall through to decoding the URL pathname for foreign-platform URLs.
    }

    let url: URL
    try {
        url = new URL(value)
    } catch {
        return null
    }
    if (url.protocol !== 'file:') {
        return null
    }
    // Native fileURLToPath rejects non-local hosts; do not silently turn a
    // remote file URL into a local path.
    if (url.host !== '' && url.host !== 'localhost') {
        return null
    }
    // fileURLToPath rejects encoded separators; keep that fail-closed behavior.
    if (/%2f|%5c/i.test(url.pathname)) {
        return null
    }
    try {
        return decodeURIComponent(url.pathname)
    } catch {
        return null
    }
}
