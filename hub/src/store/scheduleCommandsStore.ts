import type { Database } from 'bun:sqlite'

import type {
    ScheduleCommandAction,
    ScheduleCommandPayload,
    ScheduleCommandResult,
    ScheduleCommandStatus,
    StoredScheduleCommand
} from './types'
import {
    claimScheduleCommands,
    createScheduleCommand,
    failStaleScheduleCommands,
    finishScheduleCommand,
    getScheduleCommand,
    listScheduleCommands,
    SCHEDULE_COMMAND_TIMEOUT_MS,
    type ClaimedScheduleCommand,
    type FinishScheduleCommandOutcome
} from './scheduleCommands'

export class ScheduleCommandsStore {
    private readonly db: Database

    constructor(db: Database) {
        this.db = db
    }

    get(id: string, namespace: string): StoredScheduleCommand | null {
        return getScheduleCommand(this.db, id, namespace)
    }

    create(input: {
        namespace: string
        scheduleId: string
        action: ScheduleCommandAction
        payload?: ScheduleCommandPayload | null
        requestedVia: string | null
        now?: number
    }): { command: StoredScheduleCommand; deduped: boolean } {
        return createScheduleCommand(this.db, {
            ...input,
            now: input.now ?? Date.now()
        })
    }

    claim(
        namespace: string,
        status: ScheduleCommandStatus,
        limit: number,
        now: number = Date.now()
    ): ClaimedScheduleCommand[] {
        return claimScheduleCommands(this.db, namespace, status, limit, now)
    }

    finish(input: {
        namespace: string
        id: string
        status: 'done' | 'failed'
        result: ScheduleCommandResult | null
        now?: number
    }): FinishScheduleCommandOutcome {
        return finishScheduleCommand(this.db, {
            ...input,
            now: input.now ?? Date.now()
        })
    }

    failStale(now: number, timeoutMs: number = SCHEDULE_COMMAND_TIMEOUT_MS): StoredScheduleCommand[] {
        return failStaleScheduleCommands(this.db, now, timeoutMs)
    }

    list(scheduleId: string, limit?: number): StoredScheduleCommand[] {
        return listScheduleCommands(this.db, scheduleId, limit)
    }
}
