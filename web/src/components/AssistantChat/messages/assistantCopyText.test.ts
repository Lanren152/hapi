import { describe, expect, it } from 'vitest'
import type { ThreadAssistantMessagePart } from '@assistant-ui/react'
import { getAssistantCopyText } from '@/components/AssistantChat/messages/assistantCopyText'

describe('getAssistantCopyText', () => {
    it('joins assistant text parts and ignores non-text parts', () => {
        const parts = [
            { type: 'text', text: 'First paragraph.' },
            { type: 'reasoning', text: 'Hidden chain of thought' },
            { type: 'tool-call', toolCallId: 'tool-1', toolName: 'search', args: {}, argsText: '{}' },
            { type: 'text', text: 'Second paragraph.' }
        ] satisfies ThreadAssistantMessagePart[]

        expect(getAssistantCopyText(parts)).toBe('First paragraph.\n\nSecond paragraph.')
    })

    it('returns empty string when no assistant text exists', () => {
        const parts = [
            { type: 'reasoning', text: 'Thinking' },
            { type: 'tool-call', toolCallId: 'tool-1', toolName: 'search', args: {}, argsText: '{}' }
        ] satisfies ThreadAssistantMessagePart[]

        expect(getAssistantCopyText(parts)).toBe('')
    })

    it('replaces valid hapi-block fences with a readable summary', () => {
        const block = '{"v":1,"type":"metric","title":"营业收入","value":"12.8 亿","delta":"+18.6%"}'
        const parts = [
            { type: 'text', text: `营收数据如下。\n\n\`\`\`hapi-block\n${block}\n\`\`\`` }
        ] satisfies ThreadAssistantMessagePart[]

        expect(getAssistantCopyText(parts)).toBe('营收数据如下。\n\n营业收入 · 12.8 亿 · +18.6%')
        expect(getAssistantCopyText(parts)).not.toContain('"v":1')
    })

    it('keeps unknown hapi-block fences as raw Markdown for copy', () => {
        const text = '```hapi-block\n{"v":1,"type":"chart"}\n```'
        const parts = [{ type: 'text', text }] satisfies ThreadAssistantMessagePart[]

        expect(getAssistantCopyText(parts)).toBe(text)
    })

    it('does not copy markdown images or gallery image details', () => {
        const gallery =
            '{"v":1,"type":"gallery","title":"现场照片","items":[{"url":"https://example.com/a.jpg","alt":"东侧入口","caption":"东侧入口，上午 9 点。"}]}'
        const parts = [
            {
                type: 'text',
                text: `先看这张图：\n\n![截图](https://example.com/shot.png)\n\n\`\`\`hapi-block\n${gallery}\n\`\`\`\n\n结论在这里。`
            }
        ] satisfies ThreadAssistantMessagePart[]

        const copy = getAssistantCopyText(parts)
        expect(copy).toBe('先看这张图：\n\n结论在这里。')
        expect(copy).not.toContain('https://')
        expect(copy).not.toContain('东侧入口')
        expect(copy).not.toContain('hapi-block')
    })

    it('strips trailing AGENT_NOTIFY_SUMMARY when stripNotifySummary is on', () => {
        const parts = [
            {
                type: 'text',
                text: 'Did the work.\n\nAGENT_NOTIFY_SUMMARY {"summary":"Done","status":"done"}'
            }
        ] satisfies ThreadAssistantMessagePart[]

        expect(getAssistantCopyText(parts, { stripNotifySummary: true })).toBe('Did the work.')
        expect(getAssistantCopyText(parts)).toContain('AGENT_NOTIFY_SUMMARY')
    })
})
