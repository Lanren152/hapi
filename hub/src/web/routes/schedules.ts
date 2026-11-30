import { Hono, type Context } from 'hono'
import { z } from 'zod'
import type { SyncEngine } from '../../sync/syncEngine'
import { ScheduleTimingError } from '../../sync/scheduleTime'
import {
    ScheduleCreateSchema,
    SchedulePatchSchema
} from '../../sync/scheduleSchemas'
import type { StoredScheduleCommand } from '../../store/types'
import type { WebAppEnv } from '../middleware/auth'
import { requireSyncEngine } from './guards'

const ScheduleCommandCreateSchema = z.discriminatedUnion('action', [
    z.object({ action: z.literal('enable') }).strict(),
    z.object({ action: z.literal('disable') }).strict(),
    z.object({ action: z.literal('run') }).strict(),
    z.object({ action: z.literal('retime'), payload: z.unknown().optional() }).strict()
])

const FileTriggerPutSchema = z.object({
    path: z.string().trim().min(1).max(1024),
    pattern: z.string().trim().min(1).max(200).optional(),
    events: z.array(z.enum(['created', 'modified', 'deleted'])).min(1).optional(),
    debounceMs: z.number().int().min(1000).max(60_000).optional(),
    enabled: z.boolean().optional()
}).strict()

const EVENT_LOG_LEVELS = ['critical', 'error', 'warning', 'information', 'verbose'] as const

const EventTriggerPutSchema = z.object({
    logName: z.string().trim().min(1).max(128).optional(),
    provider: z.string().trim().min(1).max(256).optional(),
    eventId: z.number().int().min(0).max(65_535).optional(),
    level: z.enum(EVENT_LOG_LEVELS).optional(),
    cooldownMs: z.number().int().min(1000).max(3_600_000).optional(),
    enabled: z.boolean().optional()
}).strict()

function commandSummary(command: StoredScheduleCommand) {
    return {
        id: command.id,
        scheduleId: command.scheduleId,
        action: command.action,
        status: command.status,
        createdAt: command.createdAt
    }
}

function timingErrorResponse(c: Context<WebAppEnv>, error: unknown) {
    if (error instanceof ScheduleTimingError) {
        return c.json({ error: error.message }, 400)
    }
    throw error
}

export function createSchedulesRoutes(getSyncEngine: () => SyncEngine | null): Hono<WebAppEnv> {
    const app = new Hono<WebAppEnv>()

    app.get('/schedules', (c) => {
        const engine = requireSyncEngine(c, getSyncEngine)
        if (engine instanceof Response) return engine
        return c.json({
            schedules: engine.listSchedules(c.get('namespace')),
            serverNow: Date.now()
        })
    })

    app.get('/schedules/:id/runs', (c) => {
        const engine = requireSyncEngine(c, getSyncEngine)
        if (engine instanceof Response) return engine
        const rawLimit = c.req.query('limit')
        const limit = rawLimit === undefined ? 20 : Number(rawLimit)
        if (!Number.isFinite(limit) || limit < 1 || limit > 100) {
            return c.json({ error: 'limit must be 1..100' }, 400)
        }
        const runs = engine.listScheduleRuns(c.req.param('id'), c.get('namespace'), Math.trunc(limit))
        if (!runs) return c.json({ error: 'Schedule not found' }, 404)
        return c.json({ runs })
    })

    app.get('/schedules/:id/commands', (c) => {
        const engine = requireSyncEngine(c, getSyncEngine)
        if (engine instanceof Response) return engine
        const rawLimit = c.req.query('limit')
        const limit = rawLimit === undefined ? 20 : Number(rawLimit)
        if (!Number.isFinite(limit) || limit < 1 || limit > 100) {
            return c.json({ error: 'limit must be 1..100' }, 400)
        }
        const commands = engine.listScheduleCommands(
            c.req.param('id'),
            c.get('namespace'),
            Math.trunc(limit)
        )
        if (!commands) return c.json({ error: 'Schedule not found' }, 404)
        return c.json({ commands, serverNow: Date.now() })
    })

    app.post('/schedules/:id/commands', async (c) => {
        const engine = requireSyncEngine(c, getSyncEngine)
        if (engine instanceof Response) return engine
        const json = await c.req.json().catch(() => null)
        const parsed = ScheduleCommandCreateSchema.safeParse(json)
        if (!parsed.success) {
            return c.json({ error: 'Invalid body', issues: parsed.error.issues }, 400)
        }
        const result = engine.createScheduleCommand(
            c.req.param('id'),
            c.get('namespace'),
            parsed.data.action,
            'app',
            parsed.data.action === 'retime' ? parsed.data.payload : undefined
        )
        if (result.outcome === 'not-found') {
            return c.json({ error: 'Schedule not found' }, 404)
        }
        if (result.outcome === 'unsupported-source') {
            return c.json({ error: 'unsupported_source' }, 400)
        }
        if (result.outcome === 'unsupported-kind') {
            return c.json({ error: 'unsupported_kind' }, 400)
        }
        if (result.outcome === 'invalid-payload') {
            return c.json({ error: 'invalid_payload' }, 400)
        }
        return c.json(
            { command: commandSummary(result.command) },
            result.outcome === 'created' ? 201 : 200
        )
    })

    app.post('/schedules/:id/run', (c) => {
        const engine = requireSyncEngine(c, getSyncEngine)
        if (engine instanceof Response) return engine
        const result = engine.runScheduleNow(c.req.param('id'), c.get('namespace'))
        if (result.outcome === 'not-found') return c.json({ error: 'Schedule not found' }, 404)
        if (result.outcome === 'read-only') {
            return c.json({ error: 'Windows schedules are read-only' }, 403)
        }
        if (result.outcome === 'not-agent') {
            return c.json({ error: 'Only agent routines can run now' }, 400)
        }
        if (result.outcome === 'invalid') {
            return c.json({ error: 'Agent routine is missing prompt or targetSessionId' }, 400)
        }
        if (result.outcome === 'running-exists') {
            return c.json({ error: 'A run is already in progress' }, 409)
        }
        return c.json({ run: result.run })
    })

    app.post('/schedules', async (c) => {
        const engine = requireSyncEngine(c, getSyncEngine)
        if (engine instanceof Response) return engine
        const json = await c.req.json().catch(() => null)
        const parsed = ScheduleCreateSchema.safeParse(json)
        if (!parsed.success) {
            return c.json({ error: 'Invalid body', issues: parsed.error.issues }, 400)
        }
        try {
            const schedule = engine.createSchedule(c.get('namespace'), parsed.data)
            return c.json({ schedule })
        } catch (error) {
            return timingErrorResponse(c, error)
        }
    })

    app.patch('/schedules/:id', async (c) => {
        const engine = requireSyncEngine(c, getSyncEngine)
        if (engine instanceof Response) return engine
        const json = await c.req.json().catch(() => null)
        const parsed = SchedulePatchSchema.safeParse(json)
        if (!parsed.success) {
            return c.json({ error: 'Invalid body', issues: parsed.error.issues }, 400)
        }
        const id = c.req.param('id')
        try {
            const result = engine.updateSchedule(id, c.get('namespace'), parsed.data)
            if (result.outcome === 'not-found') {
                return c.json({ error: 'Schedule not found' }, 404)
            }
            if (result.outcome === 'read-only') {
                return c.json({ error: 'Windows schedules are read-only' }, 403)
            }
            return c.json({ schedule: result.schedule })
        } catch (error) {
            return timingErrorResponse(c, error)
        }
    })

    app.get('/schedules/:id/file-trigger', (c) => {
        const engine = requireSyncEngine(c, getSyncEngine)
        if (engine instanceof Response) return engine
        const result = engine.getFileTrigger(c.req.param('id'), c.get('namespace'))
        if (result.outcome === 'not-found') {
            return c.json({ error: 'Schedule not found' }, 404)
        }
        return c.json({ trigger: result.trigger })
    })

    app.put('/schedules/:id/file-trigger', async (c) => {
        const engine = requireSyncEngine(c, getSyncEngine)
        if (engine instanceof Response) return engine
        const json = await c.req.json().catch(() => null)
        const parsed = FileTriggerPutSchema.safeParse(json)
        if (!parsed.success) {
            return c.json({ error: 'Invalid body', issues: parsed.error.issues }, 400)
        }
        const result = engine.putFileTrigger(c.req.param('id'), c.get('namespace'), parsed.data)
        if (result.outcome === 'not-found') {
            return c.json({ error: 'Schedule not found' }, 404)
        }
        if (result.outcome === 'requires-agent') {
            return c.json({ error: 'file_trigger_requires_agent' }, 400)
        }
        return c.json({ trigger: result.trigger })
    })

    app.delete('/schedules/:id/file-trigger', (c) => {
        const engine = requireSyncEngine(c, getSyncEngine)
        if (engine instanceof Response) return engine
        const result = engine.deleteFileTrigger(c.req.param('id'), c.get('namespace'))
        if (result.outcome === 'not-found') {
            return c.json({ error: 'Schedule not found' }, 404)
        }
        return c.json({ ok: true })
    })

    app.get('/schedules/:id/event-trigger', (c) => {
        const engine = requireSyncEngine(c, getSyncEngine)
        if (engine instanceof Response) return engine
        const result = engine.getEventTrigger(c.req.param('id'), c.get('namespace'))
        if (result.outcome === 'not-found') {
            return c.json({ error: 'Schedule not found' }, 404)
        }
        return c.json({ trigger: result.trigger })
    })

    app.put('/schedules/:id/event-trigger', async (c) => {
        const engine = requireSyncEngine(c, getSyncEngine)
        if (engine instanceof Response) return engine
        const json = await c.req.json().catch(() => null)
        const parsed = EventTriggerPutSchema.safeParse(json)
        if (!parsed.success) {
            return c.json({ error: 'Invalid body', issues: parsed.error.issues }, 400)
        }
        const result = engine.putEventTrigger(c.req.param('id'), c.get('namespace'), parsed.data)
        if (result.outcome === 'not-found') {
            return c.json({ error: 'Schedule not found' }, 404)
        }
        if (result.outcome === 'requires-agent') {
            return c.json({ error: 'event_trigger_requires_agent' }, 400)
        }
        return c.json({ trigger: result.trigger })
    })

    app.delete('/schedules/:id/event-trigger', (c) => {
        const engine = requireSyncEngine(c, getSyncEngine)
        if (engine instanceof Response) return engine
        const result = engine.deleteEventTrigger(c.req.param('id'), c.get('namespace'))
        if (result.outcome === 'not-found') {
            return c.json({ error: 'Schedule not found' }, 404)
        }
        return c.json({ ok: true })
    })

    app.post('/schedules/:id/restore', (c) => {
        const engine = requireSyncEngine(c, getSyncEngine)
        if (engine instanceof Response) return engine
        const result = engine.restoreSchedule(c.req.param('id'), c.get('namespace'))
        if (result.outcome === 'not-found') {
            return c.json({ error: 'Schedule not found' }, 404)
        }
        if (result.outcome === 'read-only') {
            return c.json({ error: 'unsupported_source' }, 400)
        }
        if (result.outcome === 'not-deleted') {
            return c.json({ error: 'not_deleted' }, 409)
        }
        return c.json({ schedule: result.schedule })
    })

    app.delete('/schedules/:id', (c) => {
        const engine = requireSyncEngine(c, getSyncEngine)
        if (engine instanceof Response) return engine
        const result = engine.deleteSchedule(c.req.param('id'), c.get('namespace'))
        if (result.outcome === 'not-found') {
            return c.json({ error: 'Schedule not found' }, 404)
        }
        if (result.outcome === 'read-only') {
            return c.json({ error: 'Windows schedules are read-only' }, 403)
        }
        return c.json({ ok: true })
    })

    return app
}
