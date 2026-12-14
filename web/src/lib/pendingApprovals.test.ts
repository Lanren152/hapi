import { describe, expect, it } from 'vitest'
import { pendingApprovalsFromAgentState } from './pendingApprovals'

describe('pendingApprovalsFromAgentState', () => {
    it('returns an empty list without requests', () => {
        expect(pendingApprovalsFromAgentState(null)).toEqual([])
        expect(pendingApprovalsFromAgentState(undefined)).toEqual([])
        expect(pendingApprovalsFromAgentState({})).toEqual([])
    })

    it('projects requests oldest first with a preview from the argument summary keys', () => {
        const items = pendingApprovalsFromAgentState({
            requests: {
                later: {
                    tool: 'Bash',
                    arguments: { command: 'npm test' },
                    createdAt: 20
                },
                earlier: {
                    tool: 'Read',
                    arguments: { path: '/tmp/a.txt' },
                    createdAt: 10
                },
                bare: {
                    tool: 'MCP',
                    arguments: {},
                    createdAt: null
                }
            }
        })

        expect(items).toEqual([
            { id: 'bare', tool: 'MCP', preview: null, createdAt: null },
            { id: 'earlier', tool: 'Read', preview: '/tmp/a.txt', createdAt: 10 },
            { id: 'later', tool: 'Bash', preview: 'npm test', createdAt: 20 }
        ])
    })
})
