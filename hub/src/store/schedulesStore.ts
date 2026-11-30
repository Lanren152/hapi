import type { Database } from 'bun:sqlite'

import type { StoredSchedule } from './types'
import {
    createManualSchedule,
    deleteManualSchedule,
    getSchedule,
    listAllEnabledSchedules,
    listAfterSchedules,
    listDueSchedules,
    listSchedules,
    markScheduleFired,
    markScheduleMissed,
    restoreManualSchedule,
    updateManualSchedule,
    updateScheduleOutput,
    updateScheduleTargetSessionId,
    upsertWindowsSnapshot,
    type DeleteScheduleResult,
    type ManualScheduleInput,
    type ManualSchedulePatch,
    type RestoreScheduleResult,
    type UpdateScheduleResult,
    type WindowsScheduleInput,
    type WindowsSnapshotResult
} from './schedules'

/** Hub-side schedules store (daily-schedule P1). */
export class SchedulesStore {
    private readonly db: Database

    constructor(db: Database) {
        this.db = db
    }

    list(namespace: string, includeRemoved = false): StoredSchedule[] {
        return listSchedules(this.db, namespace, includeRemoved)
    }

    get(id: string, namespace?: string): StoredSchedule | null {
        return getSchedule(this.db, id, namespace)
    }

    createManual(namespace: string, input: ManualScheduleInput, now?: number): StoredSchedule {
        return createManualSchedule(this.db, namespace, input, now)
    }

    updateManual(
        id: string,
        namespace: string,
        patch: ManualSchedulePatch,
        now?: number
    ): UpdateScheduleResult {
        return updateManualSchedule(this.db, id, namespace, patch, now)
    }

    updateOutput(scheduleId: string, outputAt: number | null, outputCount: number | null): void {
        updateScheduleOutput(this.db, scheduleId, outputAt, outputCount)
    }

    updateTargetSessionId(scheduleId: string, sessionId: string, now?: number): void {
        updateScheduleTargetSessionId(this.db, scheduleId, sessionId, now)
    }

    deleteManual(id: string, namespace: string, now?: number): DeleteScheduleResult {
        return deleteManualSchedule(this.db, id, namespace, now)
    }

    restoreManual(id: string, namespace: string, now?: number): RestoreScheduleResult {
        return restoreManualSchedule(this.db, id, namespace, now)
    }

    upsertWindows(
        namespace: string,
        items: WindowsScheduleInput[],
        now?: number
    ): WindowsSnapshotResult {
        return upsertWindowsSnapshot(this.db, namespace, items, now)
    }

    listDue(now: number): StoredSchedule[] {
        return listDueSchedules(this.db, now)
    }

    listAllEnabled(): StoredSchedule[] {
        return listAllEnabledSchedules(this.db)
    }

    listAfter(namespace: string, upstreamScheduleId: string): StoredSchedule[] {
        return listAfterSchedules(this.db, namespace, upstreamScheduleId)
    }

    markFired(id: string, firedAt: number, nextAt: number | null): boolean {
        return markScheduleFired(this.db, id, firedAt, nextAt)
    }

    markMissed(id: string, missedAt: number, nextAt: number | null): boolean {
        return markScheduleMissed(this.db, id, missedAt, nextAt)
    }
}
