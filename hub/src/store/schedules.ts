import { randomUUID } from 'node:crypto'
import type { Database } from 'bun:sqlite'

import type {
    ScheduleFollowUp,
    ScheduleRecentOutput,
    StoredSchedule,
    StoredScheduleRun
} from './types'
import { insertFinishedScheduleRun } from './scheduleRuns'
import {
    assertScheduleTiming,
    computeNextAt,
    isManualScheduleKind,
    normalizeWeekdays,
    ScheduleTimingError,
    type ManualScheduleKind,
    type ScheduleKind,
    type ScheduleTiming
} from '../sync/scheduleTime'

export type ScheduleSource = 'manual' | 'windows'
export type ScheduleRunMode = 'reminder' | 'agent' | 'mirror'
export type ManualRunMode = Exclude<ScheduleRunMode, 'mirror'>
export type ScheduleNotifyMode = 'silent' | 'failure' | 'always' | 'digest'
export type ScheduleTriggerType = 'time' | 'after'

/**
 * Windows Task Scheduler reports 0x4130x state codes in LastTaskResult, not
 * only process exit codes. 0x41301 (running) was being read as a failure, so a
 * polling collector that sampled a long task mid-run raised a false alarm on
 * the phone. Treat state codes as "not finished yet", not as errors.
 */
const WINDOWS_TASK_RUNNING = 0x41301
const WINDOWS_TASK_PENDING = new Set([0x41300, 0x41302, 0x41303])

function windowsTaskOutcome(
    lastResult: number | null | undefined
): 'success' | 'failed' | 'pending' | null {
    if (lastResult == null) return null
    if (lastResult === 0) return 'success'
    if (lastResult === WINDOWS_TASK_RUNNING || WINDOWS_TASK_PENDING.has(lastResult)) return 'pending'
    return 'failed'
}

type ScheduleInputBase = {
    title: string
    alias?: string | null
    note?: string | null
    kind: ScheduleKind
    atTime?: string | null
    weekdays?: string | null
    monthDay?: number | null
    intervalMs?: number | null
    timezone: string
    enabled?: boolean
    remindBeforeMin?: number
    runMode?: ScheduleRunMode
    notifyMode?: ScheduleNotifyMode
    triggerType?: ScheduleTriggerType
    afterScheduleId?: string | null
    prompt?: string | null
    targetSessionId?: string | null
    workspace?: string | null
    description?: string | null
    outputPath?: string | null
    validUntil?: number | null
}

export type ManualScheduleInput = ScheduleInputBase & {
    kind: ManualScheduleKind
    runMode?: ManualRunMode
}

export type ManualSchedulePatch = Partial<ManualScheduleInput> & { ignored?: boolean }

export type WindowsScheduleInput = ScheduleInputBase & {
    externalId: string
    /** Windows is the scheduling authority; null means no next run. */
    nextAt: number | null
    lastRunAt?: number | null
    lastResult?: number | null
    action?: string | null
    taskPath?: string | null
    taskName?: string | null
    runAllowed?: boolean | null
    logonDelayMs?: number | null
    followUp?: ScheduleFollowUp | null
    lastOutputAt?: number | null
    lastOutputCount?: number | null
}

export type UpdateScheduleResult =
    | { outcome: 'updated'; schedule: StoredSchedule }
    | { outcome: 'not-found' }
    | { outcome: 'read-only' }

export type DeleteScheduleResult =
    | { outcome: 'deleted' }
    | { outcome: 'not-found' }
    | { outcome: 'read-only' }

export type RestoreScheduleResult =
    | { outcome: 'restored'; schedule: StoredSchedule }
    | { outcome: 'not-found' }
    | { outcome: 'not-deleted' }
    | { outcome: 'read-only' }

export type WindowsSnapshotResult = {
    upserted: number
    removed: number
    changedIds: string[]
    finishedRuns: StoredScheduleRun[]
}

type DbScheduleRow = {
    id: string
    namespace: string
    source: string
    external_id: string | null
    title: string
    alias: string | null
    note: string | null
    kind: string
    at_time: string | null
    weekdays: string | null
    month_day: number | null
    interval_ms: number | null
    logon_delay_ms: number | null
    timezone: string
    enabled: number
    remind_before_min: number
    notify_mode: string
    trigger_type: string
    after_schedule_id: string | null
    run_mode: string
    prompt: string | null
    target_session_id: string | null
    workspace: string | null
    description: string | null
    action: string | null
    task_path: string | null
    task_name: string | null
    run_allowed: number | null
    ignored: number
    ignored_at: number | null
    follow_up: string | null
    output_path: string | null
    valid_until: number | null
    last_output_at: number | null
    last_output_count: number | null
    next_at: number | null
    last_fired_at: number | null
    last_run_at: number | null
    last_result: number | null
    removed_at: number | null
    updated_at: number
}

const SCHEDULE_COLUMNS = `id, namespace, source, external_id, title, alias, note, kind, at_time,
    weekdays, month_day, interval_ms, logon_delay_ms, timezone, enabled, remind_before_min,
    notify_mode, trigger_type, after_schedule_id,
    run_mode, prompt, target_session_id, workspace, description, action,
    task_path, task_name, run_allowed, ignored, ignored_at, follow_up, output_path,
    valid_until, last_output_at, last_output_count,
    next_at, last_fired_at, last_run_at, last_result, removed_at, updated_at`

/** Snapshot follow-up stats are collector-owned JSON; manual rows stay null. */
function parseFollowUp(value: string | null): ScheduleFollowUp | null {
    if (value == null || value === '') return null
    try {
        const parsed = JSON.parse(value) as unknown
        if (parsed === null || typeof parsed !== 'object' || Array.isArray(parsed)) return null
        const source = parsed as Record<string, unknown>
        const result: ScheduleFollowUp = {}
        if (typeof source.reviewBatches === 'number') result.reviewBatches = source.reviewBatches
        if (typeof source.reviewItems === 'number') result.reviewItems = source.reviewItems
        if (source.reviewLatestAt === null || typeof source.reviewLatestAt === 'number') {
            result.reviewLatestAt = source.reviewLatestAt
        }
        if (typeof source.fillPending === 'number') result.fillPending = source.fillPending
        if (source.fillLatestAt === null || typeof source.fillLatestAt === 'number') {
            result.fillLatestAt = source.fillLatestAt
        }
        if (Array.isArray(source.recentOutputs)) {
            const outputs: ScheduleRecentOutput[] = []
            for (const entry of source.recentOutputs) {
                if (outputs.length >= 5) break
                if (entry === null || typeof entry !== 'object' || Array.isArray(entry)) continue
                const record = entry as Record<string, unknown>
                if (typeof record.name !== 'string'
                    || typeof record.modifiedAt !== 'number'
                    || typeof record.size !== 'number') continue
                outputs.push({
                    name: record.name,
                    modifiedAt: record.modifiedAt,
                    size: record.size
                })
            }
            result.recentOutputs = outputs
        }
        return result
    } catch {
        return null
    }
}

/** Fixed key order keeps snapshot equality stable across clients. */
function serializeFollowUp(value: ScheduleFollowUp | null | undefined): string | null {
    if (value == null) return null
    const normalized: ScheduleFollowUp = {}
    if (value.reviewBatches !== undefined) normalized.reviewBatches = value.reviewBatches
    if (value.reviewItems !== undefined) normalized.reviewItems = value.reviewItems
    if (value.reviewLatestAt !== undefined) normalized.reviewLatestAt = value.reviewLatestAt
    if (value.fillPending !== undefined) normalized.fillPending = value.fillPending
    if (value.fillLatestAt !== undefined) normalized.fillLatestAt = value.fillLatestAt
    if (value.recentOutputs !== undefined) {
        normalized.recentOutputs = value.recentOutputs.slice(0, 5).map((output) => ({
            name: output.name,
            modifiedAt: output.modifiedAt,
            size: output.size
        }))
    }
    return JSON.stringify(normalized)
}

function toStored(row: DbScheduleRow): StoredSchedule {
    return {
        id: row.id,
        namespace: row.namespace,
        source: row.source as ScheduleSource,
        externalId: row.external_id,
        title: row.title,
        alias: row.alias,
        note: row.note,
        kind: row.kind as ScheduleKind,
        atTime: row.at_time,
        weekdays: row.weekdays,
        monthDay: row.month_day,
        intervalMs: row.interval_ms,
        logonDelayMs: row.logon_delay_ms,
        timezone: row.timezone,
        enabled: row.enabled === 1,
        remindBeforeMin: row.remind_before_min,
        notifyMode: row.notify_mode as ScheduleNotifyMode,
        triggerType: row.trigger_type as ScheduleTriggerType,
        afterScheduleId: row.after_schedule_id,
        runMode: row.run_mode as ScheduleRunMode,
        prompt: row.prompt,
        targetSessionId: row.target_session_id,
        workspace: row.workspace,
        description: row.description,
        action: row.action,
        taskPath: row.task_path,
        taskName: row.task_name,
        runAllowed: row.run_allowed == null ? null : row.run_allowed === 1,
        ignored: row.ignored === 1,
        ignoredAt: row.ignored_at,
        followUp: parseFollowUp(row.follow_up),
        outputPath: row.output_path,
        validUntil: row.valid_until,
        lastOutputAt: row.last_output_at,
        lastOutputCount: row.last_output_count,
        nextAt: row.next_at,
        lastFiredAt: row.last_fired_at,
        lastRunAt: row.last_run_at,
        lastResult: row.last_result,
        removedAt: row.removed_at,
        updatedAt: row.updated_at
    }
}

function timingOf(schedule: StoredSchedule): ScheduleTiming {
    return {
        kind: schedule.kind,
        atTime: schedule.atTime,
        weekdays: schedule.weekdays,
        monthDay: schedule.monthDay,
        intervalMs: schedule.intervalMs,
        timezone: schedule.timezone
    }
}

export function assertScheduleRunMode(
    runMode: ScheduleRunMode,
    prompt: string | null,
    targetSessionId: string | null
): void {
    if (runMode === 'agent') {
        if (!prompt) throw new ScheduleTimingError('agent routines require a prompt')
        // A null target is allowed: the first run auto-creates and binds a
        // routine workspace window.
        return
    }
    if (prompt || targetSessionId) {
        throw new ScheduleTimingError('prompt/targetSessionId only apply to agent routines')
    }
}

function normalizeAlias(value: string | null | undefined): string | null {
    const alias = value?.trim() || null
    if (alias && Array.from(alias).length > 60) {
        throw new ScheduleTimingError('alias must be 60 characters or fewer')
    }
    return alias
}

const NOTIFY_MODES: readonly ScheduleNotifyMode[] = ['silent', 'failure', 'always', 'digest']
const TRIGGER_TYPES: readonly ScheduleTriggerType[] = ['time', 'after']

function assertScheduleTriggerFields(
    triggerType: ScheduleTriggerType,
    afterScheduleId: string | null
): void {
    if (!TRIGGER_TYPES.includes(triggerType)) {
        throw new ScheduleTimingError('triggerType must be time|after')
    }
    if (triggerType === 'after') {
        if (!afterScheduleId) {
            throw new ScheduleTimingError('triggerType=after requires afterScheduleId')
        }
        return
    }
    if (afterScheduleId) {
        throw new ScheduleTimingError('afterScheduleId only applies to triggerType=after')
    }
}

/**
 * Validate the upstream target and reject cycles before writing. `scheduleId`
 * is null on create (a new id cannot already appear in an existing chain).
 */
export function assertAfterScheduleTarget(
    db: Database,
    namespace: string,
    scheduleId: string | null,
    afterScheduleId: string | null
): void {
    if (!afterScheduleId) return
    const seen = new Set<string>()
    let current: string | null = afterScheduleId
    for (let depth = 0; current; depth++) {
        if (depth > 1000) throw new ScheduleTimingError('schedule chain is too deep')
        if (current === scheduleId) {
            throw new ScheduleTimingError('schedule chain cannot point back to itself')
        }
        if (seen.has(current)) {
            throw new ScheduleTimingError('schedule chain contains a cycle')
        }
        seen.add(current)
        const row = getSchedule(db, current, namespace)
        if (!row || row.removedAt != null) {
            throw new ScheduleTimingError('afterScheduleId must reference an existing schedule in this namespace')
        }
        current = row.triggerType === 'after' ? row.afterScheduleId : null
    }
}

function normalizeInput(input: ScheduleInputBase): {
    title: string
    alias: string | null
    note: string | null
    timing: ScheduleTiming
    enabled: boolean
    remindBeforeMin: number
    runMode: ScheduleRunMode
    notifyMode: ScheduleNotifyMode
    triggerType: ScheduleTriggerType
    afterScheduleId: string | null
    prompt: string | null
    targetSessionId: string | null
    workspace: string | null
    description: string | null
    outputPath: string | null
    validUntil: number | null
} {
    const readOnlyMirrorKind = input.kind === 'logon' || input.kind === 'once'
    const timing: ScheduleTiming = {
        kind: input.kind,
        // logon/once carry no wall-clock timing; ignore any collector extras.
        atTime: readOnlyMirrorKind ? null : (input.atTime ?? null),
        weekdays: readOnlyMirrorKind ? null : normalizeWeekdays(input.weekdays),
        monthDay: readOnlyMirrorKind ? null : (input.monthDay ?? null),
        intervalMs: readOnlyMirrorKind ? null : (input.intervalMs ?? null),
        timezone: input.timezone
    }
    assertScheduleTiming(timing)
    const runMode = input.runMode ?? 'reminder'
    const prompt = input.prompt?.trim() || null
    const targetSessionId = input.targetSessionId?.trim() || null
    assertScheduleRunMode(runMode, prompt, targetSessionId)
    const notifyMode = input.notifyMode ?? 'always'
    if (!NOTIFY_MODES.includes(notifyMode)) {
        throw new ScheduleTimingError('notifyMode must be silent|failure|always|digest')
    }
    const triggerType = input.triggerType ?? 'time'
    const afterScheduleId = input.afterScheduleId?.trim() || null
    assertScheduleTriggerFields(triggerType, afterScheduleId)
    if (triggerType === 'after' && runMode !== 'agent') {
        throw new ScheduleTimingError('after-chain schedules require runMode=agent')
    }
    return {
        title: input.title.trim(),
        alias: normalizeAlias(input.alias),
        note: input.note ?? null,
        timing,
        enabled: input.enabled !== false,
        remindBeforeMin: input.remindBeforeMin ?? 0,
        runMode,
        notifyMode,
        triggerType,
        afterScheduleId,
        prompt,
        targetSessionId,
        workspace: input.workspace?.trim() || null,
        description: input.description?.trim() || null,
        outputPath: input.outputPath?.trim() || null,
        validUntil: input.validUntil ?? null
    }
}

export function listSchedules(
    db: Database,
    namespace: string,
    includeRemoved = false
): StoredSchedule[] {
    const rows = db.prepare(
        `SELECT ${SCHEDULE_COLUMNS}
         FROM schedules
         WHERE namespace = ?${includeRemoved ? '' : ' AND removed_at IS NULL'}
         ORDER BY next_at IS NULL, next_at ASC, id ASC`
    ).all(namespace) as DbScheduleRow[]
    return rows.map(toStored)
}

export function getSchedule(
    db: Database,
    id: string,
    namespace?: string
): StoredSchedule | null {
    const row = namespace
        ? db.prepare(
            `SELECT ${SCHEDULE_COLUMNS} FROM schedules WHERE id = ? AND namespace = ?`
        ).get(id, namespace) as DbScheduleRow | undefined
        : db.prepare(
            `SELECT ${SCHEDULE_COLUMNS} FROM schedules WHERE id = ?`
        ).get(id) as DbScheduleRow | undefined
    return row ? toStored(row) : null
}

export function createManualSchedule(
    db: Database,
    namespace: string,
    input: ManualScheduleInput,
    now: number = Date.now()
): StoredSchedule {
    if (!isManualScheduleKind(input.kind)) {
        throw new Error('manual schedules cannot use logon/once')
    }
    const normalized = normalizeInput(input)
    assertAfterScheduleTarget(db, namespace, null, normalized.afterScheduleId)
    const id = randomUUID()
    const nextAt = normalized.triggerType === 'after'
        ? null
        : computeNextAt(normalized.timing, now)
    db.prepare(
        `INSERT INTO schedules (
            id, namespace, source, external_id, title, alias, note, kind, at_time,
            weekdays, month_day, interval_ms, timezone, enabled, remind_before_min,
            notify_mode, trigger_type, after_schedule_id,
            run_mode, prompt, target_session_id, workspace, description, action,
            output_path, valid_until, last_output_at, last_output_count,
            next_at, last_fired_at, last_run_at, last_result, removed_at, updated_at
         ) VALUES (?, ?, 'manual', NULL, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NULL, ?, ?, NULL, NULL, ?, NULL, NULL, NULL, NULL, ?)`
    ).run(
        id,
        namespace,
        normalized.title,
        normalized.alias,
        normalized.note,
        normalized.timing.kind,
        normalized.timing.atTime ?? null,
        normalized.timing.weekdays ?? null,
        normalized.timing.monthDay ?? null,
        normalized.timing.intervalMs ?? null,
        normalized.timing.timezone,
        normalized.enabled ? 1 : 0,
        normalized.remindBeforeMin,
        normalized.notifyMode,
        normalized.triggerType,
        normalized.afterScheduleId,
        normalized.runMode,
        normalized.prompt,
        normalized.targetSessionId,
        normalized.workspace,
        normalized.description,
        normalized.outputPath,
        normalized.validUntil,
        nextAt,
        now
    )
    const created = getSchedule(db, id, namespace)
    if (!created) throw new Error('schedule insert failed')
    return created
}

export function updateManualSchedule(
    db: Database,
    id: string,
    namespace: string,
    patch: ManualSchedulePatch,
    now: number = Date.now()
): UpdateScheduleResult {
    const existing = getSchedule(db, id, namespace)
    if (!existing || existing.removedAt != null) return { outcome: 'not-found' }
    if (existing.source !== 'manual') {
        // Windows rows are read-only except for user-owned metadata: alias,
        // notification tier, and ignore state. Timing/script edits still fail.
        const allowedKeys = new Set(['alias', 'notifyMode', 'ignored'])
        const keys = Object.entries(patch).filter(([, value]) => value !== undefined)
        if (keys.length === 0 || keys.some(([key]) => !allowedKeys.has(key))) {
            return { outcome: 'read-only' }
        }
        const alias = patch.alias !== undefined ? normalizeAlias(patch.alias) : existing.alias
        const notifyMode = patch.notifyMode ?? existing.notifyMode
        if (!NOTIFY_MODES.includes(notifyMode)) {
            throw new ScheduleTimingError('notifyMode must be silent|failure|always|digest')
        }
        const nextIgnored = patch.ignored !== undefined ? patch.ignored : existing.ignored
        const ignoredAt = nextIgnored
            ? (patch.ignored === true && !existing.ignored ? now : existing.ignoredAt)
            : null
        db.prepare(
            `UPDATE schedules SET alias = ?, notify_mode = ?, ignored = ?, ignored_at = ?,
                updated_at = ?
             WHERE id = ? AND namespace = ? AND source = 'windows' AND removed_at IS NULL`
        ).run(alias, notifyMode, nextIgnored ? 1 : 0, ignoredAt, now, id, namespace)
        const updated = getSchedule(db, id, namespace)
        return updated ? { outcome: 'updated', schedule: updated } : { outcome: 'not-found' }
    }

    const merged: ManualScheduleInput = {
        title: patch.title ?? existing.title,
        alias: patch.alias !== undefined ? patch.alias : existing.alias,
        note: patch.note !== undefined ? patch.note : existing.note,
        // Manual rows are created only from MANUAL_SCHEDULE_KINDS; the cast
        // keeps the store API narrow while preserving the existing kind.
        kind: patch.kind ?? (existing.kind as ManualScheduleKind),
        atTime: patch.atTime !== undefined ? patch.atTime : existing.atTime,
        weekdays: patch.weekdays !== undefined ? patch.weekdays : existing.weekdays,
        monthDay: patch.monthDay !== undefined ? patch.monthDay : existing.monthDay,
        intervalMs: patch.intervalMs !== undefined ? patch.intervalMs : existing.intervalMs,
        timezone: patch.timezone ?? existing.timezone,
        enabled: patch.enabled !== undefined ? patch.enabled : existing.enabled,
        remindBeforeMin: patch.remindBeforeMin !== undefined
            ? patch.remindBeforeMin
            : existing.remindBeforeMin,
        runMode: patch.runMode ?? (existing.runMode as ManualRunMode),
        notifyMode: patch.notifyMode ?? existing.notifyMode,
        triggerType: patch.triggerType ?? existing.triggerType,
        afterScheduleId: patch.afterScheduleId !== undefined
            ? patch.afterScheduleId
            : (patch.triggerType === 'time' ? null : existing.afterScheduleId),
        prompt: patch.prompt !== undefined ? patch.prompt : existing.prompt,
        targetSessionId: patch.targetSessionId !== undefined
            ? patch.targetSessionId
            : existing.targetSessionId,
        workspace: patch.workspace !== undefined ? patch.workspace : existing.workspace,
        description: patch.description !== undefined ? patch.description : existing.description,
        outputPath: patch.outputPath !== undefined ? patch.outputPath : existing.outputPath,
        validUntil: patch.validUntil !== undefined ? patch.validUntil : existing.validUntil
    }
    const normalized = normalizeInput(merged)
    // Re-walk only when the link itself changes: an upstream soft-delete must
    // not block editing the title/alias of an existing downstream.
    if (patch.triggerType !== undefined || patch.afterScheduleId !== undefined) {
        assertAfterScheduleTarget(db, namespace, id, normalized.afterScheduleId)
    }
    const timingChanged = patch.kind !== undefined
        || patch.atTime !== undefined
        || patch.weekdays !== undefined
        || patch.monthDay !== undefined
        || patch.intervalMs !== undefined
        || patch.timezone !== undefined
        || patch.enabled !== undefined
        || patch.triggerType !== undefined
        || patch.afterScheduleId !== undefined
    const nextAt = normalized.triggerType === 'after'
        ? null
        : (timingChanged ? computeNextAt(normalized.timing, now) : existing.nextAt)
    const nextIgnored = patch.ignored !== undefined ? patch.ignored : existing.ignored
    const ignoredAt = nextIgnored
        ? (patch.ignored === true && !existing.ignored ? now : existing.ignoredAt)
        : null

    db.prepare(
        `UPDATE schedules SET
            title = ?, alias = ?, note = ?, kind = ?, at_time = ?, weekdays = ?, month_day = ?,
            interval_ms = ?, timezone = ?, enabled = ?, remind_before_min = ?,
            notify_mode = ?, trigger_type = ?, after_schedule_id = ?,
            run_mode = ?, prompt = ?, target_session_id = ?, workspace = ?,
            description = ?, output_path = ?, valid_until = ?,
            ignored = ?, ignored_at = ?,
            next_at = ?, updated_at = ?
         WHERE id = ? AND namespace = ? AND source = 'manual' AND removed_at IS NULL`
    ).run(
        normalized.title,
        normalized.alias,
        normalized.note,
        normalized.timing.kind,
        normalized.timing.atTime ?? null,
        normalized.timing.weekdays ?? null,
        normalized.timing.monthDay ?? null,
        normalized.timing.intervalMs ?? null,
        normalized.timing.timezone,
        normalized.enabled ? 1 : 0,
        normalized.remindBeforeMin,
        normalized.notifyMode,
        normalized.triggerType,
        normalized.afterScheduleId,
        normalized.runMode,
        normalized.prompt,
        normalized.targetSessionId,
        normalized.workspace,
        normalized.description,
        normalized.outputPath,
        normalized.validUntil,
        nextIgnored ? 1 : 0,
        ignoredAt,
        nextAt,
        now,
        id,
        namespace
    )
    const updated = getSchedule(db, id, namespace)
    if (!updated) return { outcome: 'not-found' }
    return { outcome: 'updated', schedule: updated }
}

export function deleteManualSchedule(
    db: Database,
    id: string,
    namespace: string,
    now: number = Date.now()
): DeleteScheduleResult {
    const existing = getSchedule(db, id, namespace)
    if (!existing || existing.removedAt != null) return { outcome: 'not-found' }
    if (existing.source !== 'manual') return { outcome: 'read-only' }
    db.prepare(
        `UPDATE schedules SET removed_at = ?, updated_at = ?
         WHERE id = ? AND namespace = ? AND source = 'manual' AND removed_at IS NULL`
    ).run(now, now, id, namespace)
    return { outcome: 'deleted' }
}

/** Undo a manual soft delete. Windows rows are collector-owned and not restorable. */
export function restoreManualSchedule(
    db: Database,
    id: string,
    namespace: string,
    now: number = Date.now()
): RestoreScheduleResult {
    const existing = getSchedule(db, id, namespace)
    if (!existing) return { outcome: 'not-found' }
    if (existing.source !== 'manual') return { outcome: 'read-only' }
    if (existing.removedAt == null) return { outcome: 'not-deleted' }
    db.prepare(
        `UPDATE schedules SET removed_at = NULL, updated_at = ?
         WHERE id = ? AND namespace = ? AND source = 'manual' AND removed_at IS NOT NULL`
    ).run(now, id, namespace)
    const restored = getSchedule(db, id, namespace)
    return restored ? { outcome: 'restored', schedule: restored } : { outcome: 'not-found' }
}

function windowsFieldsEqual(
    existing: StoredSchedule,
    item: WindowsScheduleInput,
    normalized: ReturnType<typeof normalizeInput>,
    nextAt: number | null
): boolean {
    return existing.title === normalized.title
        && existing.note === normalized.note
        && existing.kind === normalized.timing.kind
        && existing.atTime === (normalized.timing.atTime ?? null)
        && existing.weekdays === (normalized.timing.weekdays ?? null)
        && existing.monthDay === (normalized.timing.monthDay ?? null)
        && existing.intervalMs === (normalized.timing.intervalMs ?? null)
        && existing.timezone === normalized.timing.timezone
        && existing.enabled === normalized.enabled
        && existing.remindBeforeMin === normalized.remindBeforeMin
        && existing.runMode === 'mirror'
        && existing.prompt === null
        && existing.targetSessionId === null
        && existing.workspace === null
        && existing.description === (item.description != null
            ? (item.description.trim() || null)
            : existing.description)
        && existing.action === (item.action != null
            ? (item.action.trim() || null)
            : existing.action)
        && existing.taskPath === (item.taskPath != null
            ? (item.taskPath.trim() || null)
            : existing.taskPath)
        && existing.taskName === (item.taskName != null
            ? (item.taskName.trim() || null)
            : existing.taskName)
        && existing.runAllowed === (item.runAllowed != null
            ? item.runAllowed
            : existing.runAllowed)
        && existing.logonDelayMs === (item.logonDelayMs ?? existing.logonDelayMs)
        && serializeFollowUp(existing.followUp) === serializeFollowUp(item.followUp)
        && existing.outputPath === (item.outputPath != null
            ? (item.outputPath.trim() || null)
            : existing.outputPath)
        && existing.validUntil === null
        && existing.lastOutputAt === (item.lastOutputAt ?? existing.lastOutputAt)
        && existing.lastOutputCount === (item.lastOutputCount ?? existing.lastOutputCount)
        && existing.nextAt === nextAt
        && existing.lastRunAt === (item.lastRunAt ?? existing.lastRunAt)
        && existing.lastResult === (item.lastResult ?? existing.lastResult)
        && existing.removedAt == null
}

/**
 * Whole-snapshot upsert for the Windows collector. Rows missing from `items`
 * are soft-deleted; unknown fields never reach the store (the route validates
 * with a strict schema). Returns only IDs whose visible fields changed so the
 * route does not emit `schedule-updated` on every 5-minute heartbeat.
 */
export function upsertWindowsSnapshot(
    db: Database,
    namespace: string,
    items: WindowsScheduleInput[],
    now: number = Date.now()
): WindowsSnapshotResult {
    return db.transaction(() => {
        let upserted = 0
        const changedIds: string[] = []
        const finishedRuns: StoredScheduleRun[] = []
        const seen = new Set<string>()

        for (const item of items) {
            const externalId = item.externalId.trim()
            if (!externalId) continue
            seen.add(externalId)
            const normalized = normalizeInput(item)
            const existing = db.prepare(
                `SELECT ${SCHEDULE_COLUMNS} FROM schedules
                 WHERE namespace = ? AND source = 'windows' AND external_id = ?`
            ).get(namespace, externalId) as DbScheduleRow | undefined
            const existingStored = existing ? toStored(existing) : null
            const previousLastRunAt = existingStored?.lastRunAt ?? null
            const nextAt = item.nextAt

            if (existingStored && windowsFieldsEqual(existingStored, item, normalized, nextAt)) {
                upserted += 1
                continue
            }

            const id = existingStored?.id ?? randomUUID()
            db.prepare(
                `INSERT INTO schedules (
                    id, namespace, source, external_id, title, alias, note, kind, at_time,
                    weekdays, month_day, interval_ms, logon_delay_ms, timezone, enabled,
                    remind_before_min, notify_mode, trigger_type, after_schedule_id,
                    run_mode, prompt, target_session_id, workspace, description, action,
                    task_path, task_name, run_allowed, ignored, ignored_at, follow_up,
                    output_path, valid_until, last_output_at, last_output_count,
                    next_at, last_fired_at, last_run_at, last_result, removed_at, updated_at
                 ) VALUES (?, ?, 'windows', ?, ?, NULL, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'failure', 'time', NULL, 'mirror', NULL, NULL, NULL, ?, ?, ?, ?, ?, 0, NULL, ?, ?, NULL, ?, ?, ?, NULL, ?, ?, NULL, ?)
                 ON CONFLICT(namespace, source, external_id) DO UPDATE SET
                    title = excluded.title,
                    note = excluded.note,
                    kind = excluded.kind,
                    at_time = excluded.at_time,
                    weekdays = excluded.weekdays,
                    month_day = excluded.month_day,
                    interval_ms = excluded.interval_ms,
                    logon_delay_ms = COALESCE(excluded.logon_delay_ms, schedules.logon_delay_ms),
                    timezone = excluded.timezone,
                    enabled = excluded.enabled,
                    remind_before_min = excluded.remind_before_min,
                    notify_mode = schedules.notify_mode,
                    -- ignored/ignored_at are user-owned; a snapshot must not revive or hide rows.
                    ignored = schedules.ignored,
                    ignored_at = schedules.ignored_at,
                    -- follow_up is collector-owned: omitted snapshots clear it.
                    follow_up = excluded.follow_up,
                    trigger_type = 'time',
                    after_schedule_id = NULL,
                    run_mode = 'mirror',
                    prompt = NULL,
                    target_session_id = NULL,
                    workspace = NULL,
                    -- alias is user-owned; a collector snapshot must not clear it.
                    alias = schedules.alias,
                    description = COALESCE(excluded.description, schedules.description),
                    action = COALESCE(excluded.action, schedules.action),
                    task_path = COALESCE(excluded.task_path, schedules.task_path),
                    task_name = COALESCE(excluded.task_name, schedules.task_name),
                    run_allowed = COALESCE(excluded.run_allowed, schedules.run_allowed),
                    output_path = COALESCE(excluded.output_path, schedules.output_path),
                    valid_until = NULL,
                    last_output_at = COALESCE(excluded.last_output_at, schedules.last_output_at),
                    last_output_count = COALESCE(excluded.last_output_count, schedules.last_output_count),
                    next_at = excluded.next_at,
                    last_run_at = COALESCE(excluded.last_run_at, schedules.last_run_at),
                    last_result = COALESCE(excluded.last_result, schedules.last_result),
                    removed_at = NULL,
                    updated_at = excluded.updated_at`
            ).run(
                id,
                namespace,
                externalId,
                normalized.title,
                normalized.note,
                normalized.timing.kind,
                normalized.timing.atTime ?? null,
                normalized.timing.weekdays ?? null,
                normalized.timing.monthDay ?? null,
                normalized.timing.intervalMs ?? null,
                item.logonDelayMs ?? null,
                normalized.timing.timezone,
                normalized.enabled ? 1 : 0,
                normalized.remindBeforeMin,
                item.description?.trim() || null,
                item.action?.trim() || null,
                item.taskPath?.trim() || null,
                item.taskName?.trim() || null,
                item.runAllowed == null ? null : (item.runAllowed ? 1 : 0),
                serializeFollowUp(item.followUp),
                item.outputPath?.trim() || null,
                item.lastOutputAt ?? null,
                item.lastOutputCount ?? null,
                nextAt,
                item.lastRunAt ?? null,
                item.lastResult ?? null,
                now
            )
            const currentLastRunAt = item.lastRunAt ?? null
            const previousLastResult = existingStored?.lastResult ?? null
            const outcome = windowsTaskOutcome(item.lastResult)
            // A brand-new collector row has no baseline; recording its
            // historical lastRunAt would fabricate a run on every fresh hub.
            const isNewRun = existingStored != null
                && currentLastRunAt != null
                && (previousLastRunAt == null || currentLastRunAt > previousLastRunAt)
            // Sampled while running (0x41301) and then finished under the same
            // lastRunAt: the first sample was skipped, this one is the result.
            const finishedAfterRunning = existingStored != null
                && currentLastRunAt != null
                && currentLastRunAt === previousLastRunAt
                && previousLastResult === WINDOWS_TASK_RUNNING
                && outcome != null
                && outcome !== 'pending'
            if ((isNewRun || finishedAfterRunning) && outcome != null && outcome !== 'pending') {
                const status = outcome
                const run = insertFinishedScheduleRun(db, {
                    scheduleId: id,
                    namespace,
                    trigger: 'schedule',
                    status,
                    startedAt: currentLastRunAt ?? now,
                    finishedAt: now,
                    sessionId: null,
                    summary: null,
                    error: status === 'failed'
                        ? String(item.lastResult ?? 'unknown')
                        : null
                })
                if (run) finishedRuns.push(run)
            }
            upserted += 1
            changedIds.push(id)
        }

        const missing = db.prepare(
            `SELECT id FROM schedules
             WHERE namespace = ? AND source = 'windows' AND removed_at IS NULL`
        ).all(namespace) as Array<{ id: string }>
        const toRemove = missing
            .map((row) => row.id)
            .filter((id) => {
                const row = getSchedule(db, id, namespace)
                return row?.externalId != null && !seen.has(row.externalId)
            })
        if (toRemove.length > 0) {
            const placeholders = toRemove.map(() => '?').join(', ')
            db.prepare(
                `UPDATE schedules SET removed_at = ?, updated_at = ?
                 WHERE namespace = ? AND source = 'windows' AND id IN (${placeholders})`
            ).run(now, now, namespace, ...toRemove)
            changedIds.push(...toRemove)
        }

        return {
            upserted,
            removed: toRemove.length,
            changedIds: [...new Set(changedIds)],
            finishedRuns
        }
    })()
}

/** Enabled rows due at or before `now`; excludes rows already fired for this dueAt. */
export function listDueSchedules(db: Database, now: number): StoredSchedule[] {
    const rows = db.prepare(
        `SELECT ${SCHEDULE_COLUMNS}
         FROM schedules
         WHERE enabled = 1
           AND removed_at IS NULL
           AND ignored = 0
           AND trigger_type = 'time'
           AND next_at IS NOT NULL
           AND next_at <= ?
           AND (last_fired_at IS NULL OR last_fired_at < next_at)
         ORDER BY next_at ASC, id ASC`
    ).all(now) as DbScheduleRow[]
    return rows.map(toStored)
}

/** Enabled downstream rows chained to finish after `upstreamScheduleId`. */
export function listAfterSchedules(
    db: Database,
    namespace: string,
    upstreamScheduleId: string
): StoredSchedule[] {
    const rows = db.prepare(
        `SELECT ${SCHEDULE_COLUMNS}
         FROM schedules
         WHERE namespace = ?
           AND enabled = 1
           AND removed_at IS NULL
           AND ignored = 0
           AND trigger_type = 'after'
           AND after_schedule_id = ?
         ORDER BY id ASC`
    ).all(namespace, upstreamScheduleId) as DbScheduleRow[]
    return rows.map(toStored)
}

/** All enabled rows across namespaces; the digest groups them itself. */
export function listAllEnabledSchedules(db: Database): StoredSchedule[] {
    const rows = db.prepare(
        `SELECT ${SCHEDULE_COLUMNS}
         FROM schedules
         WHERE enabled = 1 AND removed_at IS NULL
         ORDER BY namespace ASC, next_at ASC, id ASC`
    ).all() as DbScheduleRow[]
    return rows.map(toStored)
}

/**
 * Fire-once CAS. `nextAt` is the recomputed manual occurrence; Windows rows
 * pass null and keep the collector's next_at until the next snapshot.
 */
export function markScheduleFired(
    db: Database,
    id: string,
    firedAt: number,
    nextAt: number | null
): boolean {
    const result = db.prepare(
        `UPDATE schedules SET
            last_fired_at = ?,
            next_at = COALESCE(?, next_at),
            updated_at = ?
         WHERE id = ?
           AND enabled = 1
           AND removed_at IS NULL
           AND next_at IS NOT NULL
           AND next_at <= ?
           AND (last_fired_at IS NULL OR last_fired_at < next_at)`
    ).run(firedAt, nextAt, firedAt, id, firedAt)
    return result.changes > 0
}

/** Mark a missed occurrence without emitting a due event. */
export function markScheduleMissed(
    db: Database,
    id: string,
    missedAt: number,
    nextAt: number | null
): boolean {
    const result = db.prepare(
        `UPDATE schedules SET
            last_fired_at = ?,
            next_at = COALESCE(?, next_at),
            updated_at = ?
         WHERE id = ?
           AND enabled = 1
           AND removed_at IS NULL
           AND next_at IS NOT NULL
           AND next_at <= ?
           AND (last_fired_at IS NULL OR last_fired_at < next_at)`
    ).run(missedAt, nextAt, missedAt, id, missedAt)
    return result.changes > 0
}

/** Persist an auto-recreated routine window so later runs reuse it. */
export function updateScheduleTargetSessionId(
    db: Database,
    scheduleId: string,
    sessionId: string,
    now: number = Date.now()
): void {
    db.prepare(
        `UPDATE schedules SET target_session_id = ?, updated_at = ? WHERE id = ?`
    ).run(sessionId, now, scheduleId)
}

/** Persist the latest output scan on the schedule (manual agent runs). */
export function updateScheduleOutput(
    db: Database,
    scheduleId: string,
    outputAt: number | null,
    outputCount: number | null,
    now: number = outputAt ?? Date.now()
): void {
    db.prepare(
        `UPDATE schedules SET last_output_at = ?, last_output_count = ?, updated_at = ?
         WHERE id = ?`
    ).run(outputAt, outputCount, now, scheduleId)
}

export { timingOf }
