import { afterAll, describe, expect, it } from 'bun:test'
import { mkdtempSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { Hono } from 'hono'
import { MACHINE_CAPABILITIES } from '@hapi/protocol'
import type { Machine, Session, SyncEngine } from '../../sync/syncEngine'
import type { WebAppEnv } from '../middleware/auth'
import { createOrchestrationRoutes } from './orchestration'

const dataDirs: string[] = []

/** Temp data dir; `policy` writes settings.json, omitted leaves it missing. */
function createDataDir(policy?: 'allow' | 'inherit'): string {
    const dir = mkdtempSync(join(tmpdir(), 'hapi-orch-route-'))
    dataDirs.push(dir)
    if (policy) {
        writeFileSync(join(dir, 'settings.json'), JSON.stringify({ orchestrationPermissionMode: policy }))
    }
    return dir
}

afterAll(() => {
    for (const dir of dataDirs) {
        rmSync(dir, { recursive: true, force: true })
    }
})

function createMachine(overrides?: Partial<Machine>): Machine {
    return {
        id: 'machine-1',
        namespace: 'default',
        seq: 1,
        createdAt: 1,
        updatedAt: 1,
        active: true,
        activeAt: 1,
        metadata: {
            host: 'localhost',
            platform: 'darwin',
            happyCliVersion: '1.0.0',
            capabilities: [MACHINE_CAPABILITIES.AgentAvailability]
        },
        metadataVersion: 1,
        runnerState: null,
        runnerStateVersion: 1,
        ...overrides
    }
}

function createParent(overrides?: {
    id?: string
    machineId?: string | null
    flavor?: string | null
    permissionMode?: string
}): Session {
    return {
        id: overrides?.id ?? 'parent-1',
        namespace: 'default',
        metadata: {
            path: '/work/parent',
            host: 'localhost',
            flavor: overrides?.flavor === undefined ? 'codex' : overrides.flavor,
            ...(overrides?.machineId === null ? {} : { machineId: overrides?.machineId ?? 'machine-1' })
        },
        agentState: null,
        ...(overrides?.permissionMode ? { permissionMode: overrides.permissionMode } : {})
    } as unknown as Session
}

type SpawnCall = unknown[]

function createApp(options: {
    parent: Session | null
    machine?: Machine | null
    dataDir?: string
    spawnSession?: (...args: SpawnCall) => unknown
}) {
    const machine = options.machine === undefined ? createMachine() : options.machine
    const calls: SpawnCall[] = []
    const engine = {
        getMachine: () => machine,
        resolveSessionAccess: (sessionId: string) => options.parent
            ? { ok: true as const, sessionId, session: options.parent }
            : { ok: false as const, reason: 'not-found' as const },
        spawnSession: (...args: SpawnCall) => {
            calls.push(args)
            return options.spawnSession
                ? options.spawnSession(...args)
                : Promise.resolve({ type: 'success' as const, sessionId: 'child-1' })
        }
    } as unknown as SyncEngine
    const app = new Hono<WebAppEnv>()
    app.use('*', async (c, next) => {
        c.set('namespace', 'default')
        await next()
    })
    app.route('/api', createOrchestrationRoutes(() => engine, options.dataDir ?? createDataDir()))
    return { app, calls }
}

describe('orchestration spawn-child route', () => {
    it('spawns on the parent machine and stamps parentSessionId + namespace', async () => {
        const parent = createParent()
        const { app, calls } = createApp({ parent })

        const response = await app.request('/api/sessions/parent-1/spawn-child', {
            method: 'POST',
            headers: { 'content-type': 'application/json' },
            body: JSON.stringify({ directory: '/work/child', label: '研究员' })
        })

        expect(response.status).toBe(200)
        expect(await response.json()).toEqual({ type: 'success', sessionId: 'child-1' })
        expect(calls).toHaveLength(1)
        const args = calls[0]!
        expect(args[0]).toBe('machine-1')
        expect(args[1]).toBe('/work/child')
        // Parent flavor is the default so a supervisor spawns siblings of itself.
        expect(args[2]).toBe('codex')
        expect(args[16]).toBe('default')
        expect(args[17]).toEqual({ parentSessionId: 'parent-1', label: '研究员' })
        // Default hub policy `allow`: codex children run yolo.
        expect(args[10]).toBe('yolo')
    })

    it('defaults the directory to the parent workspace', async () => {
        const { app, calls } = createApp({ parent: createParent() })

        await app.request('/api/sessions/parent-1/spawn-child', {
            method: 'POST',
            headers: { 'content-type': 'application/json' },
            body: JSON.stringify({})
        })

        expect(calls[0]?.[1]).toBe('/work/parent')
    })

    it('lets the caller override the agent flavor and permission mode', async () => {
        const { app, calls } = createApp({ parent: createParent() })

        await app.request('/api/sessions/parent-1/spawn-child', {
            method: 'POST',
            headers: { 'content-type': 'application/json' },
            body: JSON.stringify({ agent: 'claude', permissionMode: 'acceptEdits' })
        })

        expect(calls[0]?.[2]).toBe('claude')
        // Explicit mode wins over the hub policy.
        expect(calls[0]?.[10]).toBe('acceptEdits')
    })

    it('translates the hub-level yolo mode to the agent native allow-all mode', async () => {
        const { app, calls } = createApp({ parent: createParent() })

        await app.request('/api/sessions/parent-1/spawn-child', {
            method: 'POST',
            headers: { 'content-type': 'application/json' },
            body: JSON.stringify({ agent: 'claude', permissionMode: 'yolo' })
        })

        expect(calls[0]?.[10]).toBe('bypassPermissions')
    })

    it('rejects a permission mode the agent does not support instead of crashing the child', async () => {
        const { app, calls } = createApp({ parent: createParent() })

        const response = await app.request('/api/sessions/parent-1/spawn-child', {
            method: 'POST',
            headers: { 'content-type': 'application/json' },
            body: JSON.stringify({ agent: 'claude', permissionMode: 'read-only' })
        })

        expect(response.status).toBe(400)
        expect(calls).toHaveLength(0)
    })

    it('inherits the parent permission mode under the inherit policy', async () => {
        const { app, calls } = createApp({
            parent: createParent({ permissionMode: 'default' }),
            dataDir: createDataDir('inherit')
        })

        await app.request('/api/sessions/parent-1/spawn-child', {
            method: 'POST',
            headers: { 'content-type': 'application/json' },
            body: JSON.stringify({})
        })

        expect(calls[0]?.[10]).toBe('default')
    })

    it('translates the inherited mode across flavors instead of dropping to ask', async () => {
        // Claude parent runs without prompts; an agy child must get agy's native
        // allow-all name (2026-12-09). Before this, the literal-name check failed
        // and the child silently fell back to its asking default.
        const { app, calls } = createApp({
            parent: createParent({ flavor: 'claude', permissionMode: 'bypassPermissions' }),
            dataDir: createDataDir('inherit')
        })

        await app.request('/api/sessions/parent-1/spawn-child', {
            method: 'POST',
            headers: { 'content-type': 'application/json' },
            body: JSON.stringify({ agent: 'agy' })
        })

        expect(calls[0]?.[10]).toBe('always-proceed')
    })

    it('rejects parents without a machine', async () => {
        const { app, calls } = createApp({ parent: createParent({ machineId: null }) })

        const response = await app.request('/api/sessions/parent-1/spawn-child', {
            method: 'POST',
            headers: { 'content-type': 'application/json' },
            body: JSON.stringify({ directory: '/work/child' })
        })

        expect(response.status).toBe(409)
        expect(calls).toHaveLength(0)
    })

    it('requires the runner to advertise Agent availability', async () => {
        const machine = createMachine({
            metadata: {
                host: 'localhost',
                platform: 'darwin',
                happyCliVersion: '0.9.0',
                capabilities: []
            }
        })
        const { app, calls } = createApp({ parent: createParent(), machine })

        const response = await app.request('/api/sessions/parent-1/spawn-child', {
            method: 'POST',
            headers: { 'content-type': 'application/json' },
            body: JSON.stringify({ directory: '/work/child' })
        })

        expect(await response.json()).toEqual({
            type: 'error',
            message: 'This runner must be upgraded before creating sessions',
            code: 'runner_upgrade_required'
        })
        expect(calls).toHaveLength(0)
    })

    it('rejects an invalid body and unknown parent', async () => {
        const { app } = createApp({ parent: createParent() })

        const invalid = await app.request('/api/sessions/parent-1/spawn-child', {
            method: 'POST',
            headers: { 'content-type': 'application/json' },
            body: JSON.stringify({ directory: '' })
        })
        expect(invalid.status).toBe(400)

        const missing = createApp({ parent: null })
        const unknown = await missing.app.request('/api/sessions/nope/spawn-child', {
            method: 'POST',
            headers: { 'content-type': 'application/json' },
            body: JSON.stringify({ directory: '/work/child' })
        })
        expect(unknown.status).toBe(404)
    })
})
