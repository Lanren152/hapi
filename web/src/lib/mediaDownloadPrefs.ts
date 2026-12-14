export type MediaDownloadPrefs = {
    /** Keep a local copy of chat images / generated media / hapi-block files. */
    autoDownloadFiles: boolean
    /** Skip auto-download on mobile data; tapping a card still fetches it. */
    autoDownloadWifiOnly: boolean
}

export const DEFAULT_MEDIA_DOWNLOAD_PREFS: MediaDownloadPrefs = {
    autoDownloadFiles: true,
    autoDownloadWifiOnly: true
}

export const MEDIA_DOWNLOAD_PREFS_STORAGE_KEY = 'hapi:mediaDownloadPrefs:v1'

function parsePrefs(raw: unknown): MediaDownloadPrefs {
    const value = raw && typeof raw === 'object' ? raw as Partial<MediaDownloadPrefs> : {}
    return {
        autoDownloadFiles: typeof value.autoDownloadFiles === 'boolean'
            ? value.autoDownloadFiles
            : DEFAULT_MEDIA_DOWNLOAD_PREFS.autoDownloadFiles,
        autoDownloadWifiOnly: typeof value.autoDownloadWifiOnly === 'boolean'
            ? value.autoDownloadWifiOnly
            : DEFAULT_MEDIA_DOWNLOAD_PREFS.autoDownloadWifiOnly
    }
}

export function normalizeMediaDownloadPrefs(raw: unknown): MediaDownloadPrefs {
    return parsePrefs(raw)
}

export function loadMediaDownloadPrefs(): MediaDownloadPrefs {
    try {
        const raw = localStorage.getItem(MEDIA_DOWNLOAD_PREFS_STORAGE_KEY)
        if (!raw) return { ...DEFAULT_MEDIA_DOWNLOAD_PREFS }
        return parsePrefs(JSON.parse(raw))
    } catch {
        return { ...DEFAULT_MEDIA_DOWNLOAD_PREFS }
    }
}

export function saveMediaDownloadPrefs(prefs: MediaDownloadPrefs): void {
    try {
        localStorage.setItem(MEDIA_DOWNLOAD_PREFS_STORAGE_KEY, JSON.stringify(prefs))
    } catch {
        // Ignore storage errors
    }
}

type NetworkInformationLike = {
    saveData?: boolean
    type?: string
    effectiveType?: string
}

/**
 * Best-effort metered-network probe. Browsers expose `type` only on some
 * platforms; when unknown we do not block the prefetch (Android falls back to
 * WorkManager's CONNECTED constraint on unknown networks too).
 */
export function isMeteredConnection(): boolean {
    if (typeof navigator === 'undefined') return false
    const connection = (navigator as unknown as { connection?: NetworkInformationLike }).connection
    if (!connection) return false
    if (connection.saveData === true) return true
    return connection.type === 'cellular'
}

export function canAutoDownloadNow(prefs: MediaDownloadPrefs): boolean {
    if (!prefs.autoDownloadFiles) return false
    if (prefs.autoDownloadWifiOnly && isMeteredConnection()) return false
    if (typeof navigator !== 'undefined' && navigator.onLine === false) return false
    return true
}
