/**
 * Approve or deny a pending permission/input request on another HAPI session
 * (MCP `approve_peer_permission`). This is the supervisor side of
 * orchestration: a child that stops on a permission request notifies its
 * parent, and the parent can settle it without the human opening the child.
 *
 * Same hub/JWT flow as ping_peer; the target session is resolved by id prefix.
 *
 * NOT registered as an MCP tool yet: the Android window asked to defer the
 * supervisor-approval UX until its display decides where approvals land
 * (2026-11-05). The module and its tests stay ready for that decision.
 */

import axios, { type AxiosInstance } from 'axios'
import {
    PingPeerError,
    authHeaders,
    exchangeJwt,
    listSessions,
    resolveAccessToken,
    resolveApiUrl,
    resolvePeerSessionLabel,
    resolveSessionByPrefix
} from '@/modules/pingPeer/pingPeer'

export type PeerPermissionDecision = 'approve' | 'approve_for_session' | 'deny'

export type RespondPeerPermissionOptions = {
    sessionIdPrefix: string
    requestId: string
    decision: PeerPermissionDecision
    apiUrl?: string
    accessToken?: string
    http?: AxiosInstance
}

export type RespondPeerPermissionResult = {
    sessionId: string
    name: string
    decision: PeerPermissionDecision
}

export async function respondPeerPermission(
    options: RespondPeerPermissionOptions
): Promise<RespondPeerPermissionResult> {
    if (!options.sessionIdPrefix.trim()) {
        throw new PingPeerError('bad_args', 'session id prefix is required')
    }
    if (!options.requestId.trim()) {
        throw new PingPeerError('bad_args', 'requestId is required')
    }

    const apiUrl = resolveApiUrl(options.apiUrl)
    const accessToken = resolveAccessToken(options.accessToken)
    const http = options.http ?? axios
    const jwt = await exchangeJwt(apiUrl, accessToken, http)

    const sessions = await listSessions(apiUrl, jwt, http)
    const matched = resolveSessionByPrefix(sessions, options.sessionIdPrefix)
    if (!matched.active) {
        throw new PingPeerError('not_found', `session ${matched.id} is inactive; nothing to approve`)
    }

    const endpoint = options.decision === 'deny' ? 'deny' : 'approve'
    const decision = options.decision === 'deny'
        ? 'denied'
        : options.decision === 'approve_for_session'
            ? 'approved_for_session'
            : 'approved'

    const response = await http.post(
        `${apiUrl}/api/sessions/${encodeURIComponent(matched.id)}/permissions/${encodeURIComponent(options.requestId)}/${endpoint}`,
        { decision },
        {
            headers: authHeaders(jwt),
            timeout: 30_000,
            validateStatus: () => true
        }
    )

    if (response.status >= 200 && response.status < 300 && response.data?.ok === true) {
        return {
            sessionId: matched.id,
            name: resolvePeerSessionLabel(matched),
            decision: options.decision
        }
    }

    const detail = typeof response.data?.error === 'string'
        ? response.data.error
        : `HTTP ${response.status}`
    throw new PingPeerError('permission_failed', `permission decision failed: ${detail}`)
}
