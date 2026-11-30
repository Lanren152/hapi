import { describe, expect, it } from 'vitest'
import { parseOrchestratorNotice } from './orchestratorNotice'

describe('parseOrchestratorNotice', () => {
    it('parses a completed child notice and its summary preview', () => {
        const firstLine = '[子会话完成] 「内容日报」(child-123) 完成了一轮工作。'
        const notice = parseOrchestratorNotice([
            firstLine,
            '摘要：已完成 4 份资料整理。',
            '用 inspect_peer / ping_peer 继续调度。'
        ].join('\n'))

        expect(notice).toEqual({
            kind: 'complete',
            childName: '内容日报',
            childId: 'child-123',
            firstLine,
            summaryPreview: '已完成 4 份资料整理。',
            actionable: false
        })
    })

    it('parses a waiting-approval notice as actionable', () => {
        const firstLine = '[子会话等待授权] 「终端任务」(child-456) 正在等你决定：Bash。'
        const notice = parseOrchestratorNotice([
            firstLine,
            'requestId：request-1。请在子会话里批准/拒绝，或把决定告诉用户。',
            '用 inspect_peer 查看上下文。'
        ].join('\n'))

        expect(notice).toEqual({
            kind: 'waiting-approval',
            childName: '终端任务',
            childId: 'child-456',
            firstLine,
            summaryPreview: null,
            actionable: true
        })
    })

    it('parses an ended child notice', () => {
        const firstLine = '[子会话结束] 「采集任务」(child-789) 已退出（用户停止）。'
        const notice = parseOrchestratorNotice([
            firstLine,
            '用 list_peers / inspect_peer 确认状态后继续调度。'
        ].join('\n'))

        expect(notice).toEqual({
            kind: 'ended',
            childName: '采集任务',
            childId: 'child-789',
            firstLine,
            summaryPreview: null,
            actionable: false
        })
    })

    it('treats an empty summary as no preview', () => {
        const notice = parseOrchestratorNotice([
            '[子会话完成] 「空输出」(child-empty) 完成了一轮工作。',
            '摘要：',
            '用 inspect_peer / ping_peer 继续调度。'
        ].join('\n'))

        expect(notice.kind).toBe('complete')
        expect(notice.summaryPreview).toBeNull()
    })

    it('keeps unknown text intact and actionable', () => {
        const notice = parseOrchestratorNotice('普通消息，不是子会话通知。')

        expect(notice).toEqual({
            kind: 'unknown',
            childName: null,
            childId: null,
            firstLine: '普通消息，不是子会话通知。',
            summaryPreview: null,
            actionable: true
        })
    })
})
