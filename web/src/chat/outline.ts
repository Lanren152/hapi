import type { ChatBlock, UserTextBlock } from '@/chat/types'

export type ConversationOutlineItem = {
    id: string
    targetMessageId: string
    kind: 'user' | 'file'
    label: string
    createdAt: number
    /** 仅文件项：用于类型角标（扩展名派生的短标签）。 */
    fileExt?: string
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
