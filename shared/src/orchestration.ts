/**
 * Session-orchestration prompt fragments shared by every flavor.
 *
 * A session spawned by another session (`spawn_session`) carries
 * `HAPI_PARENT_SESSION_ID`; a root session carries `HAPI_DISPATCHER_MODE=1`
 * when the operator turns the hub dispatch switch on. Flavors with a system
 * prompt hook append the matching section so the model always knows its role.
 * The first-message identity header stays as the universal fallback for
 * flavors without a prompt hook.
 */

export const HAPI_PARENT_SESSION_ID_ENV = 'HAPI_PARENT_SESSION_ID'
export const HAPI_DISPATCHER_MODE_ENV = 'HAPI_DISPATCHER_MODE'

/** Protocol section for a child session; parent id is authoritative. */
export function buildChildSessionSteerInstruction(parentSessionId: string): string {
    const parent = parentSessionId.trim()
    if (!parent) return ''
    return [
        'Session orchestration (HAPI):',
        `- This session was spawned by parent session ${parent}. The parent supervises the work.`,
        '- You share the workspace with the parent and sibling sessions; file changes are visible to all of them.',
        '- When a turn ends the hub notifies the parent automatically. Do not message the parent just to say you are done.',
        `- Use the HAPI ping_peer tool to message the parent (${parent}) when you need a decision, a handoff, or the user's approval.`,
        '- Sibling sessions are visible through list_peers (rows show parent=<id>); message them directly when coordination helps.',
        '- Do not spawn more sessions unless the task explicitly asks for it.'
    ].join('\n')
}

/**
 * Always-on steer for flavors with a system prompt: the built-in Agent/Task
 * subagent is not a HAPI child session. Users who ask for a 子窗口/子会话 want
 * a session they can message while it works; the subagent cannot receive
 * messages until the current turn ends.
 */
export function buildSessionSpawnSteerInstruction(): string {
    return 'When the user asks for a 子窗口 / 子会话 / independent session that can receive follow-up instructions while it runs, use the HAPI spawn_session tool; do NOT use the built-in Agent/Task subagent for that - it runs inside the current turn and cannot receive messages until the turn ends.'
}

/** Dispatch-mode section for a root session whose operator turned it on. */
export function buildDispatcherSteerInstruction(): string {
    return [
        'Dispatch mode (HAPI):',
        '- You are the supervisor for this session. When a task can be split into independent, parallel workstreams, prefer spawning child sessions with spawn_session instead of doing everything yourself.',
        '- Keep one assignment per child, give it a clear name, and aggregate the results into a clear report for the user.',
        "- Children share this session's workspace by default and report back automatically when a turn ends, waits for approval, or exits.",
        '- When the user asks for a 子窗口 / 子会话 / independent session that can receive follow-up instructions while it runs, use spawn_session. Do NOT use the built-in Agent/Task subagent for that: the subagent runs inside the current turn and cannot receive messages until the turn ends.',
        '- Do not spawn children for small or strictly sequential work; confirm the split with the user when the goal or boundaries are unclear.'
    ].join('\n')
}

/**
 * Pick the orchestration section for the current process environment.
 * Child identity wins over dispatch mode (children never supervise).
 */
export function buildOrchestrationSteerInstruction(env: NodeJS.ProcessEnv = process.env): string {
    const parentSessionId = env[HAPI_PARENT_SESSION_ID_ENV]?.trim()
    if (parentSessionId) {
        return buildChildSessionSteerInstruction(parentSessionId)
    }
    if (env[HAPI_DISPATCHER_MODE_ENV] === '1') {
        return buildDispatcherSteerInstruction()
    }
    return ''
}
