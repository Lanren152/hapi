import { describe, expect, it } from 'bun:test'
import type { SyncEvent } from '@hapi/protocol/types'
import { RpcRegistry } from '../socket/rpcRegistry'
import { Store } from '../store'
import { SyncEngine } from './syncEngine'

const NS = 'default'
const MACHINE = 'machine-x'
const HOME = '/home/user'
const WORKSPACE = '/home/user/routine'

function createEngine(store: Store): SyncEngine {
    return new SyncEngine(store, {} as never, new RpcRegistry(), { broadcast() {} } as never)
}

function waitFor(condition: () => boolean, timeoutMs = 2000): Promise<void> {
    const started = Date.now()
    return new Promise((resolve, reject) => {
        const timer = setInterval(() => {
            if (condition()) {
                clearInterval(timer)
                resolve()
                return
            }
            if (Date.now() - started > timeoutMs) {
                clearInterval(timer)
                reject(new Error('waitFor timeout'))
            }
        }, 10)
    })
}

function createRoutine(store: Store, overrides: Record<string, unknown> = {}) {
    return store.schedules.createManual(NS, {
        title: '晨间任务',
        alias: '早间整理',
        kind: 'daily',
        atTime: '09:00',
        timezone: 'Asia/Shanghai',
        runMode: 'agent',
        prompt: '整理今天的资料',
        workspace: WORKSPACE,
        targetSessionId: 'ghost-target',
        ...overrides
    }, Date.UTC(2026, 10, 24, 0, 0))
}

type SpawnCall = { args: unknown[]; existingSessionId?: string; preallocatedSessionId?: string }

function stubWakeEnvironment(
    engine: SyncEngine,
    store: Store,
    options: { machines?: boolean } = {}
): {
    sends: Array<{ sessionId: string; text: string }>
    spawnCalls: SpawnCall[]
} {
    const sends: Array<{ sessionId: string; text: string }> = []
    const spawnCalls: SpawnCall[] = []
    const sessionCache = (engine as unknown as {
        sessionCache: { markSessionActive: (id: string, time?: number) => void }
    }).sessionCache
    ;(engine as unknown as { machineCache: unknown }).machineCache = {
        getOnlineMachinesByNamespace: () => options.machines === false
            ? []
            : [{ id: MACHINE, metadata: { host: 'localhost', homeDir: HOME } }],
        getMachineByNamespace: (id: string, namespace: string) =>
            options.machines !== false && id === MACHINE && namespace === NS
                ? { id: MACHINE, namespace: NS, metadata: { host: 'localhost', homeDir: HOME } }
                : null,
        getMachine: (id: string) => options.machines !== false && id === MACHINE
            ? { id: MACHINE, namespace: NS, metadata: { host: 'localhost', homeDir: HOME } }
            : null,
        expireInactive: () => {}
    }
    ;(engine as unknown as { waitForSessionActive: () => Promise<boolean> })
        .waitForSessionActive = async () => true
    ;(engine as unknown as { waitUntilSessionReady?: unknown }).waitUntilSessionReady = async () => 'ready'
    ;(engine as unknown as {
        rpcGateway: { spawnSession: (...args: unknown[]) => Promise<{ type: 'success'; sessionId: string }> }
    }).rpcGateway.spawnSession = async (...args: unknown[]) => {
        const existingSessionId = typeof args[12] === 'string' ? args[12] as string : undefined
        const preallocatedSessionId = typeof args[17] === 'string' ? args[17] as string : undefined
        spawnCalls.push({ args, existingSessionId, preallocatedSessionId })
        const sessionId = existingSessionId ?? preallocatedSessionId
        if (!sessionId) throw new Error('fake spawn received no session id')
        store.sessions.setSessionActive(sessionId, true, Date.now(), NS)
        sessionCache.markSessionActive(sessionId)
        return { type: 'success', sessionId }
    }
    ;(engine as unknown as {
        sendMessage: (id: string, payload: { text: string }) => Promise<void>
    }).sendMessage = async (id, payload) => {
        sends.push({ sessionId: id, text: payload.text })
    }
    return { sends, spawnCalls }
}

function finishRunOnReady(engine: SyncEngine, sessionId: string): void {
    ;(engine as unknown as { handleRealtimeEvent: (event: unknown) => void }).handleRealtimeEvent({
        type: 'message-received',
        namespace: NS,
        sessionId,
        message: {
            id: `ready-${Date.now()}`,
            seq: 1,
            createdAt: Date.now(),
            content: { type: 'event', data: { type: 'ready' } }
        }
    })
}

describe('agent routine work window', () => {
    it('reopens an archived target, clears archive metadata, and delivers the prompt', async () => {
        const store = new Store(':memory:')
        const session = store.sessions.getOrCreateSession('archived-routine-window', {
            path: WORKSPACE,
            host: 'localhost',
            machineId: MACHINE,
            flavor: 'agy',
            agySessionId: 'agy-conv-1',
            lifecycleState: 'archived',
            archivedBy: 'hub',
            archiveReason: 'inactivity'
        }, null, NS)
        const schedule = createRoutine(store, { targetSessionId: session.id })
        const engine = createEngine(store)
        const env = stubWakeEnvironment(engine, store)
        try {
            const started = engine.runScheduleNow(schedule.id, NS)
            expect(started.outcome).toBe('started')
            if (started.outcome !== 'started') throw new Error('unreachable')

            await waitFor(() => env.sends.length === 1)
            expect(env.sends[0]).toEqual({
                sessionId: session.id,
                text: '整理今天的资料'
            })
            expect(env.spawnCalls).toHaveLength(1)
            expect(env.spawnCalls[0]?.existingSessionId).toBe(session.id)

            const metadata = store.sessions.getSession(session.id)?.metadata as Record<string, unknown> | null
            expect(metadata?.lifecycleState).toBeUndefined()
            expect(metadata?.archivedBy).toBeUndefined()
            expect(metadata?.archiveReason).toBeUndefined()
            // A user-picked target is never marked as an auto work window.
            expect(metadata?.routineWorkspace).toBeUndefined()
            expect(metadata?.routineScheduleId).toBeUndefined()
            expect(store.sessions.getSession(session.id)?.active).toBe(true)

            finishRunOnReady(engine, session.id)
            await waitFor(() => store.scheduleRuns.get(started.run.id)?.status === 'success')
        } finally {
            engine.stop()
            store.close()
        }
    })

    it('recreates a missing work window once, names it, and reuses it afterwards', async () => {
        const store = new Store(':memory:')
        const schedule = createRoutine(store)
        expect(schedule.targetSessionId).toBe('ghost-target')
        const engine = createEngine(store)
        const env = stubWakeEnvironment(engine, store)
        const events: SyncEvent[] = []
        const unsubscribe = engine.subscribe((event) => events.push(event))
        try {
            const sessionsBefore = store.sessions.getSessionsByNamespace(NS).length
            const first = engine.runScheduleNow(schedule.id, NS)
            expect(first.outcome).toBe('started')
            if (first.outcome !== 'started') throw new Error('unreachable')

            await waitFor(() => env.sends.length === 1)
            const createdId = store.schedules.get(schedule.id, NS)?.targetSessionId
            expect(createdId).toBeDefined()
            expect(createdId).not.toBe('ghost-target')
            if (!createdId) throw new Error('work window id missing')
            expect(env.sends[0]?.sessionId).toBe(createdId)
            expect(env.spawnCalls).toHaveLength(1)
            expect(env.spawnCalls[0]?.preallocatedSessionId).toBe(createdId)

            const created = store.sessions.getSession(createdId!)
            expect(created?.active).toBe(true)
            expect(created?.namespace).toBe(NS)
            expect(created?.metadata).toMatchObject({
                name: '任务 · 早间整理',
                path: WORKSPACE,
                flavor: 'claude',
                machineId: MACHINE,
                host: 'localhost',
                startedBy: 'runner',
                startedFromRunner: true,
                titleLocked: true,
                routineWorkspace: true,
                routineScheduleId: schedule.id
            })
            expect(events.some((event) =>
                event.type === 'schedule-updated' && event.id === schedule.id
            )).toBe(true)

            finishRunOnReady(engine, createdId!)
            await waitFor(() => store.scheduleRuns.get(first.run.id)?.status === 'success')

            // Second run: same window, no new session, no second spawn.
            const second = engine.runScheduleNow(schedule.id, NS)
            expect(second.outcome).toBe('started')
            if (second.outcome !== 'started') throw new Error('unreachable')
            await waitFor(() => env.sends.length === 2)
            expect(env.sends[1]).toEqual({ sessionId: createdId!, text: '整理今天的资料' })
            expect(env.spawnCalls).toHaveLength(1)
            expect(store.sessions.getSessionsByNamespace(NS)).toHaveLength(sessionsBefore + 1)
            expect(store.schedules.get(schedule.id, NS)?.targetSessionId).toBe(createdId)
        } finally {
            unsubscribe()
            engine.stop()
            store.close()
        }
    })

    it('reopens an archived marked routine window without losing its marker', async () => {
        const store = new Store(':memory:')
        const session = store.sessions.getOrCreateSession('marked-archived-window', {
            path: WORKSPACE,
            host: 'localhost',
            machineId: MACHINE,
            flavor: 'agy',
            agySessionId: 'agy-conv-2',
            lifecycleState: 'archived',
            archivedBy: 'hub',
            archiveReason: 'inactivity',
            routineWorkspace: true,
            routineScheduleId: 'schedule-keep'
        }, null, NS)
        const schedule = createRoutine(store, { targetSessionId: session.id })
        const engine = createEngine(store)
        const env = stubWakeEnvironment(engine, store)
        try {
            const started = engine.runScheduleNow(schedule.id, NS)
            expect(started.outcome).toBe('started')
            if (started.outcome !== 'started') throw new Error('unreachable')
            await waitFor(() => env.sends.length === 1)
            expect(env.sends[0]?.sessionId).toBe(session.id)

            const metadata = store.sessions.getSession(session.id)?.metadata as Record<string, unknown> | null
            expect(metadata?.lifecycleState).toBeUndefined()
            expect(metadata?.archivedBy).toBeUndefined()
            expect(metadata?.routineWorkspace).toBe(true)
            expect(metadata?.routineScheduleId).toBe('schedule-keep')

            finishRunOnReady(engine, session.id)
            await waitFor(() => store.scheduleRuns.get(started.run.id)?.status === 'success')
        } finally {
            engine.stop()
            store.close()
        }
    })

    it('does not bypass an archived-fork reservation', async () => {
        const store = new Store(':memory:')
        const session = store.sessions.getOrCreateSession('archived-fork-window', {
            path: WORKSPACE,
            host: 'localhost',
            machineId: MACHINE,
            flavor: 'codex',
            codexSessionId: 'codex-conv-1',
            lifecycleState: 'archived',
            archivedBy: 'hub',
            archiveReason: 'inactivity',
            codexArchivedFork: {
                operationId: '00000000-0000-4000-8000-000000000001',
                childSessionId: '00000000-0000-4000-8000-000000000002'
            }
        }, null, NS)
        const schedule = createRoutine(store, { targetSessionId: session.id })
        const engine = createEngine(store)
        const env = stubWakeEnvironment(engine, store)
        try {
            const started = engine.runScheduleNow(schedule.id, NS)
            expect(started.outcome).toBe('started')
            if (started.outcome !== 'started') throw new Error('unreachable')
            await waitFor(() => store.scheduleRuns.get(started.run.id)?.status === 'failed')
            expect(store.scheduleRuns.get(started.run.id)?.error)
                .toContain('Archived fork is in progress')
            expect(env.spawnCalls).toHaveLength(0)
            expect(env.sends).toHaveLength(0)
            const metadata = store.sessions.getSession(session.id)?.metadata as Record<string, unknown> | null
            expect(metadata?.lifecycleState).toBe('archived')
            expect(metadata?.archivedBy).toBe('hub')
        } finally {
            engine.stop()
            store.close()
        }
    })

    it('creates a target-less routine and binds its window on the first run', async () => {
        const store = new Store(':memory:')
        const engine = createEngine(store)
        const env = stubWakeEnvironment(engine, store)
        try {
            const schedule = engine.createSchedule(NS, {
                title: '晨间任务',
                alias: '早间整理',
                kind: 'daily',
                atTime: '09:00',
                timezone: 'Asia/Shanghai',
                runMode: 'agent',
                prompt: '整理今天的资料',
                workspace: WORKSPACE
            })
            expect(schedule.runMode).toBe('agent')
            expect(schedule.targetSessionId).toBeNull()

            const sessionsBefore = store.sessions.getSessionsByNamespace(NS).length
            const first = engine.runScheduleNow(schedule.id, NS)
            expect(first.outcome).toBe('started')
            if (first.outcome !== 'started') throw new Error('unreachable')

            await waitFor(() => env.sends.length === 1)
            const createdId = store.schedules.get(schedule.id, NS)?.targetSessionId
            expect(createdId).toBeTruthy()
            if (!createdId) throw new Error('work window id missing')
            expect(env.sends[0]).toEqual({ sessionId: createdId, text: '整理今天的资料' })
            expect(env.spawnCalls).toHaveLength(1)
            expect(store.sessions.getSession(createdId)?.metadata).toMatchObject({
                name: '任务 · 早间整理',
                routineWorkspace: true,
                routineScheduleId: schedule.id
            })

            finishRunOnReady(engine, createdId)
            await waitFor(() => store.scheduleRuns.get(first.run.id)?.status === 'success')

            const second = engine.runScheduleNow(schedule.id, NS)
            expect(second.outcome).toBe('started')
            if (second.outcome !== 'started') throw new Error('unreachable')
            await waitFor(() => env.sends.length === 2)
            expect(env.sends[1]).toEqual({ sessionId: createdId, text: '整理今天的资料' })
            expect(env.spawnCalls).toHaveLength(1)
            expect(store.sessions.getSessionsByNamespace(NS)).toHaveLength(sessionsBefore + 1)
            expect(store.schedules.get(schedule.id, NS)?.targetSessionId).toBe(createdId)
        } finally {
            engine.stop()
            store.close()
        }
    })

    it('fails the run with a clear error when no machine can host the window', async () => {
        const store = new Store(':memory:')
        const schedule = createRoutine(store)
        const engine = createEngine(store)
        stubWakeEnvironment(engine, store, { machines: false })
        try {
            const started = engine.runScheduleNow(schedule.id, NS)
            expect(started.outcome).toBe('started')
            if (started.outcome !== 'started') throw new Error('unreachable')
            await waitFor(() => store.scheduleRuns.get(started.run.id)?.status === 'failed')
            expect(store.scheduleRuns.get(started.run.id)?.error)
                .toContain('routine workspace rebuild failed')
            expect(store.scheduleRuns.get(started.run.id)?.error).toContain('no online machine')
            expect(store.schedules.get(schedule.id, NS)?.targetSessionId).toBe('ghost-target')
        } finally {
            engine.stop()
            store.close()
        }
    })
})
