import { beforeAll, describe, expect, it } from 'bun:test'
import { Hono } from 'hono'
import { createConfiguration } from '../../configuration'
import type { SyncEngine } from '../../sync/syncEngine'
import type { WindowsScheduleInput } from '../../store/schedules'
import { createCliRoutes } from './cli'

beforeAll(async () => {
    const config = await createConfiguration()
    config._setCliApiToken('test-token', 'env', false)
})

function createApp(engine: Partial<SyncEngine>) {
    const app = new Hono()
    app.route('/cli', createCliRoutes(() => engine as SyncEngine))
    return app
}

describe('GET /cli/schedules/commands', () => {
    it('claims pending commands for the token namespace', async () => {
        const seen: { namespace: string | null; status: string | null; limit: number | null } = {
            namespace: null,
            status: null,
            limit: null
        }
        const app = createApp({
            claimScheduleCommands: (namespace, status, limit) => {
                seen.namespace = namespace
                seen.status = status
                seen.limit = limit
                return [{
                    id: 'command-1',
                    namespace,
                    scheduleId: 'schedule-1',
                    action: 'run',
                    payload: null,
                    externalId: '\\DouyinMonitor',
                    taskPath: '\\Hapi\\DouyinMonitor',
                    taskName: 'DouyinMonitor',
                    createdAt: 1_700_000_000_000
                }]
            }
        })
        const response = await app.request('http://localhost/cli/schedules/commands?status=pending&limit=50', {
            headers: { authorization: 'Bearer test-token' }
        })
        expect(response.status).toBe(200)
        expect(seen.namespace).toBe('default')
        expect(seen.status).toBe('pending')
        expect(seen.limit).toBe(50)
        const body = await response.json() as { commands: unknown[] }
        expect(body.commands).toHaveLength(1)
        expect(body.commands[0]).toMatchObject({
            id: 'command-1',
            externalId: '\\DouyinMonitor',
            taskPath: '\\Hapi\\DouyinMonitor'
        })
    })

    it('returns retime payloads to the collector', async () => {
        const app = createApp({
            claimScheduleCommands: (namespace) => [{
                id: 'command-2',
                namespace,
                scheduleId: 'schedule-1',
                action: 'retime',
                payload: { atTime: '08:30' },
                externalId: '\\DouyinMonitor',
                taskPath: '\\Hapi\\DouyinMonitor',
                taskName: 'DouyinMonitor',
                createdAt: 1_700_000_000_000
            }]
        })
        const response = await app.request('http://localhost/cli/schedules/commands?status=pending', {
            headers: { authorization: 'Bearer test-token' }
        })
        expect(response.status).toBe(200)
        expect(await response.json()).toMatchObject({
            commands: [{
                id: 'command-2',
                action: 'retime',
                payload: { atTime: '08:30' }
            }]
        })
    })

    it('uses the token namespace, not the query string', async () => {
        const seen: { namespace: string | null } = { namespace: null }
        const app = createApp({
            claimScheduleCommands: (namespace) => {
                seen.namespace = namespace
                return []
            }
        })
        const response = await app.request(
            'http://localhost/cli/schedules/commands?namespace=default&status=pending',
            { headers: { authorization: 'Bearer test-token:other' } }
        )
        expect(response.status).toBe(200)
        expect(seen.namespace).toBe('other')
        expect(await response.json()).toEqual({ commands: [] })
    })

    it('rejects bad status and limit values', async () => {
        const app = createApp({
            claimScheduleCommands: () => []
        })
        const badStatus = await app.request('http://localhost/cli/schedules/commands?status=bogus', {
            headers: { authorization: 'Bearer test-token' }
        })
        expect(badStatus.status).toBe(400)
        const badLimit = await app.request('http://localhost/cli/schedules/commands?limit=500', {
            headers: { authorization: 'Bearer test-token' }
        })
        expect(badLimit.status).toBe(400)
    })

    it('requires the CLI bearer token', async () => {
        const app = createApp({
            claimScheduleCommands: () => {
                throw new Error('should not run without auth')
            }
        })
        const missing = await app.request('http://localhost/cli/schedules/commands')
        expect(missing.status).toBe(401)
        const invalid = await app.request('http://localhost/cli/schedules/commands', {
            headers: { authorization: 'Bearer wrong-token' }
        })
        expect(invalid.status).toBe(401)
    })
})

describe('POST /cli/schedules/commands/:id/result', () => {
    it('forwards the terminal result and returns the command', async () => {
        let received: { namespace: string; id: string; status: string; result: unknown } | null = null
        const app = createApp({
            finishScheduleCommand: (namespace, id, status, result) => {
                received = { namespace, id, status, result }
                return {
                    outcome: 'finished',
                    scheduleChanged: true,
                    command: {
                        id,
                        namespace,
                        scheduleId: 'schedule-1',
                        action: 'enable',
                        status: 'done',
                        requestedVia: 'app',
                        payload: null,
                        createdAt: 1,
                        dispatchedAt: 2,
                        finishedAt: 3,
                        result: { code: 0, message: 'ok' }
                    }
                }
            }
        })
        const response = await app.request('http://localhost/cli/schedules/commands/command-1/result', {
            method: 'POST',
            headers: {
                authorization: 'Bearer test-token',
                'Content-Type': 'application/json'
            },
            body: JSON.stringify({ status: 'done', result: { code: 0, message: 'ok' } })
        })
        expect(response.status).toBe(200)
        expect(received).toMatchObject({
            namespace: 'default',
            id: 'command-1',
            status: 'done',
            result: { code: 0, message: 'ok' }
        })
        expect(await response.json()).toMatchObject({
            command: { id: 'command-1', status: 'done' }
        })
    })

    it('maps missing commands and invalid bodies', async () => {
        const app = createApp({
            finishScheduleCommand: () => ({ outcome: 'not-found' })
        })
        const missing = await app.request('http://localhost/cli/schedules/commands/command-1/result', {
            method: 'POST',
            headers: { authorization: 'Bearer test-token', 'Content-Type': 'application/json' },
            body: JSON.stringify({ status: 'failed', result: { message: 'boom' } })
        })
        expect(missing.status).toBe(404)

        const invalid = await app.request('http://localhost/cli/schedules/commands/command-1/result', {
            method: 'POST',
            headers: { authorization: 'Bearer test-token', 'Content-Type': 'application/json' },
            body: JSON.stringify({ status: 'running' })
        })
        expect(invalid.status).toBe(400)
    })
})

describe('file trigger CLI routes', () => {
    it('lists enabled triggers for the token namespace', async () => {
        const seen: { namespace: string | null } = { namespace: null }
        const app = createApp({
            listFileTriggers: (namespace) => {
                seen.namespace = namespace
                return [{
                    id: 'trigger-1',
                    namespace,
                    scheduleId: 'schedule-1',
                    path: '/data/inbox',
                    pattern: '**/*.md',
                    events: ['created', 'modified'],
                    debounceMs: 3000,
                    enabled: true,
                    createdAt: 1,
                    updatedAt: 2
                }]
            }
        })
        const response = await app.request('http://localhost/cli/file-triggers', {
            headers: { authorization: 'Bearer test-token:other' }
        })
        expect(response.status).toBe(200)
        expect(seen.namespace).toBe('other')
        expect(await response.json()).toEqual({
            triggers: [{
                id: 'trigger-1',
                scheduleId: 'schedule-1',
                path: '/data/inbox',
                pattern: '**/*.md',
                events: ['created', 'modified'],
                debounceMs: 3000,
                updatedAt: 2
            }]
        })
    })

    it('fires the configured event and maps run outcomes', async () => {
        const seen: Array<{ id: string; namespace: string; event: string }> = []
        const app = createApp({
            triggerFileTrigger: (id, namespace, event) => {
                seen.push({ id, namespace, event })
                return {
                    outcome: 'started',
                    run: {
                        id: 'run-1',
                        scheduleId: 'schedule-1',
                        namespace,
                        trigger: 'manual',
                        status: 'running',
                        startedAt: 1,
                        finishedAt: null,
                        sessionId: null,
                        summary: null,
                        outputCount: null,
                        outputLatestAt: null,
                        error: null,
                        triggeredByRunId: null,
                        result: null
                    }
                }
            }
        })
        const started = await app.request('http://localhost/cli/file-triggers/trigger-1/trigger', {
            method: 'POST',
            headers: { authorization: 'Bearer test-token', 'Content-Type': 'application/json' },
            body: JSON.stringify({ event: 'created', path: '/data/inbox/a.md', at: 123 })
        })
        expect(started.status).toBe(200)
        expect(await started.json()).toMatchObject({ outcome: 'started', run: { id: 'run-1' } })
        expect(seen).toEqual([{ id: 'trigger-1', namespace: 'default', event: 'created' }])

        const cases = [
            { outcome: 'not-found' as const, status: 404 },
            { outcome: 'invalid' as const, status: 400 },
            { outcome: 'not-agent' as const, status: 400 },
            { outcome: 'running-exists' as const, status: 409 }
        ]
        for (const item of cases) {
            const response = await createApp({
                triggerFileTrigger: () => ({ outcome: item.outcome })
            }).request('http://localhost/cli/file-triggers/trigger-1/trigger', {
                method: 'POST',
                headers: { authorization: 'Bearer test-token', 'Content-Type': 'application/json' },
                body: JSON.stringify({ event: 'created', path: '/data/a', at: 1 })
            })
            expect(response.status).toBe(item.status)
            expect(await response.json()).toEqual({ outcome: item.outcome })
        }
    })

    it('rejects invalid trigger bodies', async () => {
        const app = createApp({
            triggerFileTrigger: () => {
                throw new Error('should not run')
            }
        })
        const bodies = [
            { event: 'opened', path: '/a', at: 1 },
            { event: 'created', at: 1 },
            { event: 'created', path: '/a', at: 'now' }
        ]
        for (const body of bodies) {
            const response = await app.request('http://localhost/cli/file-triggers/trigger-1/trigger', {
                method: 'POST',
                headers: { authorization: 'Bearer test-token', 'Content-Type': 'application/json' },
                body: JSON.stringify(body)
            })
            expect(response.status).toBe(400)
        }
    })
})

describe('event trigger CLI routes', () => {
    it('lists enabled triggers for the token namespace', async () => {
        const seen: { namespace: string | null } = { namespace: null }
        const app = createApp({
            listEventTriggers: (namespace) => {
                seen.namespace = namespace
                return [{
                    id: 'event-trigger-1',
                    namespace,
                    scheduleId: 'schedule-1',
                    logName: 'System',
                    provider: 'Service Control Manager',
                    eventId: 7036,
                    level: 'error',
                    cooldownMs: 60_000,
                    enabled: true,
                    createdAt: 1,
                    updatedAt: 2
                }]
            }
        })
        const response = await app.request('http://localhost/cli/event-triggers', {
            headers: { authorization: 'Bearer test-token:other' }
        })
        expect(response.status).toBe(200)
        expect(seen.namespace).toBe('other')
        expect(await response.json()).toEqual({
            triggers: [{
                id: 'event-trigger-1',
                scheduleId: 'schedule-1',
                logName: 'System',
                provider: 'Service Control Manager',
                eventId: 7036,
                level: 'error',
                cooldownMs: 60_000,
                updatedAt: 2
            }]
        })
    })

    it('fires the matching event and maps run outcomes', async () => {
        const seen: Array<Record<string, unknown>> = []
        const app = createApp({
            triggerEventTrigger: (id, namespace, event) => {
                seen.push({ id, namespace, ...event })
                return {
                    outcome: 'started',
                    run: {
                        id: 'run-1',
                        scheduleId: 'schedule-1',
                        namespace,
                        trigger: 'manual',
                        status: 'running',
                        startedAt: 1,
                        finishedAt: null,
                        sessionId: null,
                        summary: null,
                        outputCount: null,
                        outputLatestAt: null,
                        error: null,
                        triggeredByRunId: null,
                        result: null
                    }
                }
            }
        })
        const started = await app.request('http://localhost/cli/event-triggers/event-trigger-1/trigger', {
            method: 'POST',
            headers: { authorization: 'Bearer test-token', 'Content-Type': 'application/json' },
            body: JSON.stringify({
                logName: 'System',
                provider: 'Service Control Manager',
                eventId: 7036,
                level: 'error',
                at: 123
            })
        })
        expect(started.status).toBe(200)
        expect(await started.json()).toMatchObject({ outcome: 'started', run: { id: 'run-1' } })
        expect(seen).toEqual([{
            id: 'event-trigger-1',
            namespace: 'default',
            logName: 'System',
            provider: 'Service Control Manager',
            eventId: 7036,
            level: 'error'
        }])

        const cases = [
            { outcome: 'not-found' as const, status: 404 },
            { outcome: 'invalid' as const, status: 400 },
            { outcome: 'not-agent' as const, status: 400 },
            { outcome: 'running-exists' as const, status: 409 }
        ]
        for (const item of cases) {
            const response = await createApp({
                triggerEventTrigger: () => ({ outcome: item.outcome })
            }).request('http://localhost/cli/event-triggers/event-trigger-1/trigger', {
                method: 'POST',
                headers: { authorization: 'Bearer test-token', 'Content-Type': 'application/json' },
                body: JSON.stringify({ logName: 'Application', eventId: 1, at: 1 })
            })
            expect(response.status).toBe(item.status)
            expect(await response.json()).toEqual({ outcome: item.outcome })
        }
    })

    it('rejects invalid event trigger bodies', async () => {
        const app = createApp({
            triggerEventTrigger: () => {
                throw new Error('should not run')
            }
        })
        const bodies = [
            { eventId: 1, at: 1 },
            { logName: '', eventId: 1, at: 1 },
            { logName: 'Application', eventId: 65_536, at: 1 },
            { logName: 'Application', eventId: 1, level: 'fatal', at: 1 },
            { logName: 'Application', eventId: 1, at: 'now' }
        ]
        for (const body of bodies) {
            const response = await app.request('http://localhost/cli/event-triggers/event-trigger-1/trigger', {
                method: 'POST',
                headers: { authorization: 'Bearer test-token', 'Content-Type': 'application/json' },
                body: JSON.stringify(body)
            })
            expect(response.status).toBe(400)
        }
    })
})

describe('PUT /cli/schedules/windows', () => {
    it('accepts a whole snapshot and forwards whitelisted items', async () => {
        let received: WindowsScheduleInput[] | null = null
        const app = createApp({
            upsertWindowsSchedules: (_namespace, items) => {
                received = items
                return { upserted: items.length, removed: 0, changedIds: [], finishedRuns: [] }
            }
        })

        const response = await app.request('http://localhost/cli/schedules/windows', {
            method: 'PUT',
            headers: {
                authorization: 'Bearer test-token',
                'Content-Type': 'application/json'
            },
            body: JSON.stringify({
                items: [{
                    externalId: '\\DouyinMonitor',
                    title: 'DouyinMonitor',
                    kind: 'daily',
                    atTime: '09:17',
                    timezone: 'Asia/Shanghai',
                    enabled: true,
                    nextAt: 1_700_000_000_000,
                    lastRunAt: 1_700_000_000_000,
                    lastResult: 0,
                    taskPath: '\\Hapi\\DouyinMonitor',
                    taskName: 'DouyinMonitor'
                }]
            })
        })

        expect(response.status).toBe(200)
        expect(await response.json()).toEqual({ upserted: 1, removed: 0 })
        expect(received).toHaveLength(1)
        expect(received![0]).toMatchObject({
            externalId: '\\DouyinMonitor',
            title: 'DouyinMonitor',
            kind: 'daily',
            nextAt: 1_700_000_000_000,
            lastResult: 0,
            taskPath: '\\Hapi\\DouyinMonitor',
            taskName: 'DouyinMonitor'
        })
    })

    it('accepts logon and once mirror rows with null nextAt', async () => {
        let received: WindowsScheduleInput[] | null = null
        const app = createApp({
            upsertWindowsSchedules: (_namespace, items) => {
                received = items
                return { upserted: items.length, removed: 0, changedIds: [], finishedRuns: [] }
            }
        })
        const response = await app.request('http://localhost/cli/schedules/windows', {
            method: 'PUT',
            headers: { authorization: 'Bearer test-token', 'Content-Type': 'application/json' },
            body: JSON.stringify({
                items: [
                    {
                        externalId: '\\cc-connect',
                        title: 'cc-connect',
                        kind: 'logon',
                        timezone: 'Asia/Shanghai',
                        nextAt: null,
                        logonDelayMs: 60_000
                    },
                    {
                        externalId: '\\HappyDaemon',
                        title: 'Happy Daemon',
                        kind: 'once',
                        timezone: 'Asia/Shanghai',
                        nextAt: null,
                        description: '开机守护',
                        action: 'node daemon.js',
                        outputPath: 'D:\\rain\\out',
                        lastOutputAt: 1_700_000_000_000,
                        lastOutputCount: 3
                    }
                ]
            })
        })
        expect(response.status).toBe(200)
        expect(received!.map((item) => item.kind).sort()).toEqual(['logon', 'once'])
        expect(received!.every((item) => item.nextAt === null)).toBe(true)
        expect(received![0]).toMatchObject({
            kind: 'logon',
            logonDelayMs: 60_000
        })
        expect(received![1]).toMatchObject({
            description: '开机守护',
            action: 'node daemon.js',
            outputPath: 'D:\\rain\\out',
            lastOutputAt: 1_700_000_000_000,
            lastOutputCount: 3
        })
    })

    it('forwards followUp and rejects invalid shapes', async () => {
        let received: WindowsScheduleInput[] | null = null
        const app = createApp({
            upsertWindowsSchedules: (_namespace, items) => {
                received = items
                return { upserted: items.length, removed: 0, changedIds: [], finishedRuns: [] }
            }
        })
        const valid = await app.request('http://localhost/cli/schedules/windows', {
            method: 'PUT',
            headers: { authorization: 'Bearer test-token', 'Content-Type': 'application/json' },
            body: JSON.stringify({
                items: [{
                    externalId: '\\DouyinMonitor',
                    title: 'DouyinMonitor',
                    kind: 'daily',
                    atTime: '09:17',
                    timezone: 'Asia/Shanghai',
                    nextAt: 1_700_000_000_000,
                    followUp: {
                        reviewBatches: 2,
                        reviewItems: 5,
                        reviewLatestAt: 1_700_000_000_000,
                        fillPending: 1,
                        fillLatestAt: null,
                        recentOutputs: [
                            { name: 'report.html', modifiedAt: 1_700_000_000_000, size: 2048 }
                        ]
                    }
                }]
            })
        })
        expect(valid.status).toBe(200)
        expect(received![0]?.followUp).toEqual({
            reviewBatches: 2,
            reviewItems: 5,
            reviewLatestAt: 1_700_000_000_000,
            fillPending: 1,
            fillLatestAt: null,
            recentOutputs: [
                { name: 'report.html', modifiedAt: 1_700_000_000_000, size: 2048 }
            ]
        })

        const invalidBodies = [
            { reviewItems: -1 },
            { fillPending: 1.5 },
            { reviewLatestAt: 'yesterday' },
            { reviewBatches: 1, unknownField: 2 },
            {
                recentOutputs: Array.from({ length: 6 }, (_value, index) => ({
                    name: `f-${index}.txt`,
                    modifiedAt: 1,
                    size: 1
                }))
            },
            { recentOutputs: [{ name: 'a.txt', modifiedAt: 1, size: -1 }] },
            { recentOutputs: [{ name: 'a.txt', modifiedAt: 1 }] }
        ]
        for (const followUp of invalidBodies) {
            const response = await app.request('http://localhost/cli/schedules/windows', {
                method: 'PUT',
                headers: { authorization: 'Bearer test-token', 'Content-Type': 'application/json' },
                body: JSON.stringify({
                    items: [{
                        externalId: '\\A',
                        title: 'A',
                        kind: 'daily',
                        atTime: '09:00',
                        timezone: 'Asia/Shanghai',
                        nextAt: 1,
                        followUp
                    }]
                })
            })
            expect(response.status).toBe(400)
        }
    })

    it('rejects unknown fields and invalid timing', async () => {
        const app = createApp({
            upsertWindowsSchedules: () => ({ upserted: 0, removed: 0, changedIds: [], finishedRuns: [] })
        })
        const unknown = await app.request('http://localhost/cli/schedules/windows', {
            method: 'PUT',
            headers: { authorization: 'Bearer test-token', 'Content-Type': 'application/json' },
            body: JSON.stringify({
                items: [{
                    externalId: '\\A',
                    title: 'A',
                    kind: 'daily',
                    atTime: '09:00',
                    timezone: 'Asia/Shanghai',
                    actions: ['rm -rf /']
                }]
            })
        })
        expect(unknown.status).toBe(400)

        const invalid = await app.request('http://localhost/cli/schedules/windows', {
            method: 'PUT',
            headers: { authorization: 'Bearer test-token', 'Content-Type': 'application/json' },
            body: JSON.stringify({
                items: [{
                    externalId: '\\A',
                    title: 'A',
                    kind: 'daily',
                    atTime: '25:00',
                    timezone: 'Asia/Shanghai'
                }]
            })
        })
        expect(invalid.status).toBe(400)

        for (const logonDelayMs of [-1, 86_400_001, 1.5]) {
            const badDelay = await app.request('http://localhost/cli/schedules/windows', {
                method: 'PUT',
                headers: { authorization: 'Bearer test-token', 'Content-Type': 'application/json' },
                body: JSON.stringify({
                    items: [{
                        externalId: '\\cc-connect',
                        title: 'cc-connect',
                        kind: 'logon',
                        timezone: 'Asia/Shanghai',
                        nextAt: null,
                        logonDelayMs
                    }]
                })
            })
            expect(badDelay.status).toBe(400)
        }
    })
})
