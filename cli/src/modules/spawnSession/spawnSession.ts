/**
 * Spawn a child HAPI session from the current session (MCP `spawn_session`).
 *
 * Talks only to the configured hub with this CLI's credentials (same JWT flow
 * as ping_peer). The hub resolves the machine and the parent id from the
 * caller session in the URL, so the tool cannot pick another machine.
 *
 * The child CLI takes a few seconds to connect. When a prompt is supplied we
 * wait for the child to become active, then post the prompt as its first
 * message. We never resume here: a freshly spawned stub is not a dead session.
 * A wait timeout leaves the session created and reports a warning instead of
 * failing the whole spawn.
 */

import { randomUUID } from 'node:crypto'
import axios, { type AxiosInstance } from 'axios'
import {
    PingPeerError,
    authHeaders,
    exchangeJwt,
    getSession,
    resolveAccessToken,
    resolveApiUrl,
    sendMessage,
    waitUntilActive,
    type PingPeerSessionSummary
} from '@/modules/pingPeer/pingPeer'

export type SpawnChildSessionOptions = {
    parentSessionId: string
    /** Omitted = the parent session's workspace (shared files by default). */
    directory?: string
    prompt?: string
    label?: string
    agent?: string
    model?: string
    effort?: string
    modelReasoningEffort?: string
    permissionMode?: string
    yolo?: boolean
    sessionType?: 'simple' | 'worktree'
    waitActiveSecs?: number
    apiUrl?: string
    accessToken?: string
    http?: AxiosInstance
    sleep?: (ms: number) => Promise<void>
    now?: () => number
}

export type SpawnChildSessionResult = {
    sessionId: string
    name: string | null
    promptDelivered: boolean
    warning?: string
}

const DEFAULT_WAIT_ACTIVE_SECS = 60

function defaultSleep(ms: number): Promise<void> {
    return new Promise((resolve) => setTimeout(resolve, ms))
}

/**
 * Identity + protocol header for the child's first message. Without it a child
 * cannot tell who spawned it, so it cannot report, ask, or find its siblings.
 * Best-effort: the parent name/workspace are cosmetic, the id is authoritative.
 */
async function buildChildContextHeader(params: {
    apiUrl: string
    jwt: string
    http: AxiosInstance
    parentSessionId: string
    directory?: string
}): Promise<string> {
    let parentName = ''
    let parentPath = ''
    try {
        const parent = await getSession(params.apiUrl, params.jwt, params.parentSessionId, params.http)
        parentName = parent.metadata?.name?.trim() ?? ''
        parentPath = parent.metadata?.path?.trim() ?? ''
    } catch {
        // Keep going with the id alone.
    }
    const parentLabel = parentName ? `「${parentName}」` : ''
    const workspace = params.directory?.trim() || parentPath
    const workspaceLine = workspace
        ? `工作区 ${workspace} 与父会话共享`
        : '工作区与父会话共享'
    return [
        `[会话身份] 你是父会话${parentLabel}(${params.parentSessionId}) 派发的子会话，${workspaceLine}。`,
        '完成本轮后不用主动汇报，系统会自动通知父会话；需要决策、交接或与兄弟会话协调时，用 ping_peer 发消息给父会话。',
        `同一父会话下的兄弟会话可以用 list_peers 查看（行内 parent=${params.parentSessionId}），直接 ping_peer 联系。`
    ].join('\n')
}

export async function spawnChildSession(options: SpawnChildSessionOptions): Promise<SpawnChildSessionResult> {
    if (!options.parentSessionId.trim()) {
        throw new PingPeerError('bad_args', 'parent session id is required')
    }

    const apiUrl = resolveApiUrl(options.apiUrl)
    const accessToken = resolveAccessToken(options.accessToken)
    const http = options.http ?? axios
    const jwt = await exchangeJwt(apiUrl, accessToken, http)

    const response = await http.post(
        `${apiUrl}/api/sessions/${encodeURIComponent(options.parentSessionId)}/spawn-child`,
        {
            ...(options.directory ? { directory: options.directory } : {}),
            ...(options.agent ? { agent: options.agent } : {}),
            ...(options.model ? { model: options.model } : {}),
            ...(options.effort ? { effort: options.effort } : {}),
            ...(options.modelReasoningEffort ? { modelReasoningEffort: options.modelReasoningEffort } : {}),
            ...(options.permissionMode ? { permissionMode: options.permissionMode } : {}),
            ...(options.yolo !== undefined ? { yolo: options.yolo } : {}),
            ...(options.sessionType ? { sessionType: options.sessionType } : {}),
            ...(options.label ? { label: options.label } : {})
        },
        {
            headers: authHeaders(jwt),
            timeout: 60_000,
            validateStatus: () => true
        }
    )

    const data = response.data
    if (
        response.status < 200
        || response.status >= 300
        || data?.type !== 'success'
        || typeof data.sessionId !== 'string'
    ) {
        const detail = typeof data?.message === 'string'
            ? data.message
            : typeof data?.error === 'string'
                ? data.error
                : `HTTP ${response.status}`
        throw new PingPeerError('spawn_failed', `spawn failed: ${detail}`)
    }

    const sessionId = data.sessionId as string
    const readSession = async (): Promise<PingPeerSessionSummary | null> => {
        try {
            return await getSession(apiUrl, jwt, sessionId, http)
        } catch {
            return null
        }
    }

    let name = (await readSession())?.metadata?.name?.trim() || null
    let promptDelivered = false
    let warning: string | undefined

    const prompt = options.prompt?.trim()
    if (prompt) {
        const waitActiveSecs = options.waitActiveSecs ?? DEFAULT_WAIT_ACTIVE_SECS
        try {
            await waitUntilActive(
                apiUrl,
                jwt,
                sessionId,
                waitActiveSecs,
                http,
                options.sleep ?? defaultSleep,
                options.now ?? Date.now
            )
            const header = await buildChildContextHeader({
                apiUrl,
                jwt,
                http,
                parentSessionId: options.parentSessionId,
                directory: options.directory
            })
            await sendMessage(apiUrl, jwt, sessionId, `${header}\n\n${prompt}`, randomUUID(), http, 'queue')
            promptDelivered = true
            const after = await readSession()
            if (after?.metadata?.name?.trim()) {
                name = after.metadata.name.trim()
            }
        } catch (error) {
            const detail = error instanceof Error ? error.message : String(error)
            warning = `子会话已创建，但首条提示词未送达：${detail}`
        }
    }

    return { sessionId, name, promptDelivered, warning }
}
