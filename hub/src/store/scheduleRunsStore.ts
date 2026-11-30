import type { Database } from 'bun:sqlite'

import type { StoredScheduleRun } from './types'
import {
    countRecentScheduleFailures,
    failAllRunningScheduleRuns,
    failStaleScheduleRuns,
    finishScheduleRun,
    getRunningScheduleRun,
    getScheduleRun,
    hasScheduleRunTriggeredBy,
    insertFinishedScheduleRun,
    listScheduleRuns,
    startScheduleRun,
    updateScheduleRunSession,
    type FinishScheduleRunFields,
    type RecentFailureCounts,
    type ScheduleRunTrigger
} from './scheduleRuns'

export class ScheduleRunsStore {
    private readonly db: Database

    constructor(db: Database) {
        this.db = db
    }

    get(id: string): StoredScheduleRun | null {
        return getScheduleRun(this.db, id)
    }

    getRunning(scheduleId: string): StoredScheduleRun | null {
        return getRunningScheduleRun(this.db, scheduleId)
    }

    start(input: {
        scheduleId: string
        namespace: string
        trigger: ScheduleRunTrigger
        startedAt: number
        sessionId?: string | null
        triggeredByRunId?: string | null
    }): StoredScheduleRun | null {
        return startScheduleRun(this.db, input)
    }

    insertFinished(input: {
        scheduleId: string
        namespace: string
        trigger: ScheduleRunTrigger
        status: 'success' | 'failed' | 'timeout'
        startedAt: number
        finishedAt: number
        sessionId?: string | null
        summary?: string | null
        outputCount?: number | null
        outputLatestAt?: number | null
        error?: string | null
        triggeredByRunId?: string | null
    }): StoredScheduleRun | null {
        return insertFinishedScheduleRun(this.db, input)
    }

    hasTriggeredBy(scheduleId: string, triggeredByRunId: string): boolean {
        return hasScheduleRunTriggeredBy(this.db, scheduleId, triggeredByRunId)
    }

    countRecentFailures(namespace: string, since: number): RecentFailureCounts {
        return countRecentScheduleFailures(this.db, namespace, since)
    }

    finish(id: string, fields: FinishScheduleRunFields): StoredScheduleRun | null {
        return finishScheduleRun(this.db, id, fields)
    }

    updateSession(id: string, sessionId: string): void {
        updateScheduleRunSession(this.db, id, sessionId)
    }

    list(scheduleId: string, limit?: number): StoredScheduleRun[] {
        return listScheduleRuns(this.db, scheduleId, limit)
    }

    failStale(now: number, timeoutMs: number): StoredScheduleRun[] {
        return failStaleScheduleRuns(this.db, now, timeoutMs)
    }

    failAllRunning(now: number, error = 'interrupted'): StoredScheduleRun[] {
        return failAllRunningScheduleRuns(this.db, now, error)
    }
}
