import { describe, expect, it } from 'bun:test'
import type { Session } from '@hapi/protocol/types'
import {
    buildChildNotification,
    buildChildNotificationText,
    childSessionLabel,
    extractLastAssistantText,
    pendingRequestsOf
} from './orchestration'

function childSession(overrides: {
    id?: string
    name?: string | null
    path?: string
    parentSessionId?: string | null
    requests?: Record<string, { tool: string }>
} = {}): Pick<Session, 'id' | 'metadata' | 'agentState'> {
    return {
        id: overrides.id ?? 'child-1234',
        metadata: {
            path: overrides.path ?? '/work/child',
            host: 'localhost',
            ...(overrides.name === null ? {} : { name: overrides.name ?? '子任务' }),
            ...(overrides.parentSessionId === null ? {} : { parentSessionId: overrides.parentSessionId ?? 'parent-1' })
        },
        agentState: overrides.requests ? { requests: overrides.requests } : null
    } as unknown as Pick<Session, 'id' | 'metadata' | 'agentState'>
}

describe('childSessionLabel', () => {
    it('prefers the stored name, then the directory basename, then the id prefix', () => {
        expect(childSessionLabel(childSession() as Session)).toBe('子任务')
        expect(childSessionLabel(childSession({ name: null, path: 'C:\\work\\api-service' }) as Session)).toBe('api-service')
        expect(childSessionLabel(childSession({ name: null, path: '/', id: 'abcdef123456' }) as Session)).toBe('abcdef12')
    })
})

describe('pendingRequestsOf', () => {
    it('collects tool names and request ids', () => {
        expect(pendingRequestsOf(childSession({
            requests: {
                'req-1': { tool: 'Bash' },
                'req-2': { tool: 'AskUserQuestion' }
            }
        }))).toEqual({ tools: ['Bash', 'AskUserQuestion'], requestIds: ['req-1', 'req-2'] })
    })

    it('is empty without pending requests', () => {
        expect(pendingRequestsOf(childSession())).toEqual({ tools: [], requestIds: [] })
    })
})

describe('extractLastAssistantText', () => {
    const claudeText = (text: string) => ({
        type: 'output',
        data: { type: 'assistant', message: { content: [{ type: 'text', text }] } }
    })

    it('takes the newest agent text and collapses whitespace', () => {
        const messages = [
            { content: { role: 'agent', content: claudeText('old') } },
            { content: { role: 'user', content: { type: 'text', text: 'question' } } },
            { content: { role: 'agent', content: claudeText('  new\n\tresult  ') } }
        ]
        expect(extractLastAssistantText(messages)).toBe('new result')
    })

    it('reads codex message payloads', () => {
        const messages = [
            { content: { role: 'agent', content: { type: 'codex', data: { type: 'message', message: 'codex reply' } } } }
        ]
        expect(extractLastAssistantText(messages)).toBe('codex reply')
    })

    it('truncates long text and ignores non-text payloads', () => {
        const long = 'x'.repeat(700)
        const toolOnly = { type: 'output', data: { type: 'assistant', message: { content: [{ type: 'tool_use', name: 'Bash' }] } } }
        expect(extractLastAssistantText([
            { content: { role: 'agent', content: toolOnly } },
            { content: { role: 'agent', content: claudeText(long) } }
        ], 10)).toBe('xxxxxxxxxx…')
        expect(extractLastAssistantText([{ content: { role: 'agent', content: toolOnly } }])).toBeNull()
    })

    it('shows a card label instead of the openui program', () => {
        const program = [
            '```openui',
            '$agents = ["Claude", "Codex"]',
            'cmp = Compare($agents, [["Token", "41M", "12M"]])',
            'root = Panel([cmp], "Agent 对比")',
            '```'
        ].join('\n')
        const messages = [
            { content: { role: 'agent', content: claudeText(`报告如下。\n\n${program}`) } }
        ]
        expect(extractLastAssistantText(messages)).toBe('报告如下。 卡片「Agent 对比」')
    })
})

describe('buildChildNotificationText', () => {
    it('renders a turn-complete notice with the summary', () => {
        const text = buildChildNotificationText({
            kind: 'turn-complete',
            childId: 'child-1',
            childName: '研究员',
            summary: '接口改完了'
        })
        expect(text).toContain('[子会话完成]')
        expect(text).toContain('「研究员」(child-1)')
        expect(text).toContain('摘要：接口改完了')
        expect(text).toContain('inspect_peer')
    })

    it('renders a waiting-approval notice with tool names and request ids', () => {
        const text = buildChildNotificationText({
            kind: 'waiting-approval',
            childId: 'child-1',
            childName: '研究员',
            tools: ['Bash'],
            requestIds: ['req-9']
        })
        expect(text).toContain('[子会话等待授权]')
        expect(text).toContain('Bash')
        expect(text).toContain('req-9')
    })

    it('renders an ended notice with the reason', () => {
        const text = buildChildNotificationText({
            kind: 'ended',
            childId: 'child-1',
            childName: '研究员',
            endReason: 'process exited'
        })
        expect(text).toContain('[子会话结束]')
        expect(text).toContain('process exited')
    })
})

describe('buildChildNotification', () => {
    it('targets the direct parent', () => {
        expect(buildChildNotification({
            child: childSession({ parentSessionId: 'parent-9' }),
            kind: 'turn-complete',
            summary: 'done'
        })).toEqual({
            parentSessionId: 'parent-9',
            text: expect.stringContaining('[子会话完成]')
        })
    })

    it('returns null for root sessions and self-parenting', () => {
        expect(buildChildNotification({ child: childSession({ parentSessionId: null }), kind: 'turn-complete' })).toBeNull()
        expect(buildChildNotification({ child: childSession({ id: 'same', parentSessionId: 'same' }), kind: 'turn-complete' })).toBeNull()
    })
})
