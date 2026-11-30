import type { Database } from 'bun:sqlite'

import type { StoredFileTrigger } from './types'
import {
    deleteFileTrigger,
    getFileTriggerById,
    getFileTriggerBySchedule,
    listEnabledFileTriggers,
    upsertFileTrigger,
    type FileTriggerInput
} from './fileTriggers'

export class FileTriggersStore {
    private readonly db: Database

    constructor(db: Database) {
        this.db = db
    }

    getBySchedule(namespace: string, scheduleId: string): StoredFileTrigger | null {
        return getFileTriggerBySchedule(this.db, namespace, scheduleId)
    }

    getById(namespace: string, id: string): StoredFileTrigger | null {
        return getFileTriggerById(this.db, namespace, id)
    }

    upsert(
        namespace: string,
        scheduleId: string,
        input: FileTriggerInput,
        now?: number
    ): StoredFileTrigger {
        return upsertFileTrigger(this.db, namespace, scheduleId, input, now)
    }

    delete(namespace: string, scheduleId: string): boolean {
        return deleteFileTrigger(this.db, namespace, scheduleId)
    }

    listEnabled(namespace: string): StoredFileTrigger[] {
        return listEnabledFileTriggers(this.db, namespace)
    }
}
