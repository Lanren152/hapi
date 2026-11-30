import type { SessionReadState } from '@hapi/protocol'
import type { RoutineResult } from '@hapi/protocol/routineResult'

export type StoredSession = {
    contentRevision?: number
    readState?: SessionReadState
    id: string
    tag: string | null
    namespace: string
    machineId: string | null
    createdAt: number
    updatedAt: number
    lastUserMessageAt?: number
    pinned: boolean
    globalPinned: boolean
    metadata: unknown | null
    metadataVersion: number
    agentState: unknown | null
    agentStateVersion: number
    model: string | null
    modelReasoningEffort: string | null
    effort: string | null
    serviceTier: string | null
    todos: unknown | null
    todosUpdatedAt: number | null
    teamState: unknown | null
    teamStateUpdatedAt: number | null
    active: boolean
    activeAt: number | null
    seq: number
}

export type StoredMachine = {
    id: string
    namespace: string
    createdAt: number
    updatedAt: number
    metadata: unknown | null
    metadataVersion: number
    runnerState: unknown | null
    runnerStateVersion: number
    active: boolean
    activeAt: number | null
    seq: number
}

export type MessageDeliveryState = 'indeterminate'

export type StoredMessage = {
    deliveryPending?: true
    contentRevision?: number
    id: string
    sessionId: string
    content: unknown
    createdAt: number
    seq: number
    localId: string | null
    invokedAt: number | null
    scheduledAt: number | null
    /** Omitted for ordinary queued/delivered rows; set when steer outcome is unknown. */
    deliveryState?: MessageDeliveryState
}

export type StoredUser = {
    id: number
    platform: string
    platformUserId: string
    namespace: string
    createdAt: number
}

export type StoredPushSubscription = {
    id: number
    namespace: string
    endpoint: string
    p256dh: string
    auth: string
    createdAt: number
}

export type NativeDevicePlatform = 'phone' | 'wear' | 'ios'

export type StoredFcmDevice = {
    id: number
    namespace: string
    /** FCM registration token (phone/wear) or hex APNs device token (ios). */
    token: string
    platform: NativeDevicePlatform
    deviceId: string
    /**
     * base64 of the device-generated 32-byte E2E push encryption key.
     * Required for `ios`, optional for `phone` (relay capable clients),
     * null for legacy phone/Wear registrations.
     */
    pushKey: string | null
    createdAt: number
    updatedAt: number
}

export type StoredScratchlistEntry = {
    sessionId: string
    entryId: string
    text: string
    createdAt: number
    updatedAt: number
    attachments: import('@hapi/protocol').ScratchlistAttachmentMetadata[]
}

export type StoredSessionJob = {
    sessionId: string
    key: string
    label: string
    status: import('@hapi/protocol').AttachedJobStatus
    done?: number
    total?: number
    remaining?: number
    unit?: string
    detail?: string
    runId?: string
    /** Opt-in terminal wake (#1489): claim a one-shot resume+prompt on completed/failed. */
    wakeOnTerminal: boolean
    wakePrompt?: string
    /** Wake claim marker: `pending:<claimId>` in flight, bare `<claimId>` delivered. */
    wakeEmittedRunId?: string
    heartbeatAt: number
    startedAt: number
    updatedAt: number
}

export type ScheduleRecentOutput = {
    name: string
    modifiedAt: number
    size: number
}

export type ScheduleFollowUp = {
    reviewBatches?: number
    reviewItems?: number
    reviewLatestAt?: number | null
    fillPending?: number
    fillLatestAt?: number | null
    recentOutputs?: ScheduleRecentOutput[]
}

export type StoredSchedule = {
    id: string
    namespace: string
    source: 'manual' | 'windows'
    externalId: string | null
    title: string
    alias: string | null
    note: string | null
    kind: 'daily' | 'weekly' | 'monthly' | 'interval' | 'logon' | 'once'
    atTime: string | null
    weekdays: string | null
    monthDay: number | null
    intervalMs: number | null
    logonDelayMs: number | null
    timezone: string
    enabled: boolean
    remindBeforeMin: number
    nextAt: number | null
    lastFiredAt: number | null
    lastRunAt: number | null
    lastResult: number | null
    removedAt: number | null
    updatedAt: number
    runMode: 'reminder' | 'agent' | 'mirror'
    notifyMode: 'silent' | 'failure' | 'always' | 'digest'
    triggerType: 'time' | 'after'
    afterScheduleId: string | null
    prompt: string | null
    targetSessionId: string | null
    workspace: string | null
    description: string | null
    action: string | null
    taskPath: string | null
    taskName: string | null
    runAllowed: boolean | null
    followUp: ScheduleFollowUp | null
    ignored: boolean
    ignoredAt: number | null
    outputPath: string | null
    validUntil: number | null
    lastOutputAt: number | null
    lastOutputCount: number | null
}

export type StoredScheduleRun = {
    id: string
    scheduleId: string
    namespace: string
    trigger: 'schedule' | 'manual' | 'chain'
    status: 'running' | 'success' | 'failed' | 'timeout'
    startedAt: number
    finishedAt: number | null
    sessionId: string | null
    summary: string | null
    outputCount: number | null
    outputLatestAt: number | null
    error: string | null
    triggeredByRunId: string | null
    result: RoutineResult | null
}

export type ScheduleCommandAction = 'enable' | 'disable' | 'run' | 'retime'
export type ScheduleCommandStatus = 'pending' | 'dispatched' | 'done' | 'failed'
export type ScheduleCommandResult = {
    code?: string | number
    message?: string
}

/** Retime payload; field applicability is validated against schedule.kind. */
export type ScheduleRetimePayload =
    | {
        atTime: string
        weekdays?: number[]
        monthDay?: number
    }
    | { nextAt: number }
    | { intervalMs: number }
    | { logonDelayMs: number }
export type ScheduleCommandPayload = ScheduleRetimePayload

export type FileTriggerEvent = 'created' | 'modified' | 'deleted'
export type StoredFileTrigger = {
    id: string
    namespace: string
    scheduleId: string
    path: string
    pattern: string
    events: FileTriggerEvent[]
    debounceMs: number
    enabled: boolean
    createdAt: number
    updatedAt: number
}

export type EventLogLevel = 'critical' | 'error' | 'warning' | 'information' | 'verbose'
export type StoredEventTrigger = {
    id: string
    namespace: string
    scheduleId: string
    logName: string
    provider: string | null
    eventId: number | null
    level: EventLogLevel | null
    cooldownMs: number
    enabled: boolean
    createdAt: number
    updatedAt: number
}

export type StoredScheduleCommand = {
    id: string
    namespace: string
    scheduleId: string
    action: ScheduleCommandAction
    status: ScheduleCommandStatus
    requestedVia: string | null
    createdAt: number
    dispatchedAt: number | null
    finishedAt: number | null
    result: ScheduleCommandResult | null
    payload: ScheduleCommandPayload | null
}

export type VersionedUpdateResult<T> =
    | { result: 'success'; version: number; value: T }
    | { result: 'version-mismatch'; version: number; value: T }
    | { result: 'error' }
