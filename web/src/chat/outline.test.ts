import { describe, expect, it } from 'vitest'
import type { AgentEvent, ChatBlock } from '@/chat/types'
import {
    buildConversationFiles,
    buildConversationOutline,
    buildOutlineMonthCells,
    groupOutlineItemsByDay,
    outlineDayKey,
    outlineFileExtension,
    truncateOutlineLabel
} from '@/chat/outline'

function userBlock(
    id: string,
    text: string,
    createdAt: number,
    overrides: Partial<Extract<ChatBlock, { kind: 'user-text' }>> = {}
): ChatBlock {
    return {
        kind: 'user-text',
        id,
        localId: null,
        createdAt,
        text,
        ...overrides
    }
}

function eventBlock(id: string, event: AgentEvent, createdAt: number): ChatBlock {
    return {
        kind: 'agent-event',
        id,
        createdAt,
        event,
    }
}

describe('conversation outline', () => {
    it('creates outline items from user messages', () => {
        expect(buildConversationOutline([
            userBlock('m1', 'Implement the outline panel', 1000),
        ])).toEqual([
            {
                id: 'outline:user-text:m1',
                targetMessageId: 'user-text:m1',
                kind: 'user',
                label: 'Implement the outline panel',
                createdAt: 1000
            }
        ])
    })

    it('ignores title and summary events', () => {
        const items = buildConversationOutline([
            eventBlock('e1', { type: 'title-changed', title: 'Add conversation outline' }, 1000),
            eventBlock('e2', { type: 'message', message: 'Context compacted into a summary.' }, 2000),
            eventBlock('e3', { type: 'ready' }, 3000),
        ])

        expect(items).toEqual([])
    })

    it('handles empty and long labels', () => {
        expect(buildConversationOutline([
            userBlock('empty', ' \n\t ', 1000),
        ])[0]?.label).toBe('Empty message')

        expect(truncateOutlineLabel('a '.repeat(80), 20)).toBe('a a a a a a a a a...')
    })

    it('filters queued user messages that are not yet locatable in the thread', () => {
        const items = buildConversationOutline([
            userBlock('queued', 'Queued prompt', 1000, { status: 'queued', invokedAt: null }),
            userBlock('sent', 'Visible prompt', 2000, { status: 'sent', invokedAt: 2500 }),
        ])

        expect(items.map((item) => item.id)).toEqual([
            'outline:user-text:sent'
        ])
    })

    it('keeps block order stable', () => {
        const items = buildConversationOutline([
            userBlock('first', 'First', 1000),
            eventBlock('summary', { type: 'message', message: 'Summary' }, 900),
            userBlock('second', 'Second', 1100),
        ])

        expect(items.map((item) => item.id)).toEqual([
            'outline:user-text:first',
            'outline:user-text:second'
        ])
    })
})

function generatedFileBlock(id: string, fileName: string, createdAt: number): ChatBlock {
    return {
        kind: 'generated-image',
        id,
        localId: null,
        createdAt,
        imageId: `image-${id}`,
        fileName,
        mimeType: 'application/pdf'
    } as ChatBlock
}

describe('conversation files index', () => {
    it('indexes generated files with the same thread ids the transcript uses', () => {
        const files = buildConversationFiles([
            userBlock('m1', 'Please send the report', 1000),
            generatedFileBlock('f1', 'report.pdf', 2000)
        ])

        expect(files).toEqual([{
            id: 'outline:file:f1',
            targetMessageId: 'generated-image:f1',
            kind: 'file',
            label: 'report.pdf',
            createdAt: 2000,
            fileExt: 'PDF'
        }])
    })

    it('adds occurrence suffixes for duplicate block ids', () => {
        const files = buildConversationFiles([
            generatedFileBlock('f1', 'report.pdf', 1000),
            generatedFileBlock('f1', 'report.pdf', 2000)
        ])

        expect(files.map((file) => file.targetMessageId)).toEqual([
            'generated-image:f1',
            'generated-image:f1~1'
        ])
    })

    it('derives short uppercase extensions and falls back to FILE', () => {
        expect(outlineFileExtension('报告.PDF')).toBe('PDF')
        expect(outlineFileExtension('archive.tar.gz')).toBe('GZ')
        expect(outlineFileExtension('no-extension')).toBe('FILE')
    })
})

describe('outline calendar helpers', () => {
    it('builds a Sunday-first month grid padded to full weeks', () => {
        const cells = buildOutlineMonthCells(2026, 9) // 2026-10

        expect(cells).toHaveLength(35)
        expect(cells.slice(0, 4)).toEqual([
            { day: null, key: null },
            { day: null, key: null },
            { day: null, key: null },
            { day: null, key: null }
        ])
        expect(cells[4]).toEqual({ day: 1, key: '2026-10-01' })
        // 4 个前导补白 + 31 天正好 5 行，最后一个是 10 月 31 日。
        expect(cells[cells.length - 1]).toEqual({ day: 31, key: '2026-10-31' })
    })

    it('groups user items by local day with the newest day first', () => {
        const day1 = new Date(2026, 9, 1, 9, 0).getTime()
        const day2 = new Date(2026, 9, 2, 9, 0).getTime()
        const groups = groupOutlineItemsByDay([
            { id: 'a', targetMessageId: 'user-text:a', kind: 'user', label: 'a', createdAt: day1 },
            { id: 'b', targetMessageId: 'user-text:b', kind: 'user', label: 'b', createdAt: day2 }
        ])

        expect(groups.map((group) => group.key)).toEqual(['2026-10-02', '2026-10-01'])
        expect(groups[0].items.map((item) => item.id)).toEqual(['b'])
    })

    it('formats day keys in local time', () => {
        expect(outlineDayKey(new Date(2026, 0, 5, 23, 59).getTime())).toBe('2026-01-05')
    })
})
