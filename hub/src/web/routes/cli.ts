import { Hono } from 'hono'
import { z } from 'zod'
import {
    CreateOrLoadMachineRequestSchema,
    CreateOrLoadSessionRequestSchema,
    ClearOpencodeSessionCallbackRequestSchema,
    CursorMigrateToAcpRequestSchema,
    PROTOCOL_VERSION
} from '@hapi/protocol'
import { getConfiguration } from '../../configuration'
import { readSessionSummaryContractEnabled } from '../../config/sessionSummaryContract'
import { constantTimeEquals } from '../../utils/crypto'
import { parseAccessToken } from '../../utils/accessToken'
import { ScheduleTimingError } from '../../sync/scheduleTime'
import { WindowsScheduleSnapshotSchema } from '../../sync/scheduleSchemas'
import { StageSharedFileRequestSchema, stageSharedFile } from './sharedFileStaging'
import type { Machine, Session, SyncEngine } from '../../sync/syncEngine'
import { SessionIdentityConflictError, SessionNotAdoptableError } from '../../store/sessions'

const bearerSchema = z.string().regex(/^Bearer\s+(.+)$/i)

const SCHEDULE_COMMAND_STATUSES = ['pending', 'dispatched', 'done', 'failed'] as const

const ScheduleCommandResultSchema = z.object({
    status: z.enum(['done', 'failed']),
    result: z.object({
        code: z.union([z.string(), z.number()]).optional(),
        message: z.string().max(2000).optional()
    }).strict().nullable().optional()
}).strict()

const FileTriggerFireSchema = z.object({
    event: z.enum(['created', 'modified', 'deleted']),
    path: z.string().trim().min(1).max(1024),
    at: z.number().int().nonnegative()
}).strict()

const EventLogLevelSchema = z.enum([
    'critical', 'error', 'warning', 'information', 'verbose'
])

const EventTriggerFireSchema = z.object({
    logName: z.string().trim().min(1).max(128),
    provider: z.string().trim().min(1).max(256).optional(),
    eventId: z.number().int().min(0).max(65_535),
    level: EventLogLevelSchema.optional(),
    at: z.number().int().nonnegative()
}).strict()

const getMessagesQuerySchema = z.object({
    afterSeq: z.coerce.number().int().min(0),
    limit: z.coerce.number().int().min(1).max(200).optional()
})

type CliEnv = {
    Variables: {
        namespace: string
    }
}

function resolveSessionForNamespace(
    engine: SyncEngine,
    sessionId: string,
    namespace: string
): { ok: true; session: Session; sessionId: string } | { ok: false; status: 403 | 404; error: string } {
    // CLI callers continue with the returned id (e.g. a runner reopen of a merged-away id).
    const access = engine.resolveSessionAccess(sessionId, namespace, { followRedirects: true })
    if (access.ok) {
        return { ok: true, session: access.session, sessionId: access.sessionId }
    }
    return {
        ok: false,
        status: access.reason === 'access-denied' ? 403 : 404,
        error: access.reason === 'access-denied' ? 'Session access denied' : 'Session not found'
    }
}

function resolveMachineForNamespace(
    engine: SyncEngine,
    machineId: string,
    namespace: string
): { ok: true; machine: Machine } | { ok: false; status: 403 | 404; error: string } {
    const machine = engine.getMachineByNamespace(machineId, namespace)
    if (machine) {
        return { ok: true, machine }
    }
    if (engine.getMachine(machineId)) {
        return { ok: false, status: 403, error: 'Machine access denied' }
    }
    return { ok: false, status: 404, error: 'Machine not found' }
}

function clearErrorStatus(code: string): 403 | 404 | 409 | 500 {
    return code === 'access_denied' ? 403
        : code === 'session_not_found' ? 404
            : code === 'clear_unavailable' ? 409
                : 500
}

export function createCliRoutes(getSyncEngine: () => SyncEngine | null): Hono<CliEnv> {
    const app = new Hono<CliEnv>()

    app.use('*', async (c, next) => {
        c.header('X-Hapi-Protocol-Version', String(PROTOCOL_VERSION))

        const raw = c.req.header('authorization')
        if (!raw) {
            return c.json({ error: 'Missing Authorization header' }, 401)
        }

        const parsed = bearerSchema.safeParse(raw)
        if (!parsed.success) {
            return c.json({ error: 'Invalid Authorization header' }, 401)
        }

        const token = parsed.data.replace(/^Bearer\s+/i, '')
        const configuration = getConfiguration()
        const parsedToken = parseAccessToken(token)
        if (!parsedToken || !constantTimeEquals(parsedToken.baseToken, configuration.cliApiToken)) {
            return c.json({ error: 'Invalid token' }, 401)
        }

        c.set('namespace', parsedToken.namespace)
        return await next()
    })

    /**
     * Stage a machine-local file for phone download. The CLI token already
     * proves this caller can read the workspace; this only exposes the file
     * through a 7-day capability URL on the existing shared-files route.
     */
    app.post('/shared-files', async (c) => {
        const json = await c.req.json().catch(() => null)
        const parsed = StageSharedFileRequestSchema.safeParse(json)
        if (!parsed.success) {
            return c.json({ error: 'Invalid body', issues: parsed.error.issues }, 400)
        }
        try {
            const staged = await stageSharedFile(parsed.data)
            return c.json({ success: true, ...staged })
        } catch (error) {
            return c.json({
                success: false,
                error: error instanceof Error ? error.message : 'Failed to stage file'
            }, 400)
        }
    })

    /**
     * Whole-snapshot upsert from the Windows collector. Read-only mirror:
     * only the whitelisted schedule fields are accepted; action/argument
     * strings never enter this route.
     */
    app.put('/schedules/windows', async (c) => {
        const engine = getSyncEngine()
        if (!engine) {
            return c.json({ error: 'Not ready' }, 503)
        }
        const json = await c.req.json().catch(() => null)
        const parsed = WindowsScheduleSnapshotSchema.safeParse(json)
        if (!parsed.success) {
            return c.json({ error: 'Invalid body', issues: parsed.error.issues }, 400)
        }
        try {
            const result = engine.upsertWindowsSchedules(c.get('namespace'), parsed.data.items)
            return c.json({ upserted: result.upserted, removed: result.removed })
        } catch (error) {
            if (error instanceof ScheduleTimingError) {
                return c.json({ error: error.message }, 400)
            }
            throw error
        }
    })

    /**
     * Collector command poll. The namespace comes from the CLI token, never the
     * query string; pending rows are claimed before they are returned.
     */
    app.get('/schedules/commands', (c) => {
        const engine = getSyncEngine()
        if (!engine) {
            return c.json({ error: 'Not ready' }, 503)
        }
        const rawStatus = c.req.query('status') ?? 'pending'
        if (!(SCHEDULE_COMMAND_STATUSES as readonly string[]).includes(rawStatus)) {
            return c.json({ error: 'status must be pending|dispatched|done|failed' }, 400)
        }
        const rawLimit = c.req.query('limit')
        const limit = rawLimit === undefined ? 50 : Number(rawLimit)
        if (!Number.isFinite(limit) || limit < 1 || limit > 100) {
            return c.json({ error: 'limit must be 1..100' }, 400)
        }
        const commands = engine.claimScheduleCommands(
            c.get('namespace'),
            rawStatus as typeof SCHEDULE_COMMAND_STATUSES[number],
            Math.trunc(limit)
        )
        return c.json({ commands })
    })

    app.post('/schedules/commands/:id/result', async (c) => {
        const engine = getSyncEngine()
        if (!engine) {
            return c.json({ error: 'Not ready' }, 503)
        }
        const json = await c.req.json().catch(() => null)
        const parsed = ScheduleCommandResultSchema.safeParse(json)
        if (!parsed.success) {
            return c.json({ error: 'Invalid body', issues: parsed.error.issues }, 400)
        }
        const outcome = engine.finishScheduleCommand(
            c.get('namespace'),
            c.req.param('id'),
            parsed.data.status,
            parsed.data.result ?? null
        )
        if (outcome.outcome === 'not-found') {
            return c.json({ error: 'Command not found' }, 404)
        }
        return c.json({ command: outcome.command })
    })

    app.get('/file-triggers', (c) => {
        const engine = getSyncEngine()
        if (!engine) {
            return c.json({ error: 'Not ready' }, 503)
        }
        const triggers = engine.listFileTriggers(c.get('namespace')).map((trigger) => ({
            id: trigger.id,
            scheduleId: trigger.scheduleId,
            path: trigger.path,
            pattern: trigger.pattern,
            events: trigger.events,
            debounceMs: trigger.debounceMs,
            updatedAt: trigger.updatedAt
        }))
        return c.json({ triggers })
    })

    app.post('/file-triggers/:id/trigger', async (c) => {
        const engine = getSyncEngine()
        if (!engine) {
            return c.json({ error: 'Not ready' }, 503)
        }
        const json = await c.req.json().catch(() => null)
        const parsed = FileTriggerFireSchema.safeParse(json)
        if (!parsed.success) {
            return c.json({ error: 'Invalid body', issues: parsed.error.issues }, 400)
        }
        // `path` and `at` are transport metadata only; execution is bound to
        // the trigger's configured schedule id.
        const result = engine.triggerFileTrigger(
            c.req.param('id'),
            c.get('namespace'),
            parsed.data.event
        )
        if (result.outcome === 'not-found') {
            return c.json({ outcome: 'not-found' }, 404)
        }
        if (result.outcome === 'invalid') {
            return c.json({ outcome: 'invalid' }, 400)
        }
        if (result.outcome === 'not-agent') {
            return c.json({ outcome: 'not-agent' }, 400)
        }
        if (result.outcome === 'running-exists') {
            return c.json({ outcome: 'running-exists' }, 409)
        }
        return c.json({ outcome: 'started', run: result.run })
    })

    app.get('/event-triggers', (c) => {
        const engine = getSyncEngine()
        if (!engine) {
            return c.json({ error: 'Not ready' }, 503)
        }
        const triggers = engine.listEventTriggers(c.get('namespace')).map((trigger) => ({
            id: trigger.id,
            scheduleId: trigger.scheduleId,
            logName: trigger.logName,
            provider: trigger.provider,
            eventId: trigger.eventId,
            level: trigger.level,
            cooldownMs: trigger.cooldownMs,
            updatedAt: trigger.updatedAt
        }))
        return c.json({ triggers })
    })

    app.post('/event-triggers/:id/trigger', async (c) => {
        const engine = getSyncEngine()
        if (!engine) {
            return c.json({ error: 'Not ready' }, 503)
        }
        const json = await c.req.json().catch(() => null)
        const parsed = EventTriggerFireSchema.safeParse(json)
        if (!parsed.success) {
            return c.json({ error: 'Invalid body', issues: parsed.error.issues }, 400)
        }
        // `at` is transport metadata only; execution is bound to the trigger's
        // configured schedule id.
        const result = engine.triggerEventTrigger(
            c.req.param('id'),
            c.get('namespace'),
            {
                logName: parsed.data.logName,
                ...(parsed.data.provider !== undefined ? { provider: parsed.data.provider } : {}),
                eventId: parsed.data.eventId,
                ...(parsed.data.level !== undefined ? { level: parsed.data.level } : {})
            }
        )
        if (result.outcome === 'not-found') {
            return c.json({ outcome: 'not-found' }, 404)
        }
        if (result.outcome === 'invalid') {
            return c.json({ outcome: 'invalid' }, 400)
        }
        if (result.outcome === 'not-agent') {
            return c.json({ outcome: 'not-agent' }, 400)
        }
        if (result.outcome === 'running-exists') {
            return c.json({ outcome: 'running-exists' }, 409)
        }
        return c.json({ outcome: 'started', run: result.run })
    })

    app.post('/sessions', async (c) => {
        const engine = getSyncEngine()
        if (!engine) {
            return c.json({ error: 'Not ready' }, 503)
        }
        const json = await c.req.json().catch(() => null)
        const parsed = CreateOrLoadSessionRequestSchema.safeParse(json)
        if (!parsed.success) {
            return c.json({ error: 'Invalid body' }, 400)
        }

        const namespace = c.get('namespace')
        const machineInput = parsed.data.machine
        if (machineInput) {
            const existingMachine = engine.getMachine(machineInput.id)
            if (existingMachine && existingMachine.namespace !== namespace) {
                return c.json({ error: 'Machine access denied' }, 403)
            }
            engine.getOrCreateMachine(
                machineInput.id,
                machineInput.metadata,
                machineInput.runnerState ?? null,
                namespace
            )
        }

        try {
            const session = parsed.data.adopt === true && parsed.data.id
                ? engine.adoptPreallocatedSession(
                    parsed.data.id,
                    parsed.data.tag,
                    parsed.data.metadata,
                    parsed.data.agentState ?? null,
                    namespace,
                    parsed.data.model,
                    parsed.data.effort,
                    parsed.data.modelReasoningEffort
                )
                : engine.getOrCreateSession(
                    parsed.data.tag,
                    parsed.data.metadata,
                    parsed.data.agentState ?? null,
                    namespace,
                    parsed.data.model,
                    parsed.data.effort,
                    parsed.data.modelReasoningEffort,
                    parsed.data.id
                )
            const sessionSummaryContract = await readSessionSummaryContractEnabled(
                getConfiguration().dataDir
            )
            return c.json({ session, sessionSummaryContract })
        } catch (error) {
            if (error instanceof SessionIdentityConflictError) {
                return c.json({ error: error.message }, 409)
            }
            if (error instanceof SessionNotAdoptableError) {
                const status = error.message === 'Session not found' ? 404 : 409
                return c.json({ error: error.message }, status)
            }
            throw error
        }
    })

    app.get('/sessions/resumable', (c) => {
        const engine = getSyncEngine()
        if (!engine) {
            return c.json({ error: 'Not ready' }, 503)
        }

        const namespace = c.get('namespace')
        const machineId = c.req.query('machineId') || undefined
        const sessions = engine.listLocalResumableSessions(namespace, { machineId })
        return c.json({ sessions })
    })

    // Registered before `/sessions/:id/*` so the literal segment wins.
    app.get('/sessions/resume-target-by-agent', (c) => {
        const engine = getSyncEngine()
        if (!engine) {
            return c.json({ error: 'Not ready' }, 503)
        }

        const flavor = c.req.query('flavor')
        const agentSessionId = c.req.query('agentSessionId')?.trim()
        if (flavor !== 'claude' || !agentSessionId) {
            return c.json({ error: 'Invalid query' }, 400)
        }

        const namespace = c.get('namespace')
        const machineId = c.req.query('machineId') || undefined
        const result = engine.resolveLocalResumeTargetByAgentSessionId(agentSessionId, namespace, { machineId })
        if (result.type === 'error') {
            return c.json({ error: result.message, code: result.code }, 409)
        }
        return c.json({ target: result.target, historical: result.historical })
    })

    app.get('/sessions/:id/resume-target', (c) => {
        const engine = getSyncEngine()
        if (!engine) {
            return c.json({ error: 'Not ready' }, 503)
        }

        const namespace = c.get('namespace')
        const result = engine.resolveLocalResumeTarget(c.req.param('id'), namespace)
        if (result.type === 'error') {
            const status = result.code === 'access_denied' ? 403
                : result.code === 'session_not_found' ? 404
                    : 409
            return c.json({ error: result.message, code: result.code }, status)
        }

        return c.json({ target: result.target })
    })

    app.post('/sessions/:id/prepare-local-resume', async (c) => {
        const engine = getSyncEngine()
        if (!engine) {
            return c.json({ error: 'Not ready' }, 503)
        }

        const namespace = c.get('namespace')
        let result: Awaited<ReturnType<SyncEngine['prepareLocalResume']>>
        try {
            result = await engine.prepareLocalResume(c.req.param('id'), namespace)
        } catch (error) {
            return c.json({ error: error instanceof Error ? error.message : 'Failed to prepare session', code: 'prepare_failed' }, 409)
        }
        if (result.type === 'error') {
            const status = result.code === 'access_denied' ? 403
                : result.code === 'session_not_found' ? 404
                    : 409
            return c.json({ error: result.message, code: result.code }, status)
        }
        return c.json({ ok: true, revived: result.revived })
    })

    app.post('/sessions/:id/handoff-local', async (c) => {
        const engine = getSyncEngine()
        if (!engine) {
            return c.json({ error: 'Not ready' }, 503)
        }

        const namespace = c.get('namespace')
        const result = await engine.handoffSessionToLocal(c.req.param('id'), namespace)
        if (result.type === 'error') {
            const status = result.code === 'access_denied' ? 403
                : result.code === 'session_not_found' ? 404
                    : result.code === 'already_local' || result.code === 'control_mode_not_applicable' ? 409
                        : 500
            return c.json({ error: result.message, code: result.code }, status)
        }

        return c.json({ ok: true })
    })

    app.post('/sessions/:id/clear-opencode', async (c) => {
        const engine = getSyncEngine()
        if (!engine) {
            return c.json({ error: 'Not ready' }, 503)
        }

        const result = await engine.clearOpenCodeSession(c.req.param('id'), c.get('namespace'))
        if (result.type === 'error') {
            const status = result.code === 'access_denied' ? 403
                : result.code === 'session_not_found' ? 404
                    : result.code === 'clear_unavailable' ? 409
                        : 500
            return c.json({ error: result.message, code: result.code }, status)
        }
        return c.json({ ok: true, sessionId: result.sessionId })
    })

    app.post('/sessions/:id/clear-opencode/reserve', (c) => {
        const engine = getSyncEngine()
        if (!engine) return c.json({ error: 'Not ready' }, 503)
        const result = engine.reserveOpenCodeClearSession(c.req.param('id'), c.get('namespace'))
        if (result.type === 'error') {
            const status = result.code === 'access_denied' ? 403 : result.code === 'session_not_found' ? 404 : result.code === 'clear_unavailable' ? 409 : 500
            return c.json({ error: result.message, code: result.code }, status)
        }
        return c.json({ ok: true, sessionId: result.sessionId })
    })

    app.post('/sessions/:id/clear-opencode/abort', async (c) => {
        const engine = getSyncEngine()
        if (!engine) return c.json({ error: 'Not ready' }, 503)
        const parsed = ClearOpencodeSessionCallbackRequestSchema.safeParse(await c.req.json().catch(() => null))
        if (!parsed.success) return c.json({ error: 'Invalid clear callback request' }, 400)
        const result = engine.abortOpenCodeClearSession(c.req.param('id'), c.get('namespace'), parsed.data.replacementSessionId)
        if (result.type === 'error') return c.json({ error: result.message, code: result.code }, clearErrorStatus(result.code))
        return c.json({ ok: true, sessionId: result.sessionId })
    })

    app.post('/sessions/:id/clear-opencode/confirm-cleanup', async (c) => {
        const engine = getSyncEngine()
        if (!engine) return c.json({ error: 'Not ready' }, 503)
        const parsed = ClearOpencodeSessionCallbackRequestSchema.safeParse(await c.req.json().catch(() => null))
        if (!parsed.success) return c.json({ error: 'Invalid clear callback request' }, 400)
        const result = engine.confirmOpenCodeClearCleanup(c.req.param('id'), c.get('namespace'), parsed.data.replacementSessionId)
        if (result.type === 'error') return c.json({ error: result.message, code: result.code }, clearErrorStatus(result.code))
        return c.json({ ok: true, sessionId: result.sessionId })
    })

    app.get('/sessions/:id', async (c) => {
        const engine = getSyncEngine()
        if (!engine) {
            return c.json({ error: 'Not ready' }, 503)
        }
        const sessionId = c.req.param('id')
        const namespace = c.get('namespace')
        const resolved = resolveSessionForNamespace(engine, sessionId, namespace)
        if (!resolved.ok) {
            return c.json({ error: resolved.error }, resolved.status)
        }
        const sessionSummaryContract = await readSessionSummaryContractEnabled(
            getConfiguration().dataDir
        )
        return c.json({ session: resolved.session, sessionSummaryContract })
    })

    app.get('/sessions/:id/messages', (c) => {
        const engine = getSyncEngine()
        if (!engine) {
            return c.json({ error: 'Not ready' }, 503)
        }
        const sessionId = c.req.param('id')
        const namespace = c.get('namespace')
        const resolved = resolveSessionForNamespace(engine, sessionId, namespace)
        if (!resolved.ok) {
            return c.json({ error: resolved.error }, resolved.status)
        }

        const parsed = getMessagesQuerySchema.safeParse(c.req.query())
        if (!parsed.success) {
            return c.json({ error: 'Invalid query' }, 400)
        }

        const limit = parsed.data.limit ?? 200
        // Future-scheduled rows are excluded from CLI backfill — see
        // messages.ts:getDeliverableMessagesAfter for the rationale.  The
        // mature-scan path (releaseMatureScheduledMessages) is the sole
        // emit channel for scheduled rows.
        const messages = engine.getDeliverableMessagesAfter(resolved.sessionId, {
            afterSeq: parsed.data.afterSeq,
            limit,
            now: Date.now()
        })
        return c.json({ messages })
    })

    app.post('/sessions/:id/migrate-to-acp', async (c) => {
        const engine = getSyncEngine()
        if (!engine) {
            return c.json({ error: 'Not ready' }, 503)
        }
        const sessionId = c.req.param('id')
        const namespace = c.get('namespace')
        const resolved = resolveSessionForNamespace(engine, sessionId, namespace)
        if (!resolved.ok) {
            return c.json({ error: resolved.error }, resolved.status)
        }
        // Codex #34 P2 (round 13): mirror the sessions.ts route hardening —
        // distinguish "no body" from "malformed JSON". A silent fallback to
        // {} would run the migration with destructive defaults even when
        // the operator's intended body was mangled in transit.
        const rawBody = await c.req.text()
        let body: unknown = {}
        if (rawBody.trim().length > 0) {
            try {
                body = JSON.parse(rawBody)
            } catch {
                return c.json({ error: 'Invalid JSON body' }, 400)
            }
        }
        const parsed = CursorMigrateToAcpRequestSchema.safeParse(body ?? {})
        if (!parsed.success) {
            return c.json({ error: 'Invalid body', issues: parsed.error.issues }, 400)
        }
        const outcome = await engine.migrateLegacyCursorSession(resolved.sessionId, namespace, parsed.data)
        const status = outcome.ok ? 200
            : outcome.reason === 'already_acp' || outcome.reason === 'not_cursor_session' || outcome.reason === 'no_cursor_session_id' ? 409
                : outcome.reason === 'running_refused' ? 409
                    : outcome.reason === 'target_already_exists' ? 409
                        : outcome.reason === 'no_legacy_store_on_disk' ? 404
                            : 500
        return c.json(outcome, status)
    })

    app.post('/machines', async (c) => {
        const engine = getSyncEngine()
        if (!engine) {
            return c.json({ error: 'Not ready' }, 503)
        }
        const json = await c.req.json().catch(() => null)
        const parsed = CreateOrLoadMachineRequestSchema.safeParse(json)
        if (!parsed.success) {
            return c.json({ error: 'Invalid body' }, 400)
        }

        const namespace = c.get('namespace')
        const existing = engine.getMachine(parsed.data.id)
        if (existing && existing.namespace !== namespace) {
            return c.json({ error: 'Machine access denied' }, 403)
        }
        const machine = engine.getOrCreateMachine(parsed.data.id, parsed.data.metadata, parsed.data.runnerState ?? null, namespace)
        return c.json({ machine })
    })

    app.get('/machines/:id', (c) => {
        const engine = getSyncEngine()
        if (!engine) {
            return c.json({ error: 'Not ready' }, 503)
        }
        const machineId = c.req.param('id')
        const namespace = c.get('namespace')
        const resolved = resolveMachineForNamespace(engine, machineId, namespace)
        if (!resolved.ok) {
            return c.json({ error: resolved.error }, resolved.status)
        }
        return c.json({ machine: resolved.machine })
    })

    return app
}
