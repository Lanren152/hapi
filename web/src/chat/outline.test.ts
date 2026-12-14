import { describe, expect, it } from 'vitest'
import type { AgentEvent, ChatBlock } from '@/chat/types'
import {
    buildConversationFiles,
    buildConversationOutline,
    buildConversationSearchHits,
    buildOutlineMonthCells,
    findConversationMessageAnchor,
    findConversationMessageTextRange,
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

    it('finds rendered block anchors for raw HAPI message ids', () => {
        const direct = document.createElement('div')
        direct.id = 'hapi-message-user-text:direct'
        const rendered = document.createElement('div')
        rendered.id = 'hapi-message-agent-text:raw-message:0'
        const joined = document.createElement('div')
        joined.id = 'hapi-message-tool-call:tool-1'
        joined.setAttribute('data-hapi-source-message-ids', 'tool-source raw-message-2')
        const fragment = document.createElement('div')
        fragment.setAttribute('data-hapi-source-message-id', 'raw-message-3')
        joined.append(fragment)
        document.body.append(direct, rendered, joined)

        expect(findConversationMessageAnchor('direct')).toBe(direct)
        expect(findConversationMessageAnchor('raw-message')).toBe(rendered)
        expect(findConversationMessageAnchor('raw-message-2')).toBe(joined)
        expect(findConversationMessageAnchor('raw-message-3')).toBe(fragment)

        direct.remove()
        rendered.remove()
        joined.remove()
    })

    it('anchors a terminal-row hit to its own part when two streams share a phrase', () => {
        // Each stream kept a live and a terminal row, so the part exposes the
        // live id singly but carries both. A hit on the later stream's
        // terminal row must land on that part, not on the group marker (which
        // would select the first occurrence in the whole reply).
        const group = document.createElement('div')
        group.setAttribute('data-hapi-source-message-ids', 'live-1 terminal-1 live-2 terminal-2')

        const firstPart = document.createElement('div')
        firstPart.setAttribute('data-hapi-source-message-id', 'live-1')
        firstPart.setAttribute('data-hapi-source-part-message-ids', 'live-1 terminal-1')
        firstPart.textContent = 'The shared phrase appears here first'

        const secondPart = document.createElement('div')
        secondPart.setAttribute('data-hapi-source-message-id', 'live-2')
        secondPart.setAttribute('data-hapi-source-part-message-ids', 'live-2 terminal-2')
        secondPart.textContent = 'The shared phrase appears here again'

        group.append(firstPart, secondPart)
        document.body.append(group)

        expect(findConversationMessageAnchor('terminal-2')).toBe(secondPart)
        expect(findConversationMessageAnchor('terminal-2', 'shared phrase')).toBe(secondPart)
        expect(findConversationMessageAnchor('terminal-1', 'shared phrase')).toBe(firstPart)
        // Group-wide ids still resolve for callers with no per-part marker.
        expect(findConversationMessageAnchor('live-1')).toBe(firstPart)

        group.remove()
    })

    it('selects the rendered block containing the search query when a message is split', () => {
        const first = document.createElement('div')
        first.setAttribute('data-hapi-source-message-id', 'raw-message')
        first.textContent = 'Earlier block'
        const second = document.createElement('div')
        second.setAttribute('data-hapi-source-message-id', 'raw-message')
        second.textContent = 'The matching phrase is here'
        document.body.append(first, second)

        expect(findConversationMessageAnchor('raw-message')).toBe(first)
        expect(findConversationMessageAnchor('raw-message', 'matching phrase')).toBe(second)

        first.remove()
        second.remove()
    })

    it('finds a normalized search phrase across rendered text nodes', () => {
        const anchor = document.createElement('div')
        anchor.append('KV ', document.createElement('strong'))
        anchor.querySelector('strong')!.textContent = 'Cache'
        anchor.append(' is reusable')
        document.body.append(anchor)

        const range = findConversationMessageTextRange(anchor, '  kv   cache ')

        expect(range).not.toBeNull()
        expect(range!.toString()).toBe('KV Cache')
        anchor.remove()
    })

    it('keeps highlights aligned after whitespace collapse and case folding', () => {
        const anchor = document.createElement('div')
        anchor.textContent = 'Use   İSTANBUL'
        document.body.append(anchor)

        const range = findConversationMessageTextRange(anchor, 'use i\u0307stanbul')

        expect(range).not.toBeNull()
        expect(range!.toString()).toBe('Use   İSTANBUL')
        anchor.remove()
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

describe('conversation search hits', () => {
    it('finds user and agent prose case-insensitively with an excerpt', () => {
        const blocks: ChatBlock[] = [
            userBlock('u1', 'Please fix the Cache bug', 1000),
            {
                kind: 'agent-text',
                id: 'a1:0',
                localId: null,
                createdAt: 2000,
                text: 'Checking the cache layer now.'
            }
        ]
        expect(buildConversationSearchHits(blocks, 'CACHE')).toEqual([
            {
                id: 'search:user-text:u1',
                targetMessageId: 'user-text:u1',
                isUser: true,
                excerpt: 'Please fix the Cache bug',
                createdAt: 1000
            },
            {
                id: 'search:agent-text:a1:0',
                targetMessageId: 'agent-text:a1:0',
                isUser: false,
                excerpt: 'Checking the cache layer now.',
                createdAt: 2000
            }
        ])
    })

    it('trims long text around the match and skips empty queries', () => {
        const long = `${'a'.repeat(100)} needle ${'b'.repeat(100)}`
        const hits = buildConversationSearchHits([userBlock('u1', long, 1000)], 'needle')
        const excerpt = hits[0]?.excerpt ?? ''
        expect(excerpt.startsWith('…aaaa')).toBe(true)
        expect(excerpt.endsWith('bbb…')).toBe(true)
        expect(excerpt).toContain(' needle ')
        expect(buildConversationSearchHits([userBlock('u1', long, 1000)], '   ')).toEqual([])
    })
})
