import { describe, expect, it } from 'vitest'
import { countProcessParts, processFoldGroupBy } from './process-fold'

describe('processFoldGroupBy', () => {
    it('routes reasoning and tool calls into the shared process group path', () => {
        expect(processFoldGroupBy({ type: 'reasoning' })).toEqual(['group-process'])
        expect(processFoldGroupBy({ type: 'tool-call' })).toEqual(['group-process'])
    })

    it('leaves all other part types ungrouped', () => {
        expect(processFoldGroupBy({ type: 'text' })).toBeNull()
        expect(processFoldGroupBy({ type: 'data' })).toBeNull()
        expect(processFoldGroupBy({ type: 'image' })).toBeNull()
    })

    it('never folds tool calls that require a user decision (pending permission)', () => {
        // 2026-10-10 曹大人实机反馈：待批准的权限卡被折进「过程」= 操作被藏了。
        const pending = {
            kind: 'tool-call',
            tool: { name: 'Bash', permission: { status: 'pending' } }
        }
        expect(processFoldGroupBy({ type: 'tool-call', artifact: pending })).toBeNull()

        const approved = {
            kind: 'tool-call',
            tool: { name: 'Bash', permission: { status: 'approved' } }
        }
        expect(processFoldGroupBy({ type: 'tool-call', artifact: approved })).toEqual(['group-process'])
    })

    it('never folds interactive question tools or subagent/plan tools', () => {
        const ask = { kind: 'tool-call', tool: { name: 'AskUserQuestion' } }
        expect(processFoldGroupBy({ type: 'tool-call', artifact: ask })).toBeNull()
    })

    it('folds already-grouped tool-group artifacts', () => {
        const group = { kind: 'tool-group', tools: [] }
        expect(processFoldGroupBy({ type: 'tool-call', artifact: group })).toEqual(['group-process'])
    })

    it('never folds generated media files (artifact is a GeneratedImageBlock, not a tool call)', () => {
        // 回归：agent 发来的文件也走 tool-call part，但 artifact 没有 tool 字段；
        // 曾在这里读 block.tool.name 崩掉整个会话页（2026-10-31 实测）。
        const media = { kind: 'generated-image', id: 'f1', fileName: 'report.pdf', mimeType: 'application/pdf' }
        expect(processFoldGroupBy({ type: 'tool-call', artifact: media })).toBeNull()
    })

    it('never folds tool-call artifacts without a tool payload', () => {
        expect(processFoldGroupBy({ type: 'tool-call', artifact: { kind: 'tool-call' } })).toBeNull()
        expect(processFoldGroupBy({ type: 'tool-call', artifact: { kind: 'tool-call', tool: null } })).toBeNull()
    })
})

describe('countProcessParts', () => {
    it('counts reasoning parts and plain tool calls within the indices', () => {
        const parts = [
            { type: 'reasoning' },
            { type: 'tool-call' },
            { type: 'tool-call' },
            { type: 'text' }
        ]
        expect(countProcessParts(parts, [0, 1, 2])).toEqual({ thinking: 1, tools: 2 })
    })

    it('expands a tool-group artifact to its inner tool count (matches the Android fold)', () => {
        const parts = [
            { type: 'tool-call', artifact: { kind: 'tool-group', tools: [{}, {}, {}] } },
            { type: 'reasoning' }
        ]
        expect(countProcessParts(parts, [0, 1])).toEqual({ thinking: 1, tools: 3 })
    })

    it('ignores missing indices and non-process parts', () => {
        const parts = [{ type: 'text' }, { type: 'reasoning' }]
        expect(countProcessParts(parts, [0, 5])).toEqual({ thinking: 0, tools: 0 })
    })
})
