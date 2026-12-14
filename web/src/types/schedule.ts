export type ScheduleKind = 'daily' | 'weekly' | 'monthly' | 'interval' | 'logon' | 'once'
export type ScheduleSource = 'manual' | 'windows'
export type ScheduleRunMode = 'reminder' | 'agent' | 'mirror'
export type ScheduleNotifyMode = 'silent' | 'failure' | 'always' | 'digest'
export type ScheduleTriggerType = 'time' | 'after'

export type ScheduleFollowUp = {
    reviewBatches?: number
    reviewItems?: number
    reviewLatestAt?: number | null
    fillPending?: number
    fillLatestAt?: number | null
    recentOutputs?: Array<{ name: string; modifiedAt: number; size: number }>
}

export type ScheduleRecord = {
    id: string
    namespace: string
    source: ScheduleSource
    externalId: string | null
    title: string
    alias: string | null
    note: string | null
    kind: ScheduleKind
    atTime: string | null
    weekdays: string | number[] | null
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
    runMode: ScheduleRunMode
    notifyMode: ScheduleNotifyMode
    triggerType: ScheduleTriggerType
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

export type ScheduleRunRecord = {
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
    result: unknown
}

export type SchedulesResponse = {
    schedules: ScheduleRecord[]
    serverNow: number
}

export type ScheduleRunsResponse = {
    runs: ScheduleRunRecord[]
}

export type ManualScheduleKind = 'daily' | 'weekly' | 'monthly' | 'interval'

export type ScheduleCreateInput = {
    title: string
    alias?: string | null
    note?: string | null
    kind: ManualScheduleKind
    atTime?: string | null
    weekdays?: string | null
    monthDay?: number | null
    intervalMs?: number | null
    timezone: string
    enabled?: boolean
    remindBeforeMin?: number
    runMode?: 'reminder' | 'agent'
    notifyMode?: ScheduleNotifyMode
    triggerType?: 'time' | 'after'
    afterScheduleId?: string | null
    prompt?: string | null
    targetSessionId?: string | null
    workspace?: string | null
    description?: string | null
    outputPath?: string | null
    validUntil?: number | null
}

export type SchedulePatchInput = Partial<ScheduleCreateInput> & {
    ignored?: boolean
}

export type ScheduleCommandAction = 'enable' | 'disable' | 'run' | 'retime'
