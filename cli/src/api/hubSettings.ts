/**
 * Read hub orchestration settings at session bootstrap.
 *
 * Dispatch mode lives on the hub, but the system prompt is built inside each
 * session CLI process. The CLI reads it once at startup (same JWT flow as
 * ping_peer) and mirrors it into `HAPI_DISPATCHER_MODE` for root sessions.
 * Toggling the hub setting affects sessions started afterwards; already
 * running agents keep the prompt they launched with.
 */

import axios, { type AxiosInstance } from 'axios'
import {
    authHeaders,
    exchangeJwt,
    resolveAccessToken,
    resolveApiUrl
} from '@/modules/pingPeer/pingPeer'

export type OrchestrationHubSettings = {
    dispatcherMode: boolean
    richBlocks: boolean
}

export type ReadOrchestrationHubSettingsOptions = {
    apiUrl?: string
    accessToken?: string
    http?: AxiosInstance
}

export async function readOrchestrationHubSettings(
    options: ReadOrchestrationHubSettingsOptions = {}
): Promise<OrchestrationHubSettings> {
    const apiUrl = resolveApiUrl(options.apiUrl)
    const accessToken = resolveAccessToken(options.accessToken)
    const http = options.http ?? axios
    const jwt = await exchangeJwt(apiUrl, accessToken, http)

    const response = await http.get(`${apiUrl}/api/hub-settings`, {
        headers: authHeaders(jwt),
        timeout: 5_000,
        validateStatus: () => true
    })
    if (response.status < 200 || response.status >= 300) {
        throw new Error(`Failed to read hub settings (HTTP ${response.status})`)
    }
    return {
        dispatcherMode: response.data?.orchestrationDispatcherMode === true,
        richBlocks: response.data?.richBlocks !== false
    }
}
