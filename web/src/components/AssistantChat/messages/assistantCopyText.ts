import type { ThreadAssistantMessagePart } from '@assistant-ui/react'
import { stripNotifySummaryFooter } from '@hapi/protocol/messages'
import { richBlockCopyText } from '@/lib/rich-block'

export function getAssistantCopyText(
    parts: readonly ThreadAssistantMessagePart[],
    options?: { stripNotifySummary?: boolean }
): string {
    const strip = options?.stripNotifySummary === true
    return parts
        .filter((part) => part.type === 'text')
        .map((part) => {
            // Valid hapi-block fences become readable summaries; invalid or
            // half-open fences stay as their original Markdown code block.
            const trimmed = richBlockCopyText(part.text).trim()
            return strip ? stripNotifySummaryFooter(trimmed) : trimmed
        })
        .filter((text) => text.length > 0)
        .join('\n\n')
}
