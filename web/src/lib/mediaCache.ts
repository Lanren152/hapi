const DB_NAME = 'hapi-media-cache'
const DB_VERSION = 1
const STORE = 'media'

export type CachedMediaRecord = {
    key: string
    blob: Blob
    size: number
    fileName: string
    mimeType: string
    savedAt: number
}

export type CachedMediaSummary = {
    key: string
    size: number
    fileName: string
    savedAt: number
}

function openMediaDb(): Promise<IDBDatabase> {
    return new Promise((resolve, reject) => {
        if (typeof indexedDB === 'undefined') {
            reject(new Error('IndexedDB unavailable'))
            return
        }
        const request = indexedDB.open(DB_NAME, DB_VERSION)
        request.onupgradeneeded = () => {
            const db = request.result
            if (!db.objectStoreNames.contains(STORE)) {
                db.createObjectStore(STORE, { keyPath: 'key' })
            }
        }
        request.onsuccess = () => resolve(request.result)
        request.onerror = () => reject(request.error ?? new Error('Failed to open media cache'))
    })
}

function runRequest<T>(request: IDBRequest<T>): Promise<T> {
    return new Promise((resolve, reject) => {
        request.onsuccess = () => resolve(request.result)
        request.onerror = () => reject(request.error ?? new Error('Media cache request failed'))
    })
}

export function generatedMediaCacheKey(sessionId: string, imageId: string): string {
    return `generated:${sessionId}:${imageId}`
}

export function fileUrlCacheKey(url: string): string {
    return `file:${url}`
}

export async function getCachedMedia(key: string): Promise<CachedMediaRecord | null> {
    try {
        const db = await openMediaDb()
        const tx = db.transaction(STORE, 'readonly')
        const record = await runRequest(tx.objectStore(STORE).get(key)) as CachedMediaRecord | undefined
        db.close()
        return record ?? null
    } catch {
        return null
    }
}

export async function putCachedMedia(record: Omit<CachedMediaRecord, 'savedAt'> & { savedAt?: number }): Promise<void> {
    try {
        const db = await openMediaDb()
        await new Promise<void>((resolve, reject) => {
            const tx = db.transaction(STORE, 'readwrite')
            tx.objectStore(STORE).put({
                ...record,
                size: record.blob.size,
                savedAt: record.savedAt ?? Date.now()
            } satisfies CachedMediaRecord)
            tx.oncomplete = () => resolve()
            tx.onerror = () => reject(tx.error ?? new Error('Failed to store media'))
            tx.onabort = () => reject(tx.error ?? new Error('Media transaction aborted'))
        })
        db.close()
    } catch {
        // Cache writes are best-effort; the blob still renders from memory.
    }
}

export async function listCachedMedia(): Promise<CachedMediaSummary[]> {
    try {
        const db = await openMediaDb()
        const tx = db.transaction(STORE, 'readonly')
        const records = await runRequest(tx.objectStore(STORE).getAll()) as CachedMediaRecord[]
        db.close()
        return records
            .map((record) => ({
                key: record.key,
                size: record.size,
                fileName: record.fileName,
                savedAt: record.savedAt
            }))
            .sort((a, b) => b.savedAt - a.savedAt)
    } catch {
        return []
    }
}

export async function clearCachedMedia(): Promise<{ count: number; bytes: number }> {
    try {
        const records = await listCachedMedia()
        const totalBytes = records.reduce((sum, record) => sum + record.size, 0)
        const db = await openMediaDb()
        await new Promise<void>((resolve, reject) => {
            const tx = db.transaction(STORE, 'readwrite')
            tx.objectStore(STORE).clear()
            tx.oncomplete = () => resolve()
            tx.onerror = () => reject(tx.error ?? new Error('Failed to clear media cache'))
            tx.onabort = () => reject(tx.error ?? new Error('Media clear transaction aborted'))
        })
        db.close()
        return { count: records.length, bytes: totalBytes }
    } catch {
        return { count: 0, bytes: 0 }
    }
}
