import type { Database } from 'bun:sqlite'

import type { StoredEventTrigger } from './types'
import {
    deleteEventTrigger,
    getEventTriggerById,
    getEventTriggerBySchedule,
    listEnabledEventTriggers,
    upsertEventTrigger,
    type EventTriggerInput
} from './eventTriggers'

export class EventTriggersStore {
    private readonly db: Database

    constructor(db: Database) {
        this.db = db
    }

    getBySchedule(namespace: string, scheduleId: string): StoredEventTrigger | null {
        return getEventTriggerBySchedule(this.db, namespace, scheduleId)
    }

    getById(namespace: string, id: string): StoredEventTrigger | null {
        return getEventTriggerById(this.db, namespace, id)
    }

    upsert(
        namespace: string,
        scheduleId: string,
        input: EventTriggerInput,
        now?: number
    ): StoredEventTrigger {
        return upsertEventTrigger(this.db, namespace, scheduleId, input, now)
    }

    delete(namespace: string, scheduleId: string): boolean {
        return deleteEventTrigger(this.db, namespace, scheduleId)
    }

    listEnabled(namespace: string): StoredEventTrigger[] {
        return listEnabledEventTriggers(this.db, namespace)
    }
}
