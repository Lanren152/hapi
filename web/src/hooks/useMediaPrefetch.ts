import { useEffect } from 'react'
import { parseRichBlock } from '@hapi/protocol'
import type { ApiClient } from '@/api/client'
import type { ChatBlock } from '@/chat/types'
import {
    fileUrlCacheKey,
    generatedMediaCacheKey,
    getCachedMedia
} from '@/lib/mediaCache'
import {
    loadFileUrlBlob,
    loadGeneratedMediaCached
} from '@/lib/mediaDownload'
import {
    canAutoDownloadNow,
    loadMediaDownloadPrefs
} from '@/lib/mediaDownloadPrefs'

const MAX_PREFETCH_PER_RUN = 20
const HAPI_BLOCK_FENCE = /```hapi-block[^\n]*\n([\s\S]*?)```/g
const inFlightFiles = new Set<string>()

export type PrefetchFileItem = {
    key: string
    url: string
    fileName: string
}

/** Extract hapi-block `file` card URLs from agent markdown text blocks. */
export function extractFileBlockItems(blocks: readonly ChatBlock[]): PrefetchFileItem[] {
    const seen = new Set<string>()
    const items: PrefetchFileItem[] = []
    for (const block of blocks) {
        if (block.kind !== 'agent-text') continue
        HAPI_BLOCK_FENCE.lastIndex = 0
        let match: RegExpExecArray | null
        while ((match = HAPI_BLOCK_FENCE.exec(block.text)) !== null) {
            const parsed = parseRichBlock(match[1] ?? '')
            if (!parsed.ok || parsed.block.type !== 'file') continue
            const url = parsed.block.url
            if (!url || seen.has(url)) continue
            seen.add(url)
            items.push({
                key: fileUrlCacheKey(url),
                url,
                fileName: parsed.block.fileName
            })
        }
    }
    return items
}

/**
 * Background prefetch matching Android MediaPrefetchWorker: when
 * auto-download is on (and not on metered data with Wi-Fi-only enabled),
 * fetch generated media and hapi-block file cards into the local cache.
 */
export function useMediaPrefetch(
    api: ApiClient,
    sessionId: string,
    blocks: readonly ChatBlock[],
    enabled = true
): void {
    useEffect(() => {
        if (!enabled) return
        if (!canAutoDownloadNow(loadMediaDownloadPrefs())) return

        const media = blocks
            .filter((block): block is Extract<ChatBlock, { kind: 'generated-image' }> => block.kind === 'generated-image')
            .map((block) => ({
                kind: 'generated' as const,
                key: generatedMediaCacheKey(sessionId, block.imageId),
                imageId: block.imageId,
                fileName: block.fileName,
                mimeType: block.mimeType
            }))
        const files = extractFileBlockItems(blocks).map((item) => ({
            kind: 'file' as const,
            ...item
        }))
        const queue = [...media, ...files]
        if (queue.length === 0) return

        let cancelled = false
        void (async () => {
            let attempted = 0
            for (const item of queue) {
                if (cancelled || attempted >= MAX_PREFETCH_PER_RUN) break
                if (!canAutoDownloadNow(loadMediaDownloadPrefs())) break
                const cached = await getCachedMedia(item.key)
                if (cancelled) break
                if (cached) continue
                if (item.kind === 'file' && inFlightFiles.has(item.key)) continue
                attempted += 1
                try {
                    if (item.kind === 'generated') {
                        await loadGeneratedMediaCached(api, sessionId, item.imageId, {
                            fileName: item.fileName,
                            mimeType: item.mimeType ?? undefined
                        })
                    } else {
                        inFlightFiles.add(item.key)
                        try {
                            await loadFileUrlBlob(item.url, item.fileName)
                        } finally {
                            inFlightFiles.delete(item.key)
                        }
                    }
                } catch {
                    // Failed downloads count against this run's budget; the
                    // next session update retries naturally.
                }
            }
        })()

        return () => {
            cancelled = true
        }
    }, [api, sessionId, blocks, enabled])
}
