/**
 * Child-session notifications for session-spawned-session orchestration
 * (2026-11-05, MCP `spawn_session`).
 *
 * A session that spawned another session (`metadata.parentSessionId`) is the
 * supervisor: it should not have to poll. When a child ends a turn, ends up
 * waiting on a permission/input request, or exits, the hub posts one ordinary
 * user message into the parent thread (`sentFrom: 'orchestrator'`). The parent
 * agent wakes up, reads the notice, and keeps dispatching.
 *
 * Only the direct parent is notified; multi-level trees report step by step.
 */

import { extractAssistantPlainText, isObject, type AgentStateRequest } from '@hapi/protocol'
import { plainPreviewText } from '@hapi/protocol/preview'
import type { Session } from '@hapi/protocol/types'

const MAX_SUMMARY_CHARS = 600
const MAX_NAME_CHARS = 80

export type ChildNotificationKind = 'turn-complete' | 'waiting-approval' | 'ended'

export type ChildNotification = {
    parentSessionId: string
    text: string
}

/** Human-facing label: stored name, else directory basename, else short id. */
export function childSessionLabel(session: Pick<Session, 'id' | 'metadata'>): string {
    const name = session.metadata?.name?.trim()
    if (name) return clampOneLine(name, MAX_NAME_CHARS)
    const path = session.metadata?.path?.trim()
    if (path) {
        const base = path.split(/[\\/]/).filter(Boolean).pop()
        if (base) return clampOneLine(base, MAX_NAME_CHARS)
    }
    return session.id.slice(0, 8)
}

function clampOneLine(text: string, limit: number): string {
    const oneLine = text.replace(/\s+/g, ' ').trim()
    return oneLine.length > limit ? `${oneLine.slice(0, limit - 1)}…` : oneLine
}

/** Pending permission/input requests as `tool` names plus their request ids. */
export function pendingRequestsOf(session: Pick<Session, 'agentState'>): {
    tools: string[]
    requestIds: string[]
} {
    const requests = session.agentState?.requests
    if (!requests || typeof requests !== 'object') return { tools: [], requestIds: [] }
    const entries = Object.entries(requests) as Array<[string, AgentStateRequest | undefined]>
    const tools = entries
        .map(([, request]) => (request && typeof request.tool === 'string' ? request.tool : null))
        .filter((tool): tool is string => Boolean(tool))
    return { tools, requestIds: entries.map(([requestId]) => requestId) }
}

/**
 * Last assistant text from hub message rows, whitespace-collapsed and capped.
 * Mirrors inspect_peer's extraction so the parent sees the same summary it
 * would get by inspecting the child. Structured fences collapse to a label:
 * a parent reading a handoff wants "卡片「Agent 对比」", not the program.
 */
export function extractLastAssistantText(
    messages: readonly { content: unknown }[],
    limit: number = MAX_SUMMARY_CHARS
): string | null {
    for (let index = messages.length - 1; index >= 0; index -= 1) {
        const content = messages[index]?.content
        if (!isObject(content)) continue
        if (content.role !== 'agent' && content.role !== 'assistant') continue
        const text = extractAssistantPlainText(content.content)
        if (!text) continue
        const trimmed = plainPreviewText(text).replace(/\s+/g, ' ').trim()
        if (!trimmed) continue
        return trimmed.length > limit ? `${trimmed.slice(0, limit)}…` : trimmed
    }
    return null
}

export function buildChildNotificationText(params: {
    kind: ChildNotificationKind
    childId: string
    childName: string
    summary?: string | null
    tools?: readonly string[]
    requestIds?: readonly string[]
    endReason?: string | null
}): string {
    const head = `「${params.childName}」(${params.childId})`
    switch (params.kind) {
        case 'waiting-approval': {
            const tools = params.tools?.length ? params.tools.join(', ') : '未知工具'
            const ids = params.requestIds?.length ? params.requestIds.join(', ') : '未知'
            return [
                `[子会话等待授权] ${head} 正在等你决定：${tools}。`,
                `requestId：${ids}。请在子会话里批准/拒绝，或把决定告诉用户。`,
                '用 inspect_peer 查看上下文。'
            ].join('\n')
        }
        case 'ended': {
            const reason = params.endReason?.trim() || '未知原因'
            return [
                `[子会话结束] ${head} 已退出（${reason}）。`,
                '用 list_peers / inspect_peer 确认状态后继续调度。'
            ].join('\n')
        }
        case 'turn-complete':
        default: {
            const summary = params.summary?.trim() || '（本轮没有文本输出）'
            return [
                `[子会话完成] ${head} 完成了一轮工作。`,
                `摘要：${summary}`,
                '用 inspect_peer / ping_peer 继续调度。'
            ].join('\n')
        }
    }
}

/**
 * Build the notice to deliver to the parent, or null when there is nothing to
 * send (no parent, self-parent, parent row gone).
 */
export function buildChildNotification(params: {
    child: Pick<Session, 'id' | 'metadata' | 'agentState'>
    kind: ChildNotificationKind
    summary?: string | null
    endReason?: string | null
}): ChildNotification | null {
    const parentSessionId = params.child.metadata?.parentSessionId
    if (!parentSessionId || parentSessionId === params.child.id) return null

    const { tools, requestIds } = pendingRequestsOf(params.child)
    return {
        parentSessionId,
        text: buildChildNotificationText({
            kind: params.kind,
            childId: params.child.id,
            childName: childSessionLabel(params.child),
            summary: params.summary ?? null,
            tools,
            requestIds,
            endReason: params.endReason ?? null
        })
    }
}
