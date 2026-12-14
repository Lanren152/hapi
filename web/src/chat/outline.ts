import type { AgentTextBlock, ChatBlock, UserTextBlock } from '@/chat/types'

export type ConversationOutlineItem = {
    id: string
    targetMessageId: string
    kind: 'user' | 'file' | 'agent'
    label: string
    createdAt: number
    /** 仅文件项：用于类型角标（扩展名派生的短标签）。 */
    fileExt?: string
}

/** One full-text hit inside the loaded conversation (user or agent prose). */
export type ConversationSearchHit = {
    id: string
    targetMessageId: string
    isUser: boolean
    excerpt: string
    createdAt: number
}

const MAX_OUTLINE_LABEL_LENGTH = 96

function collapseWhitespace(value: string): string {
    return value.replace(/\s+/g, ' ').trim()
}

export function truncateOutlineLabel(value: string, maxLength = MAX_OUTLINE_LABEL_LENGTH): string {
    const normalized = collapseWhitespace(value)
    if (normalized.length <= maxLength) {
        return normalized
    }
    return `${normalized.slice(0, Math.max(0, maxLength - 3)).trimEnd()}...`
}

function userBlockToOutlineItem(block: UserTextBlock): ConversationOutlineItem {
    const label = truncateOutlineLabel(block.text) || 'Empty message'
    return {
        id: `outline:user-text:${block.id}`,
        targetMessageId: `user-text:${block.id}`,
        kind: 'user',
        label,
        createdAt: block.createdAt
    }
}

function isLocatableOutlineBlock(block: ChatBlock): block is UserTextBlock {
    return block.kind === 'user-text'
        && !(block.invokedAt === null && block.status !== 'failed')
}

export function buildConversationOutline(blocks: readonly ChatBlock[]): ConversationOutlineItem[] {
    const items: ConversationOutlineItem[] = []

    for (const block of blocks) {
        if (isLocatableOutlineBlock(block)) {
            items.push(userBlockToOutlineItem(block))
        }
    }

    return items
}

export function getConversationMessageAnchorId(messageId: string): string {
    return `hapi-message-${messageId}`
}

const SEARCH_EXCERPT_BEFORE = 36
const SEARCH_EXCERPT_AFTER = 60

function excerptAround(text: string, index: number, length: number): string {
    const start = Math.max(0, index - SEARCH_EXCERPT_BEFORE)
    const end = Math.min(text.length, index + length + SEARCH_EXCERPT_AFTER)
    const slice = text.slice(start, end).replace(/\s+/g, ' ').trim()
    return `${start > 0 ? '…' : ''}${slice}${end < text.length ? '…' : ''}`
}

/**
 * Find case-insensitive keyword hits across loaded user and agent prose.
 * Mirrors Android `searchChatBlocks` (excerpt around the first match) while
 * using the same thread message ids as `assignThreadMessageIds` so a hit
 * lands on the rendered transcript row.
 */
export function buildConversationSearchHits(
    blocks: readonly ChatBlock[],
    query: string,
    limit = 200
): ConversationSearchHit[] {
    const needle = query.trim()
    if (!needle) return []
    const needleLower = needle.toLocaleLowerCase()
    const seen = new Map<string, number>()
    const hits: ConversationSearchHit[] = []

    for (const block of blocks) {
        if (block.kind !== 'user-text' && block.kind !== 'agent-text') continue
        const base = `${block.kind}:${block.id}`
        const occurrence = seen.get(base) ?? 0
        seen.set(base, occurrence + 1)
        const textBlock: UserTextBlock | AgentTextBlock = block
        const text = textBlock.text
        if (!text) continue
        const index = text.toLocaleLowerCase().indexOf(needleLower)
        if (index < 0) continue
        hits.push({
            id: `search:${base}${occurrence > 0 ? `~${occurrence}` : ''}`,
            targetMessageId: occurrence === 0 ? base : `${base}~${occurrence}`,
            isUser: block.kind === 'user-text',
            excerpt: excerptAround(text, index, needle.length),
            createdAt: block.createdAt
        })
        if (hits.length >= limit) break
    }

    return hits
}

/** 文件名 → 角标用的短扩展名（取最后一个点之后的字母/数字，最多 4 位）。 */
export function outlineFileExtension(fileName: string): string {
    const match = fileName.match(/\.([A-Za-z0-9]+)(?:\s|[)）]|$)/)
    return (match?.[1] ?? 'FILE').toUpperCase().slice(0, 4)
}

/**
 * 会话里 agent 发来的文件（GeneratedImageBlock：图片/视频/音频/其他文件）。
 * 与 `assignThreadMessageIds` 的口径保持一致：`${kind}:${id}`，重复出现时加
 * `~n` 后缀，保证跳转锚点和转录区里渲染的消息 id 对得上。
 */
export function buildConversationFiles(blocks: readonly ChatBlock[]): ConversationOutlineItem[] {
    const seen = new Map<string, number>()
    const files: ConversationOutlineItem[] = []

    for (const block of blocks) {
        const base = `${block.kind}:${block.id}`
        const occurrence = seen.get(base) ?? 0
        seen.set(base, occurrence + 1)
        if (block.kind !== 'generated-image') continue

        const targetMessageId = occurrence === 0 ? base : `${base}~${occurrence}`
        files.push({
            id: `outline:file:${block.id}`,
            targetMessageId,
            kind: 'file',
            label: block.fileName,
            createdAt: block.createdAt,
            fileExt: outlineFileExtension(block.fileName)
        })
    }

    return files
}

/** 本地时区的日期键，日历和分组共用一套口径。 */
export function outlineDayKey(createdAt: number): string {
    const date = new Date(createdAt)
    const month = String(date.getMonth() + 1).padStart(2, '0')
    const day = String(date.getDate()).padStart(2, '0')
    return `${date.getFullYear()}-${month}-${day}`
}

/** 某个月（0 基月份）的日历格子；null = 前后补白。周日开头。 */
export function buildOutlineMonthCells(year: number, month: number): Array<{ day: number | null; key: string | null }> {
    const firstWeekday = new Date(year, month, 1).getDay()
    const daysInMonth = new Date(year, month + 1, 0).getDate()
    const cells: Array<{ day: number | null; key: string | null }> = []
    for (let i = 0; i < firstWeekday; i += 1) {
        cells.push({ day: null, key: null })
    }
    for (let day = 1; day <= daysInMonth; day += 1) {
        cells.push({
            day,
            key: `${year}-${String(month + 1).padStart(2, '0')}-${String(day).padStart(2, '0')}`
        })
    }
    while (cells.length % 7 !== 0) {
        cells.push({ day: null, key: null })
    }
    return cells
}

/**
 * 按天分组的用户消息（最近的一天在前），日历与「按日期」列表共用。
 * 同一天内保持原始先后顺序，取第一条作为跳转目标。
 */
export function groupOutlineItemsByDay(
    items: readonly ConversationOutlineItem[]
): Array<{ key: string; items: ConversationOutlineItem[] }> {
    const groups = new Map<string, ConversationOutlineItem[]>()
    for (const item of items) {
        const key = outlineDayKey(item.createdAt)
        const existing = groups.get(key)
        if (existing) {
            existing.push(item)
        } else {
            groups.set(key, [item])
        }
    }
    return Array.from(groups.entries())
        .sort((a, b) => (a[0] < b[0] ? 1 : -1))
        .map(([key, dayItems]) => ({ key, items: dayItems }))
}

/**
 * Find a case-insensitive, whitespace-normalized query within one rendered
 * message part. The returned range can cross Markdown text nodes, so callers
 * can scroll to the actual matching phrase instead of centering a long card.
 */
export function findConversationMessageTextRange(anchor: HTMLElement, query: string): Range | null {
    const normalizedQuery = query.trim().replace(/\s+/g, ' ').toLocaleLowerCase()
    if (!normalizedQuery) return null

    const walker = document.createTreeWalker(anchor, NodeFilter.SHOW_TEXT)
    const positions: Array<{ node: Text; offset: number }> = []
    let normalizedText = ''
    let current: Node | null
    while ((current = walker.nextNode())) {
        const node = current as Text
        for (let offset = 0; offset < node.data.length; offset += 1) {
            const character = node.data[offset]!
            if (/\s/.test(character)) {
                if (normalizedText.endsWith(' ')) continue
                normalizedText += ' '
                positions.push({ node, offset })
            } else {
                const normalizedCharacter = character.toLocaleLowerCase()
                normalizedText += normalizedCharacter
                for (let normalizedOffset = 0; normalizedOffset < normalizedCharacter.length; normalizedOffset += 1) {
                    positions.push({ node, offset })
                }
            }
        }
    }

    const matchAt = normalizedText.indexOf(normalizedQuery)
    if (matchAt < 0) return null
    const start = positions[matchAt]
    const end = positions[matchAt + normalizedQuery.length - 1]
    if (!start || !end) return null

    const range = document.createRange()
    range.setStart(start.node, start.offset)
    range.setEnd(end.node, end.offset + 1)
    return range
}

/**
 * Resolve an anchor for either a rendered assistant-ui message id or a raw
 * HAPI message id. Assistant blocks append their source id after the block
 * kind (for example, `agent-text:<message-id>:0`), so a raw search result
 * does not always have the exact DOM id returned by getConversationMessageAnchorId.
 */
function getConversationMessageCandidates(messageId: string): HTMLElement[] {
    const candidates: HTMLElement[] = []
    const seen = new Set<HTMLElement>()
    const add = (element: HTMLElement | null) => {
        if (!element || seen.has(element)) return
        seen.add(element)
        candidates.push(element)
    }

    for (const element of document.querySelectorAll<HTMLElement>('[data-hapi-source-message-id]')) {
        if (element.getAttribute('data-hapi-source-message-id') === messageId) add(element)
    }

    // Per-part ids before the group-wide marker below: a block that kept both
    // its live and terminal rows only exposes the first as
    // data-hapi-source-message-id, and falling through to the group marker
    // would match the first occurrence anywhere in the joined reply.
    for (const element of document.querySelectorAll<HTMLElement>('[data-hapi-source-part-message-ids]')) {
        const partIds = element.getAttribute('data-hapi-source-part-message-ids')?.split(/\s+/) ?? []
        if (partIds.includes(messageId)) add(element)
    }

    add(document.getElementById(getConversationMessageAnchorId(messageId)))

    for (const element of document.querySelectorAll<HTMLElement>('[data-hapi-source-message-ids]')) {
        const sourceIds = element.getAttribute('data-hapi-source-message-ids')?.split(/\s+/) ?? []
        if (sourceIds.includes(messageId)) add(element)
    }

    const sourceMarker = `:${messageId}`
    for (const element of document.querySelectorAll<HTMLElement>('[id]')) {
        const candidate = element.id
        if (
            candidate.startsWith('hapi-message-')
            && (
                candidate.endsWith(sourceMarker)
                || candidate.includes(`${sourceMarker}:`)
            )
        ) {
            add(element)
        }
    }

    return candidates
}

export function findConversationMessageAnchor(messageId: string, query?: string): HTMLElement | null {
    const candidates = getConversationMessageCandidates(messageId)
    if (query) {
        const matching = candidates.find((element) => findConversationMessageTextRange(element, query) !== null)
        if (matching) return matching
    }
    return candidates[0] ?? null
}
