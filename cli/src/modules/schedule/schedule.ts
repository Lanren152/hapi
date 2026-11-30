/**
 * Namespace-wide schedule client for `hapi schedule` and the MCP `schedule`
 * tool. Reuses the session-job hub URL/token exchange (JWT + one-shot 401
 * refresh); schedules have no session target, so it uses the generic helper.
 */

import {
    SessionJobError,
    hubAuthHeaders,
    withHubAuthedRequest,
    type HubClientOptions
} from '@/modules/sessionJob/sessionJob'

export type ScheduleKind = 'daily' | 'weekly' | 'monthly' | 'interval' | 'logon' | 'once'
export type ScheduleRunMode = 'reminder' | 'agent' | 'mirror'
export type ScheduleSource = 'manual' | 'windows'

export type Schedule = {
    id: string
    namespace: string
    source: ScheduleSource
    externalId: string | null
    title: string
    alias: string | null
    note: string | null
    kind: ScheduleKind
    atTime: string | null
    weekdays: string | null
    monthDay: number | null
    intervalMs: number | null
    timezone: string
    enabled: boolean
    remindBeforeMin: number
    nextAt: number | null
    lastFiredAt: number | null
    lastRunAt: number | null
    lastResult: number | null
    removedAt: number | null
    updatedAt: number
    runMode: ScheduleRunMode
    prompt: string | null
    targetSessionId: string | null
    workspace: string | null
    description: string | null
    action: string | null
    taskPath: string | null
    taskName: string | null
    runAllowed: boolean | null
    ignored: boolean
    ignoredAt: number | null
    outputPath: string | null
    validUntil: number | null
    lastOutputAt: number | null
    lastOutputCount: number | null
}

export type ScheduleCommandAction = 'enable' | 'disable' | 'run' | 'retime'
export type ScheduleCommandStatus = 'pending' | 'dispatched' | 'done' | 'failed'
export type ScheduleCommandSummary = {
    id: string
    scheduleId: string
    action: ScheduleCommandAction
    status: ScheduleCommandStatus
    createdAt: number
}

export type ScheduleRetimePayload = {
    atTime: string
    weekdays?: number[]
    monthDay?: number
}

export type ScheduleRun = {
    id: string
    scheduleId: string
    namespace: string
    trigger: 'schedule' | 'manual'
    status: 'running' | 'success' | 'failed' | 'timeout'
    startedAt: number
    finishedAt: number | null
    sessionId: string | null
    summary: string | null
    outputCount: number | null
    outputLatestAt: number | null
    error: string | null
}

export type ScheduleWriteInput = {
    title?: string
    alias?: string | null
    note?: string | null
    kind?: ScheduleKind
    atTime?: string | null
    weekdays?: string | null
    monthDay?: number | null
    intervalMs?: number | null
    timezone?: string
    enabled?: boolean
    remindBeforeMin?: number
    runMode?: 'reminder' | 'agent'
    prompt?: string | null
    targetSessionId?: string | null
    workspace?: string | null
    description?: string | null
    outputPath?: string | null
    validUntil?: number | null
    ignored?: boolean
}

type ScheduleResponse = { status: number; data?: unknown }

function responseError(action: string, response: ScheduleResponse): SessionJobError {
    const detail = typeof response.data === 'object' && response.data !== null
        && typeof (response.data as { error?: unknown }).error === 'string'
        ? (response.data as { error: string }).error
        : `HTTP ${response.status}`
    if (response.status === 401) {
        return new SessionJobError('auth_failed', `${action} failed: ${detail}`, response.status)
    }
    if (response.status === 404) {
        return new SessionJobError('not_found', `${action} failed: ${detail}`, response.status)
    }
    return new SessionJobError('request_failed', `${action} failed: ${detail}`, response.status)
}

function request(
    options: HubClientOptions,
    method: 'get' | 'post' | 'patch' | 'delete',
    path: string,
    body?: unknown
): Promise<ScheduleResponse> {
    return withHubAuthedRequest(
        options,
        ({ apiUrl, jwt, http }) => {
            const url = `${apiUrl}${path}`
            const headers = hubAuthHeaders(jwt)
            switch (method) {
                case 'get':
                    return http.get(url, { headers, timeout: 15_000, validateStatus: () => true })
                case 'post':
                    return http.post(url, body ?? {}, { headers, timeout: 15_000, validateStatus: () => true })
                case 'patch':
                    return http.patch(url, body ?? {}, { headers, timeout: 15_000, validateStatus: () => true })
                case 'delete':
                    return http.delete(url, { headers, timeout: 15_000, validateStatus: () => true })
            }
        },
        (response) => response as ScheduleResponse
    )
}

function scheduleFrom(response: ScheduleResponse, action: string): Schedule {
    if (response.status < 200 || response.status >= 300) throw responseError(action, response)
    const schedule = (response.data as { schedule?: Schedule } | undefined)?.schedule
    if (!schedule) throw new SessionJobError('request_failed', `${action} failed: missing schedule in response`)
    return schedule
}

export async function listSchedules(options: HubClientOptions = {}): Promise<{
    schedules: Schedule[]
    serverNow: number
}> {
    const response = await request(options, 'get', '/api/schedules')
    if (response.status < 200 || response.status >= 300) {
        throw responseError('list schedules', response)
    }
    const data = response.data as { schedules?: Schedule[]; serverNow?: number } | undefined
    return {
        schedules: Array.isArray(data?.schedules) ? data.schedules : [],
        serverNow: typeof data?.serverNow === 'number' ? data.serverNow : Date.now()
    }
}

export async function createSchedule(
    options: HubClientOptions,
    input: ScheduleWriteInput & { title: string; kind: ScheduleKind; timezone?: string }
): Promise<Schedule> {
    const body = {
        ...input,
        timezone: input.timezone ?? defaultTimeZone()
    }
    const response = await request(options, 'post', '/api/schedules', body)
    return scheduleFrom(response, 'create schedule')
}

export async function updateSchedule(
    options: HubClientOptions,
    id: string,
    patch: ScheduleWriteInput
): Promise<Schedule> {
    const response = await request(options, 'patch', `/api/schedules/${encodeURIComponent(id)}`, patch)
    return scheduleFrom(response, 'update schedule')
}

export async function deleteSchedule(
    options: HubClientOptions,
    id: string
): Promise<void> {
    const response = await request(options, 'delete', `/api/schedules/${encodeURIComponent(id)}`)
    if (response.status < 200 || response.status >= 300) {
        throw responseError('delete schedule', response)
    }
}

/** Undo a soft delete (manual rows only). */
export async function restoreSchedule(
    options: HubClientOptions,
    id: string
): Promise<Schedule> {
    const response = await request(options, 'post', `/api/schedules/${encodeURIComponent(id)}/restore`)
    return scheduleFrom(response, 'restore schedule')
}

export async function runSchedule(
    options: HubClientOptions,
    id: string
): Promise<ScheduleRun> {
    const response = await request(options, 'post', `/api/schedules/${encodeURIComponent(id)}/run`)
    if (response.status < 200 || response.status >= 300) {
        throw responseError('run schedule', response)
    }
    const run = (response.data as { run?: ScheduleRun } | undefined)?.run
    if (!run) throw new SessionJobError('request_failed', 'run schedule failed: missing run in response')
    return run
}

/** Resolve an id or human-facing alias to a real schedule row. */
export async function resolveSchedule(
    options: HubClientOptions,
    idOrAlias: string
): Promise<Schedule> {
    const { schedules } = await listSchedules(options)
    const byId = schedules.find((schedule) => schedule.id === idOrAlias)
    if (byId) return byId
    const byAlias = schedules.filter((schedule) => schedule.alias === idOrAlias)
    if (byAlias.length === 1) return byAlias[0]!
    if (byAlias.length > 1) {
        throw new SessionJobError(
            'bad_args',
            `schedule reference "${idOrAlias}" matches multiple aliases; use the id`
        )
    }
    throw new SessionJobError('not_found', `schedule not found: ${idOrAlias}`)
}

/** Queue a Windows task action for the PC collector. */
export async function createScheduleCommand(
    options: HubClientOptions,
    id: string,
    action: ScheduleCommandAction,
    payload?: ScheduleRetimePayload
): Promise<{ command: ScheduleCommandSummary; created: boolean }> {
    const body = payload === undefined ? { action } : { action, payload }
    const response = await request(
        options,
        'post',
        `/api/schedules/${encodeURIComponent(id)}/commands`,
        body
    )
    if (response.status < 200 || response.status >= 300) {
        throw responseError(`${action} schedule`, response)
    }
    const command = (response.data as { command?: ScheduleCommandSummary } | undefined)?.command
    if (!command) {
        throw new SessionJobError('request_failed', `${action} schedule failed: missing command in response`)
    }
    return { command, created: response.status === 201 }
}

export function defaultTimeZone(): string {
    return Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC'
}
