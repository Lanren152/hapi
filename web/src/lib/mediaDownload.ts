import type { ApiClient } from '@/api/client'
import {
    fileUrlCacheKey,
    generatedMediaCacheKey,
    getCachedMedia,
    putCachedMedia
} from './mediaCache'

export type DownloadProgressHandler = (loaded: number, total: number | null) => void

export async function loadGeneratedMediaBlob(
    api: ApiClient,
    sessionId: string,
    imageId: string,
    options?: {
        onProgress?: DownloadProgressHandler
        signal?: AbortSignal
        useCache?: boolean
        fileName?: string
        mimeType?: string
    }
): Promise<Blob> {
    const key = generatedMediaCacheKey(sessionId, imageId)
    if (options?.useCache !== false) {
        const cached = await getCachedMedia(key)
        if (cached) {
            options?.onProgress?.(cached.size, cached.size)
            return cached.blob
        }
    }
    const supportsProgress = typeof api.getGeneratedImageBlobWithProgress === 'function'
    const blob = supportsProgress
        ? await api.getGeneratedImageBlobWithProgress(sessionId, imageId, {
            onProgress: options?.onProgress,
            signal: options?.signal
        })
        : await api.getGeneratedImageBlob(sessionId, imageId)
    if (!supportsProgress) {
        options?.onProgress?.(blob.size, blob.size)
    }
    if (options?.useCache !== false) {
        await putCachedMedia({
            key,
            blob,
            size: blob.size,
            fileName: options?.fileName ?? imageId,
            mimeType: options?.mimeType ?? blob.type
        })
    }
    return blob
}

async function readResponseBlob(res: Response, onProgress?: DownloadProgressHandler): Promise<Blob> {
    const contentLength = res.headers.get('content-length')
    const total = contentLength !== null && Number.isFinite(Number(contentLength)) ? Number(contentLength) : null
    if (!res.body) {
        const blob = await res.blob()
        onProgress?.(blob.size, total ?? blob.size)
        return blob
    }
    const reader = res.body.getReader()
    const chunks: BlobPart[] = []
    let loaded = 0
    for (;;) {
        const { done, value } = await reader.read()
        if (done) break
        if (value) {
            const copy = new Uint8Array(value.byteLength)
            copy.set(value)
            chunks.push(copy.buffer)
            loaded += value.byteLength
            onProgress?.(loaded, total)
        }
    }
    const blob = new Blob(chunks, { type: res.headers.get('content-type') ?? 'application/octet-stream' })
    onProgress?.(blob.size, total ?? blob.size)
    return blob
}

/** Fetch a hapi-block `file` card URL, cache it locally, and report progress. */
export async function loadFileUrlBlob(
    url: string,
    fileName: string,
    options?: {
        onProgress?: DownloadProgressHandler
        signal?: AbortSignal
        useCache?: boolean
    }
): Promise<Blob> {
    const key = fileUrlCacheKey(url)
    if (options?.useCache !== false) {
        const cached = await getCachedMedia(key)
        if (cached) {
            options?.onProgress?.(cached.size, cached.size)
            return cached.blob
        }
    }
    const res = await fetch(url, { signal: options?.signal })
    if (!res.ok) {
        throw new Error(`HTTP ${res.status}`)
    }
    const blob = await readResponseBlob(res, options?.onProgress)
    if (options?.useCache !== false) {
        await putCachedMedia({
            key,
            blob,
            size: blob.size,
            fileName,
            mimeType: blob.type
        })
    }
    return blob
}

export function triggerBlobDownload(blob: Blob, fileName: string): void {
    const url = URL.createObjectURL(blob)
    const anchor = document.createElement('a')
    anchor.href = url
    anchor.download = fileName
    document.body.appendChild(anchor)
    anchor.click()
    anchor.remove()
    window.setTimeout(() => URL.revokeObjectURL(url), 1000)
}

type InFlightGenerated = {
    promise: Promise<Blob>
    listeners: Set<DownloadProgressHandler>
}

const inFlightGenerated = new Map<string, InFlightGenerated>()

/**
 * Cache-first generated-media loader shared by the media card and the
 * background prefetcher. Concurrent callers share one fetch and all receive
 * progress updates.
 */
export async function loadGeneratedMediaCached(
    api: ApiClient,
    sessionId: string,
    imageId: string,
    options?: {
        onProgress?: DownloadProgressHandler
        signal?: AbortSignal
        useCache?: boolean
        fileName?: string
        mimeType?: string
    }
): Promise<Blob> {
    const key = generatedMediaCacheKey(sessionId, imageId)
    if (options?.useCache !== false) {
        const cached = await getCachedMedia(key)
        if (cached) {
            options?.onProgress?.(cached.size, cached.size)
            return cached.blob
        }
    }
    const existing = inFlightGenerated.get(key)
    if (existing) {
        const listener = options?.onProgress
        if (listener) existing.listeners.add(listener)
        try {
            return await existing.promise
        } finally {
            if (listener) existing.listeners.delete(listener)
        }
    }
    const listeners = new Set<DownloadProgressHandler>()
    if (options?.onProgress) listeners.add(options.onProgress)
    const entry: InFlightGenerated = {
        promise: Promise.resolve(new Blob()),
        listeners
    }
    const promise = loadGeneratedMediaBlob(api, sessionId, imageId, {
        ...options,
        onProgress: (loaded, total) => {
            for (const listener of listeners) listener(loaded, total)
        }
    }).finally(() => {
        if (inFlightGenerated.get(key) === entry) {
            inFlightGenerated.delete(key)
        }
    })
    entry.promise = promise
    inFlightGenerated.set(key, entry)
    try {
        return await promise
    } finally {
        if (options?.onProgress) listeners.delete(options.onProgress)
    }
}
