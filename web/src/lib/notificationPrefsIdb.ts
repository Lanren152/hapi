import {
    DEFAULT_NOTIFICATION_PREFS,
    normalizeNotificationPrefs,
    type NotificationPrefs
} from './notificationPrefs'

const DB_NAME = 'hapi-notification-prefs'
const STORE = 'prefs'
const KEY = 'current'

function openPrefsDb(): Promise<IDBDatabase> {
    return new Promise((resolve, reject) => {
        if (typeof indexedDB === 'undefined') {
            reject(new Error('IndexedDB unavailable'))
            return
        }
        const request = indexedDB.open(DB_NAME, 1)
        request.onupgradeneeded = () => {
            const db = request.result
            if (!db.objectStoreNames.contains(STORE)) {
                db.createObjectStore(STORE)
            }
        }
        request.onsuccess = () => resolve(request.result)
        request.onerror = () => reject(request.error ?? new Error('Failed to open notification prefs DB'))
    })
}

/**
 * Mirror notification prefs into IndexedDB so the service worker can read
 * them while handling a push event (SW has no access to localStorage).
 */
export async function writeNotificationPrefsToIdb(prefs: NotificationPrefs): Promise<void> {
    try {
        const db = await openPrefsDb()
        await new Promise<void>((resolve, reject) => {
            const tx = db.transaction(STORE, 'readwrite')
            tx.objectStore(STORE).put(prefs, KEY)
            tx.oncomplete = () => resolve()
            tx.onerror = () => reject(tx.error ?? new Error('Failed to store notification prefs'))
            tx.onabort = () => reject(tx.error ?? new Error('Notification prefs transaction aborted'))
        })
        db.close()
    } catch {
        // Best-effort: the SW falls back to defaults when IDB is unavailable.
    }
}

export async function readNotificationPrefsFromIdb(): Promise<NotificationPrefs> {
    try {
        const db = await openPrefsDb()
        const raw = await new Promise<unknown>((resolve, reject) => {
            const tx = db.transaction(STORE, 'readonly')
            const request = tx.objectStore(STORE).get(KEY)
            request.onsuccess = () => resolve(request.result)
            request.onerror = () => reject(request.error ?? new Error('Failed to read notification prefs'))
        })
        db.close()
        if (raw === undefined) return { ...DEFAULT_NOTIFICATION_PREFS }
        return normalizeNotificationPrefs(raw)
    } catch {
        return { ...DEFAULT_NOTIFICATION_PREFS }
    }
}
