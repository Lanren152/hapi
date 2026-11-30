import { describe, expect, it } from 'bun:test'
import { Hono } from 'hono'
import type { RoutineResult } from '@hapi/protocol/routineResult'
import type { SyncEngine } from '../../sync/syncEngine'
import { ScheduleTimingError } from '../../sync/scheduleTime'
import type { StoredSchedule } from '../../store/types'
import type { WebAppEnv } from '../middleware/auth'
import { createSchedulesRoutes } from './schedules'

const BASE: StoredSchedule = {
    id: 'schedule-1',
    namespace: 'default',
    source: 'manual',
    externalId: null,
    title: '吃药',
    alias: '每天吃药',
    note: null,
    kind: 'daily',
    atTime: '09:00',
    weekdays: null,
    monthDay: null,
    intervalMs: null,
    logonDelayMs: null,
    timezone: 'Asia/Shanghai',
    enabled: true,
    remindBeforeMin: 0,
    nextAt: 1,
    lastFiredAt: null,
    lastRunAt: null,
    lastResult: null,
    removedAt: null,
    updatedAt: 1,
    runMode: 'reminder',
    notifyMode: 'always',
    triggerType: 'time',
    afterScheduleId: null,
    prompt: null,
    targetSessionId: null,
    workspace: null,
    description: null,
    action: null,
    taskPath: null,
    taskName: null,
    runAllowed: null,
    followUp: null,
    ignored: false,
    ignoredAt: null,
    outputPath: null,
    validUntil: null,
    lastOutputAt: null,
    lastOutputCount: null
}

function createApp(engine: Partial<SyncEngine>, namespace = 'default') {
    const app = new Hono<WebAppEnv>()
    app.use('*', async (c, next) => {
        c.set('namespace', namespace)
        await next()
    })
    app.route('/api', createSchedulesRoutes(() => engine as SyncEngine))
    return app
}

describe('schedules REST routes', () => {
    it('lists schedules with serverNow', async () => {
        const app = createApp({
            listSchedules: () => [BASE]
        })
        const response = await app.request('http://localhost/api/schedules')
        expect(response.status).toBe(200)
        const body = await response.json() as { schedules: StoredSchedule[]; serverNow: number }
        expect(body.schedules).toEqual([BASE])
        expect(body.serverNow).toBeGreaterThan(0)
    })

    it('returns parsed followUp on the list', async () => {
        const followUp = {
            reviewBatches: 2,
            reviewItems: 5,
            reviewLatestAt: 1_700_000_000_000,
            fillPending: 1,
            fillLatestAt: null,
            recentOutputs: [
                { name: 'report.html', modifiedAt: 1_700_000_000_000, size: 2048 },
                { name: 'summary.md', modifiedAt: 1_700_000_100_000, size: 512 }
            ]
        }
        const app = createApp({
            listSchedules: () => [{ ...BASE, source: 'windows', followUp }]
        })
        const response = await app.request('http://localhost/api/schedules')
        expect(response.status).toBe(200)
        const body = await response.json() as { schedules: StoredSchedule[] }
        expect(body.schedules[0]?.followUp).toEqual(followUp)
    })

    it('creates a manual schedule and rejects invalid bodies', async () => {
        let created: unknown = null
        const app = createApp({
            createSchedule: (_namespace, input) => {
                created = input
                return BASE
            }
        })

        const ok = await app.request('http://localhost/api/schedules', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({
                title: '吃药',
                kind: 'daily',
                atTime: '09:00',
                timezone: 'Asia/Shanghai'
            })
        })
        expect(ok.status).toBe(200)
        expect((await ok.json() as { schedule: StoredSchedule }).schedule.id).toBe(BASE.id)
        expect(created).toMatchObject({ title: '吃药', kind: 'daily', atTime: '09:00' })

        const invalid = await app.request('http://localhost/api/schedules', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ title: '坏', kind: 'daily', atTime: '25:00', timezone: 'Asia/Shanghai' })
        })
        expect(invalid.status).toBe(400)

        const readOnlyKind = await app.request('http://localhost/api/schedules', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ title: '只读', kind: 'logon', timezone: 'Asia/Shanghai' })
        })
        expect(readOnlyKind.status).toBe(400)

        const unknown = await app.request('http://localhost/api/schedules', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({
                title: '坏',
                kind: 'daily',
                atTime: '09:00',
                timezone: 'Asia/Shanghai',
                execute: 'rm -rf /'
            })
        })
        expect(unknown.status).toBe(400)
    })

    it('maps agent validation failures to 400', async () => {
        const app = createApp({
            createSchedule: () => {
                throw new ScheduleTimingError('agent routines require a prompt')
            }
        })
        const response = await app.request('http://localhost/api/schedules', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({
                title: 'agent',
                kind: 'daily',
                atTime: '09:00',
                timezone: 'Asia/Shanghai',
                runMode: 'agent'
            })
        })
        expect(response.status).toBe(400)
    })

    it('maps Windows read-only and missing rows', async () => {
        const app = createApp({
            updateSchedule: () => ({ outcome: 'read-only' }),
            deleteSchedule: () => ({ outcome: 'not-found' })
        })
        const patch = await app.request('http://localhost/api/schedules/schedule-1', {
            method: 'PATCH',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ title: 'x' })
        })
        expect(patch.status).toBe(403)
        const del = await app.request('http://localhost/api/schedules/schedule-1', { method: 'DELETE' })
        expect(del.status).toBe(404)
    })

    it('allows a Windows row alias-only patch but still rejects timing edits', async () => {
        const app = createApp({
            updateSchedule: (_id, _ns, patch) => {
                const keys = Object.keys(patch)
                if (keys.length === 1 && keys[0] === 'alias') {
                    return { outcome: 'updated', schedule: { ...BASE, source: 'windows', alias: patch.alias ?? null } }
                }
                return { outcome: 'read-only' }
            }
        })
        const alias = await app.request('http://localhost/api/schedules/schedule-1', {
            method: 'PATCH',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ alias: '抖音监控' })
        })
        expect(alias.status).toBe(200)
        expect((await alias.json() as { schedule: StoredSchedule }).schedule.alias).toBe('抖音监控')

        const timing = await app.request('http://localhost/api/schedules/schedule-1', {
            method: 'PATCH',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ atTime: '10:00' })
        })
        expect(timing.status).toBe(403)
    })

    it('forwards notification tiers and after-chain fields', async () => {
        let created: unknown = null
        const app = createApp({
            createSchedule: (_namespace, input) => {
                created = input
                return BASE
            }
        })
        const ok = await app.request('http://localhost/api/schedules', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({
                title: '下游',
                kind: 'daily',
                atTime: '09:00',
                timezone: 'Asia/Shanghai',
                runMode: 'agent',
                prompt: '处理 {{upstream.title}}',
                targetSessionId: 'session-1',
                notifyMode: 'digest',
                triggerType: 'after',
                afterScheduleId: 'schedule-0'
            })
        })
        expect(ok.status).toBe(200)
        expect(created).toMatchObject({
            notifyMode: 'digest',
            triggerType: 'after',
            afterScheduleId: 'schedule-0'
        })

        const invalid = await app.request('http://localhost/api/schedules', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({
                title: '坏档位',
                kind: 'daily',
                atTime: '09:00',
                timezone: 'Asia/Shanghai',
                notifyMode: 'loud'
            })
        })
        expect(invalid.status).toBe(400)
    })

    it('queues Windows commands and maps dedupe/unsupported outcomes', async () => {
        const command = {
            id: 'command-1',
            namespace: 'default',
            scheduleId: 'schedule-1',
            action: 'run' as const,
            status: 'pending' as const,
            requestedVia: 'app',
            payload: null,
            createdAt: 1,
            dispatchedAt: null,
            finishedAt: null,
            result: null
        }
        let received: unknown = null
        const app = createApp({
            createScheduleCommand: (_id, _namespace, action) => {
                received = action
                return { outcome: 'created', command }
            },
            listScheduleCommands: () => [command]
        })

        const created = await app.request('http://localhost/api/schedules/schedule-1/commands', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ action: 'run' })
        })
        expect(created.status).toBe(201)
        expect(received).toBe('run')
        expect(await created.json()).toEqual({
            command: {
                id: 'command-1',
                scheduleId: 'schedule-1',
                action: 'run',
                status: 'pending',
                createdAt: 1
            }
        })

        const existingApp = createApp({
            createScheduleCommand: () => ({ outcome: 'existing', command })
        })
        const deduped = await existingApp.request('http://localhost/api/schedules/schedule-1/commands', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ action: 'run' })
        })
        expect(deduped.status).toBe(200)

        const unsupported = await createApp({
            createScheduleCommand: () => ({ outcome: 'unsupported-source' })
        }).request('http://localhost/api/schedules/schedule-1/commands', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ action: 'enable' })
        })
        expect(unsupported.status).toBe(400)
        expect(await unsupported.json()).toEqual({ error: 'unsupported_source' })

        const missing = await createApp({
            createScheduleCommand: () => ({ outcome: 'not-found' })
        }).request('http://localhost/api/schedules/schedule-1/commands', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ action: 'run' })
        })
        expect(missing.status).toBe(404)

        const invalid = await app.request('http://localhost/api/schedules/schedule-1/commands', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ action: 'restart' })
        })
        expect(invalid.status).toBe(400)

        const list = await app.request('http://localhost/api/schedules/schedule-1/commands?limit=5')
        expect(list.status).toBe(200)
        const body = await list.json() as { commands: unknown[]; serverNow: number }
        expect(body.commands).toHaveLength(1)
        expect(body.serverNow).toBeGreaterThan(0)
    })

    it('manages file triggers with validation and the agent guard', async () => {
        const trigger = {
            id: 'trigger-1',
            namespace: 'default',
            scheduleId: 'schedule-1',
            path: '/data/inbox',
            pattern: '*',
            events: ['created' as const],
            debounceMs: 5000,
            enabled: true,
            createdAt: 1,
            updatedAt: 2
        }
        let received: unknown = null
        const app = createApp({
            getFileTrigger: () => ({ outcome: 'ok', trigger }),
            putFileTrigger: (_id, _namespace, input) => {
                received = input
                return { outcome: 'saved', trigger }
            },
            deleteFileTrigger: () => ({ outcome: 'deleted' })
        })

        const read = await app.request('http://localhost/api/schedules/schedule-1/file-trigger')
        expect(read.status).toBe(200)
        expect(await read.json()).toEqual({ trigger })

        const put = await app.request('http://localhost/api/schedules/schedule-1/file-trigger', {
            method: 'PUT',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ path: '/data/inbox' })
        })
        expect(put.status).toBe(200)
        expect(received).toEqual({ path: '/data/inbox' })

        const invalidBodies = [
            { path: '' },
            { path: `/${'x'.repeat(1024)}` },
            { path: '/x', pattern: 'x'.repeat(201) },
            { path: '/x', events: [] },
            { path: '/x', events: ['opened'] },
            { path: '/x', debounceMs: 999 },
            { path: '/x', debounceMs: 60_001 },
            { path: '/x', extra: true }
        ]
        for (const body of invalidBodies) {
            const response = await app.request('http://localhost/api/schedules/schedule-1/file-trigger', {
                method: 'PUT',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify(body)
            })
            expect(response.status).toBe(400)
        }

        const requiresAgent = await createApp({
            putFileTrigger: () => ({ outcome: 'requires-agent' })
        }).request('http://localhost/api/schedules/schedule-1/file-trigger', {
            method: 'PUT',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ path: '/x' })
        })
        expect(requiresAgent.status).toBe(400)
        expect(await requiresAgent.json()).toEqual({ error: 'file_trigger_requires_agent' })

        const missing = await createApp({
            getFileTrigger: () => ({ outcome: 'not-found' }),
            putFileTrigger: () => ({ outcome: 'not-found' }),
            deleteFileTrigger: () => ({ outcome: 'not-found' })
        })
        expect((await missing.request('http://localhost/api/schedules/schedule-1/file-trigger')).status)
            .toBe(404)
        expect((await missing.request('http://localhost/api/schedules/schedule-1/file-trigger', {
            method: 'PUT',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ path: '/x' })
        })).status).toBe(404)
        expect((await missing.request('http://localhost/api/schedules/schedule-1/file-trigger', {
            method: 'DELETE'
        })).status).toBe(404)

        const seenNamespace: { value: string | null } = { value: null }
        const otherNamespace = createApp({
            putFileTrigger: (_id, namespace) => {
                seenNamespace.value = namespace
                return { outcome: 'not-found' }
            }
        }, 'other')
        await otherNamespace.request('http://localhost/api/schedules/schedule-1/file-trigger', {
            method: 'PUT',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ path: '/x' })
        })
        expect(seenNamespace.value).toBe('other')

        const removed = await app.request('http://localhost/api/schedules/schedule-1/file-trigger', {
            method: 'DELETE'
        })
        expect(removed.status).toBe(200)
        expect(await removed.json()).toEqual({ ok: true })
    })

    it('manages event triggers with validation and the agent guard', async () => {
        const trigger = {
            id: 'event-trigger-1',
            namespace: 'default',
            scheduleId: 'schedule-1',
            logName: 'Application',
            provider: null,
            eventId: 1000,
            level: null,
            cooldownMs: 60_000,
            enabled: true,
            createdAt: 1,
            updatedAt: 2
        }
        let received: unknown = null
        const app = createApp({
            getEventTrigger: () => ({ outcome: 'ok', trigger }),
            putEventTrigger: (_id, _namespace, input) => {
                received = input
                return { outcome: 'saved', trigger }
            },
            deleteEventTrigger: () => ({ outcome: 'deleted' })
        })

        const read = await app.request('http://localhost/api/schedules/schedule-1/event-trigger')
        expect(read.status).toBe(200)
        expect(await read.json()).toEqual({ trigger })

        const put = await app.request('http://localhost/api/schedules/schedule-1/event-trigger', {
            method: 'PUT',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ logName: 'System', eventId: 7036 })
        })
        expect(put.status).toBe(200)
        expect(received).toEqual({ logName: 'System', eventId: 7036 })

        const invalidBodies = [
            { logName: '' },
            { logName: 'x'.repeat(129) },
            { provider: 'x'.repeat(257) },
            { eventId: -1 },
            { eventId: 65_536 },
            { eventId: 1.5 },
            { level: 'fatal' },
            { cooldownMs: 999 },
            { cooldownMs: 3_600_001 },
            { extra: true }
        ]
        for (const body of invalidBodies) {
            const response = await app.request('http://localhost/api/schedules/schedule-1/event-trigger', {
                method: 'PUT',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify(body)
            })
            expect(response.status).toBe(400)
        }

        const requiresAgent = await createApp({
            putEventTrigger: () => ({ outcome: 'requires-agent' })
        }).request('http://localhost/api/schedules/schedule-1/event-trigger', {
            method: 'PUT',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({})
        })
        expect(requiresAgent.status).toBe(400)
        expect(await requiresAgent.json()).toEqual({ error: 'event_trigger_requires_agent' })

        const missing = await createApp({
            getEventTrigger: () => ({ outcome: 'not-found' }),
            putEventTrigger: () => ({ outcome: 'not-found' }),
            deleteEventTrigger: () => ({ outcome: 'not-found' })
        })
        expect((await missing.request('http://localhost/api/schedules/schedule-1/event-trigger')).status)
            .toBe(404)
        expect((await missing.request('http://localhost/api/schedules/schedule-1/event-trigger', {
            method: 'PUT',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({})
        })).status).toBe(404)
        expect((await missing.request('http://localhost/api/schedules/schedule-1/event-trigger', {
            method: 'DELETE'
        })).status).toBe(404)

        const seenNamespace: { value: string | null } = { value: null }
        const otherNamespace = createApp({
            putEventTrigger: (_id, namespace) => {
                seenNamespace.value = namespace
                return { outcome: 'not-found' }
            }
        }, 'other')
        await otherNamespace.request('http://localhost/api/schedules/schedule-1/event-trigger', {
            method: 'PUT',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({})
        })
        expect(seenNamespace.value).toBe('other')

        const removed = await app.request('http://localhost/api/schedules/schedule-1/event-trigger', {
            method: 'DELETE'
        })
        expect(removed.status).toBe(200)
        expect(await removed.json()).toEqual({ ok: true })
    })

    it('maps restore outcomes', async () => {
        const restored = await createApp({
            restoreSchedule: () => ({ outcome: 'restored', schedule: BASE })
        }).request('http://localhost/api/schedules/schedule-1/restore', { method: 'POST' })
        expect(restored.status).toBe(200)
        expect((await restored.json() as { schedule: StoredSchedule }).schedule.id).toBe(BASE.id)

        const missing = await createApp({
            restoreSchedule: () => ({ outcome: 'not-found' })
        }).request('http://localhost/api/schedules/schedule-1/restore', { method: 'POST' })
        expect(missing.status).toBe(404)

        const windows = await createApp({
            restoreSchedule: () => ({ outcome: 'read-only' })
        }).request('http://localhost/api/schedules/schedule-1/restore', { method: 'POST' })
        expect(windows.status).toBe(400)
        expect(await windows.json()).toEqual({ error: 'unsupported_source' })

        const active = await createApp({
            restoreSchedule: () => ({ outcome: 'not-deleted' })
        }).request('http://localhost/api/schedules/schedule-1/restore', { method: 'POST' })
        expect(active.status).toBe(409)
        expect(await active.json()).toEqual({ error: 'not_deleted' })
    })

    it('accepts ignore and notifyMode patches for Windows rows', async () => {
        const patches: unknown[] = []
        const app = createApp({
            updateSchedule: (_id, _ns, patch) => {
                patches.push(patch)
                return {
                    outcome: 'updated',
                    schedule: {
                        ...BASE,
                        source: 'windows',
                        ignored: patch.ignored ?? false,
                        notifyMode: patch.notifyMode ?? BASE.notifyMode
                    }
                }
            }
        })
        const response = await app.request('http://localhost/api/schedules/schedule-1', {
            method: 'PATCH',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ ignored: true, notifyMode: 'silent' })
        })
        expect(response.status).toBe(200)
        expect(patches).toEqual([{ ignored: true, notifyMode: 'silent' }])
        expect((await response.json() as { schedule: StoredSchedule }).schedule).toMatchObject({
            ignored: true,
            notifyMode: 'silent'
        })
    })

    it('forwards retime payloads and maps kind/payload errors', async () => {
        const command = {
            id: 'command-2',
            namespace: 'default',
            scheduleId: 'schedule-1',
            action: 'retime' as const,
            status: 'pending' as const,
            requestedVia: 'app',
            createdAt: 1,
            dispatchedAt: null,
            finishedAt: null,
            result: null,
            payload: { atTime: '08:30' }
        }
        let receivedAction: unknown = null
        let receivedPayload: unknown = null
        const app = createApp({
            createScheduleCommand: (_id, _namespace, action, _via, payload) => {
                receivedAction = action
                receivedPayload = payload
                return { outcome: 'created', command }
            }
        })
        const created = await app.request('http://localhost/api/schedules/schedule-1/commands', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ action: 'retime', payload: { atTime: '08:30' } })
        })
        expect(created.status).toBe(201)
        expect(receivedAction).toBe('retime')
        expect(receivedPayload).toEqual({ atTime: '08:30' })

        const unsupportedKind = await createApp({
            createScheduleCommand: () => ({ outcome: 'unsupported-kind' })
        }).request('http://localhost/api/schedules/schedule-1/commands', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ action: 'retime', payload: { atTime: '08:30' } })
        })
        expect(unsupportedKind.status).toBe(400)
        expect(await unsupportedKind.json()).toEqual({ error: 'unsupported_kind' })

        const invalidPayload = await createApp({
            createScheduleCommand: () => ({ outcome: 'invalid-payload' })
        }).request('http://localhost/api/schedules/schedule-1/commands', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ action: 'retime', payload: { atTime: '25:00' } })
        })
        expect(invalidPayload.status).toBe(400)
        expect(await invalidPayload.json()).toEqual({ error: 'invalid_payload' })

        let missingPayload: unknown = 'unset'
        const missing = await createApp({
            createScheduleCommand: (_id, _namespace, _action, _via, payload) => {
                missingPayload = payload
                return { outcome: 'invalid-payload' }
            }
        }).request('http://localhost/api/schedules/schedule-1/commands', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ action: 'retime' })
        })
        expect(missing.status).toBe(400)
        expect(missingPayload).toBeUndefined()
        expect(await missing.json()).toEqual({ error: 'invalid_payload' })

        const unknownField = await app.request('http://localhost/api/schedules/schedule-1/commands', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ action: 'retime', payload: { atTime: '08:30' }, extra: 1 })
        })
        expect(unknownField.status).toBe(400)
    })

    it('maps run-now conflicts and lists runs with parsed result', async () => {
        const result: RoutineResult = {
            v: 1,
            kind: 'daily-report',
            title: 'Report',
            status: 'changed',
            generatedAt: '2026-11-30T18:35:00+08:00',
            conclusion: 'changed',
            change: { changed: true, summary: 'changed' },
            reasons: [],
            next: [],
            links: {},
            outcome: 'open'
        }
        const app = createApp({
            runScheduleNow: () => ({ outcome: 'running-exists' }),
            listScheduleRuns: () => [{
                id: 'run-1',
                scheduleId: 'schedule-1',
                namespace: 'default',
                trigger: 'manual',
                status: 'success',
                startedAt: 1,
                finishedAt: 2,
                sessionId: 'session-1',
                summary: 'done',
                outputCount: 2,
                outputLatestAt: 2,
                error: null,
                triggeredByRunId: null,
                result
            }, {
                id: 'run-0',
                scheduleId: 'schedule-1',
                namespace: 'default',
                trigger: 'manual',
                status: 'failed',
                startedAt: 0,
                finishedAt: 1,
                sessionId: 'session-1',
                summary: 'legacy summary',
                outputCount: null,
                outputLatestAt: null,
                error: 'boom',
                triggeredByRunId: null,
                result: null
            }]
        })
        const conflict = await app.request('http://localhost/api/schedules/schedule-1/run', { method: 'POST' })
        expect(conflict.status).toBe(409)

        const runs = await app.request('http://localhost/api/schedules/schedule-1/runs?limit=5')
        expect(runs.status).toBe(200)
        const body = await runs.json() as { runs: Array<{ result: unknown; summary: string }> }
        expect(body.runs).toHaveLength(2)
        expect(body.runs[0]?.result).toEqual(result)
        expect(body.runs[1]).toMatchObject({ result: null, summary: 'legacy summary' })
    })
})
