import type { AgentState } from '@/types/api'
import { getInputStringAny } from '@/lib/toolInputUtils'

/** One pending permission request, projected for the approvals dialog. */
export type PendingApprovalItem = {
    id: string
    tool: string
    /** Short parameter summary (command / path / query), when available. */
    preview: string | null
    createdAt: number | null
}

// Mirrors the Android PendingApprovalUi preview key order.
const PREVIEW_KEYS = ['command', 'cmd', 'file_path', 'path', 'url', 'query', 'description', 'prompt']

/**
 * Project `agentState.requests` into the approval list.
 *
 * The tool-card footer only renders requests that reducer mapped onto a tool
 * block; agy / MCP requests can exist without one (or outside the loaded
 * window). Reading the raw request map guarantees every pending request can
 * still be approved or denied.
 */
export function pendingApprovalsFromAgentState(
    agentState: AgentState | null | undefined
): PendingApprovalItem[] {
    const requests = agentState?.requests
    if (!requests) return []
    return Object.entries(requests)
        .sort((a, b) => (a[1].createdAt ?? 0) - (b[1].createdAt ?? 0))
        .map(([id, request]) => ({
            id,
            tool: request.tool,
            preview: getInputStringAny(request.arguments, PREVIEW_KEYS),
            createdAt: request.createdAt ?? null
        }))
}
