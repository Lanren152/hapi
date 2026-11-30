import { describe, expect, it, spyOn } from 'bun:test'
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import type { SyncEvent } from '@hapi/protocol/types'
import { RpcRegistry } from '../socket/rpcRegistry'
import { Store } from '../store'
import type { StoredScheduleRun } from '../store/types'
import { SyncEngine } from './syncEngine'

const ROUTINE_RESULT_FIXTURE = readFileSync(
    join(import.meta.dir, '..', '..', '..', 'shared', 'src', 'fixtures', 'routine-result.example.json'),
    'utf8'
)

function createEngine(store: Store) {
    return new SyncEngine(
        store,
        { of: () => ({ to: () => ({ emit() {} }) }) } as never,
        new RpcRegistry(),
        { broadcast() {} } as never
    )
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

function setupAgentRoutine(store: Store, outputPath: string | null = null) {
    const session = store.sessions.getOrCreateSession('agent-target', { path: '/tmp/project' }, null, 'default')
    const schedule = store.schedules.createManual('default', {
        title: '晨间任务',
        kind: 'daily',
        atTime: '09:00',
        timezone: 'Asia/Shanghai',
        runMode: 'agent',
        prompt: '整理今天的资料',
        targetSessionId: session.id,
        outputPath
    }, Date.UTC(2026, 10, 24, 0, 0))
    return { session, schedule }
}

describe('agent routine runner', () => {
    it('validates agent prompt/target and reminder-only fields', () => {
        const store = new Store(':memory:')
        const session = store.sessions.getOrCreateSession('target', { path: '/tmp/project' }, null, 'default')
        const engine = createEngine(store)
        try {
            expect(() => engine.createSchedule('default', {
                title: '坏 agent',
                kind: 'daily',
                atTime: '09:00',
                timezone: 'Asia/Shanghai',
                runMode: 'agent',
                prompt: 'do it',
                targetSessionId: 'missing-session'
            })).toThrow('targetSessionId')

            expect(() => engine.createSchedule('default', {
                title: '提醒带 prompt',
                kind: 'daily',
                atTime: '09:00',
                timezone: 'Asia/Shanghai',
                prompt: 'do it'
            })).toThrow('prompt')

            const created = engine.createSchedule('default', {
                title: '好 agent',
                kind: 'daily',
                atTime: '09:00',
                timezone: 'Asia/Shanghai',
                runMode: 'agent',
                prompt: 'do it',
                targetSessionId: session.id
            })
            expect(created.runMode).toBe('agent')
            expect(created.targetSessionId).toBe(session.id)

            const autoTarget = engine.createSchedule('default', {
                title: '待建窗口',
                kind: 'daily',
                atTime: '09:00',
                timezone: 'Asia/Shanghai',
                runMode: 'agent',
                prompt: 'do it'
            })
            expect(autoTarget.runMode).toBe('agent')
            expect(autoTarget.targetSessionId).toBeNull()

            // Supplying an id still requires it to exist in this namespace.
            expect(() => engine.updateSchedule(autoTarget.id, 'default', {
                targetSessionId: 'missing-session'
            })).toThrow('targetSessionId')
        } finally {
            engine.stop()
            store.close()
        }
    })

    it('finishes on ready with summary and 24h output stats', async () => {
        const store = new Store(':memory:')
        const dir = mkdtempSync(join(tmpdir(), 'hapi-schedule-output-'))
        writeFileSync(join(dir, 'new.txt'), 'new')
        const { session, schedule } = setupAgentRoutine(store, dir)
        store.messages.addMessage(session.id, {
            role: 'agent',
            content: {
                type: 'output',
                data: { type: 'assistant', message: { content: '今天的资料已经整理完毕。' } }
            }
        }, undefined)
        const engine = createEngine(store)
        const events: SyncEvent[] = []
        const sends: Array<{ sessionId: string; text: string }> = []
        const unsubscribe = engine.subscribe((event) => events.push(event))
        ;(engine as unknown as { getSession: (id: string) => unknown }).getSession = (id: string) => ({
            id,
            namespace: 'default',
            active: true,
            metadata: { path: '/tmp/project' }
        })
        ;(engine as unknown as {
            sendMessage: (id: string, payload: { text: string }) => Promise<void>
        }).sendMessage = async (id, payload) => {
            sends.push({ sessionId: id, text: payload.text })
        }

        try {
            const started = engine.runScheduleNow(schedule.id, 'default')
            expect(started.outcome).toBe('started')
            if (started.outcome !== 'started') throw new Error('unreachable')
            await waitFor(() => sends.length === 1)
            expect(sends[0]?.text).toBe('整理今天的资料')
            await new Promise((resolve) => setTimeout(resolve, 20))

            ;(engine as unknown as { handleRealtimeEvent: (event: unknown) => void })
                .handleRealtimeEvent({
                    type: 'message-received',
                    namespace: 'default',
                    sessionId: session.id,
                    message: {
                        id: 'ready-1',
                        seq: 1,
                        createdAt: Date.now(),
                        content: { type: 'event', data: { type: 'ready' } }
                    }
                })
            await waitFor(() => {
                const run = store.scheduleRuns.get(started.run.id)
                return run?.status === 'success'
            })

            const run = store.scheduleRuns.get(started.run.id)!
            expect(run.summary).toContain('今天的资料')
            expect(run.outputCount).toBe(1)
            expect(run.outputLatestAt).toBeGreaterThan(0)
            expect(store.schedules.get(schedule.id, 'default')?.lastOutputCount).toBe(1)
            expect(events.some((event) => event.type === 'schedule-run-finished')).toBe(true)
        } finally {
            unsubscribe()
            engine.stop()
            store.close()
            rmSync(dir, { recursive: true, force: true, maxRetries: 10, retryDelay: 50 })
        }
    })

    it('schedules the default agent routine deadline at 90 minutes', () => {
        const store = new Store(':memory:')
        const { schedule } = setupAgentRoutine(store)
        const engine = createEngine(store)
        const timeoutSpy = spyOn(globalThis, 'setTimeout')
        ;(engine as unknown as { getSession: (id: string) => unknown }).getSession = (id: string) => ({
            id,
            namespace: 'default',
            active: true,
            metadata: { path: '/tmp/project' }
        })
        ;(engine as unknown as { sendMessage: () => Promise<void> }).sendMessage = async () => undefined

        try {
            const started = engine.runScheduleNow(schedule.id, 'default')
            expect(started.outcome).toBe('started')
            expect(timeoutSpy.mock.calls.some(([, delayMs]) => delayMs === 90 * 60 * 1000)).toBe(true)
        } finally {
            timeoutSpy.mockRestore()
            engine.stop()
            store.close()
        }
    })

    it('persists routine-result on success and keeps the next failed run empty', async () => {
        const store = new Store(':memory:')
        const { session, schedule } = setupAgentRoutine(store)
        const engine = createEngine(store)
        ;(engine as unknown as { getSession: (id: string) => unknown }).getSession = (id: string) => ({
            id,
            namespace: 'default',
            active: true,
            metadata: { path: '/tmp/project' }
        })
        ;(engine as unknown as { sendMessage: () => Promise<void> }).sendMessage = async () => undefined
        store.messages.addMessage(session.id, {
            role: 'agent',
            content: {
                type: 'codex',
                data: { type: 'message', message: 'Report before.\n\nReport after.' }
            }
        }, undefined)

        try {
            const started = engine.runScheduleNow(schedule.id, 'default')
            expect(started.outcome).toBe('started')
            if (started.outcome !== 'started') throw new Error('unreachable')
            await waitFor(() => store.scheduleRuns.get(started.run.id)?.status === 'running')
            engine.handleRoutineResultText(session.id, ROUTINE_RESULT_FIXTURE)
            engine.handleRealtimeEvent({
                type: 'message-received',
                namespace: 'default',
                sessionId: session.id,
                message: {
                    id: 'ready-result',
                    seq: 2,
                    localId: null,
                    createdAt: Date.now(),
                    content: { type: 'event', data: { type: 'ready' } }
                }
            })
            await waitFor(() => store.scheduleRuns.get(started.run.id)?.status === 'success')
            const success = store.scheduleRuns.get(started.run.id)!
            expect(success.result?.kind).toBe('daily-report')
            expect(success.summary).toContain('Report before.')
            expect(success.summary).not.toContain('routine-result')

            ;(engine as unknown as { scheduleRunTimeoutMs: number }).scheduleRunTimeoutMs = 20
            const failed = engine.runScheduleNow(schedule.id, 'default')
            expect(failed.outcome).toBe('started')
            if (failed.outcome !== 'started') throw new Error('unreachable')
            await waitFor(() => store.scheduleRuns.get(failed.run.id)?.status === 'timeout')
            expect(store.scheduleRuns.get(failed.run.id)?.result).toBeNull()
        } finally {
            engine.stop()
            store.close()
        }
    })

    it('times out after the configured deadline', async () => {
        const store = new Store(':memory:')
        const { session, schedule } = setupAgentRoutine(store)
        const engine = createEngine(store)
        ;(engine as unknown as { scheduleRunTimeoutMs: number }).scheduleRunTimeoutMs = 20
        ;(engine as unknown as { getSession: (id: string) => unknown }).getSession = (id: string) => ({
            id,
            namespace: 'default',
            active: true,
            metadata: { path: '/tmp/project' }
        })
        ;(engine as unknown as { sendMessage: () => Promise<void> }).sendMessage = async () => undefined

        try {
            const started = engine.runScheduleNow(schedule.id, 'default')
            expect(started.outcome).toBe('started')
            if (started.outcome !== 'started') throw new Error('unreachable')
            await waitFor(() => store.scheduleRuns.get(started.run.id)?.status === 'timeout')
            expect(store.scheduleRuns.get(started.run.id)?.error).toBe('timeout')
        } finally {
            engine.stop()
            store.close()
        }
    })

    it('runs a reminder manually as a due event plus success record', () => {
        const store = new Store(':memory:')
        const schedule = store.schedules.createManual('default', {
            title: '手动提醒',
            kind: 'daily',
            atTime: '09:00',
            timezone: 'Asia/Shanghai'
        }, Date.UTC(2026, 10, 24, 0, 0))
        const engine = createEngine(store)
        const events: SyncEvent[] = []
        engine.subscribe((event) => events.push(event))
        try {
            const result = engine.runScheduleNow(schedule.id, 'default')
            expect(result.outcome).toBe('started')
            if (result.outcome !== 'started') throw new Error('unreachable')
            expect(result.run.status).toBe('success')
            expect(events.some((event) => event.type === 'schedule-due')).toBe(true)
            expect(events.some((event) => event.type === 'schedule-run-finished')).toBe(true)
        } finally {
            engine.stop()
            store.close()
        }
    })

    it('closes orphaned running runs on hub restart', () => {
        const store = new Store(':memory:')
        const { schedule } = setupAgentRoutine(store)
        const run = store.scheduleRuns.start({
            scheduleId: schedule.id,
            namespace: 'default',
            trigger: 'schedule',
            startedAt: Date.now() - 60_000,
            sessionId: null
        })!
        const engine = createEngine(store)
        try {
            const recovered = store.scheduleRuns.get(run.id)
            expect(recovered?.status).toBe('timeout')
            expect(recovered?.error).toBe('interrupted')
        } finally {
            engine.stop()
            store.close()
        }
    })

    it('rejects a second run while one is in progress', async () => {
        const store = new Store(':memory:')
        const { schedule } = setupAgentRoutine(store)
        const engine = createEngine(store)
        ;(engine as unknown as { getSession: (id: string) => unknown }).getSession = (id: string) => ({
            id,
            namespace: 'default',
            active: true,
            metadata: { path: '/tmp/project' }
        })
        ;(engine as unknown as { sendMessage: () => Promise<void> }).sendMessage = async () => undefined
        try {
            expect(engine.runScheduleNow(schedule.id, 'default').outcome).toBe('started')
            expect(engine.runScheduleNow(schedule.id, 'default').outcome).toBe('running-exists')
        } finally {
            engine.stop()
            store.close()
        }
    })

    it('chains an agent downstream once and renders upstream placeholders', async () => {
        const store = new Store(':memory:')
        const target = store.sessions.getOrCreateSession('chain-target', { path: '/tmp/chain' }, null, 'default')
        const upstream = store.schedules.createManual('default', {
            title: '晨间数据',
            alias: '早间数据检查',
            kind: 'daily',
            atTime: '09:00',
            timezone: 'Asia/Shanghai'
        }, Date.UTC(2026, 10, 24, 0, 0))
        const downstream = store.schedules.createManual('default', {
            title: '汇总任务',
            kind: 'daily',
            atTime: '09:00',
            timezone: 'Asia/Shanghai',
            runMode: 'agent',
            prompt: '上游 {{upstream.title}}（{{upstream.alias}}）状态 {{upstream.status}}，产出 {{upstream.outputCount}} 个，最新 {{upstream.outputLatestAt}}，上次运行 {{upstream.lastRunAt}}。',
            targetSessionId: target.id,
            triggerType: 'after',
            afterScheduleId: upstream.id
        }, Date.UTC(2026, 10, 24, 0, 0))
        const engine = createEngine(store)
        const sends: Array<{ sessionId: string; text: string }> = []
        const events: SyncEvent[] = []
        const unsubscribe = engine.subscribe((event) => events.push(event))
        ;(engine as unknown as { getSession: (id: string) => unknown }).getSession = (id: string) => ({
            id,
            namespace: 'default',
            active: true,
            metadata: { path: '/tmp/chain' }
        })
        ;(engine as unknown as {
            sendMessage: (id: string, payload: { text: string }) => Promise<void>
        }).sendMessage = async (id, payload) => {
            sends.push({ sessionId: id, text: payload.text })
        }

        try {
            const started = engine.runScheduleNow(upstream.id, 'default')
            expect(started.outcome).toBe('started')
            if (started.outcome !== 'started') throw new Error('unreachable')
            await waitFor(() => sends.length === 1)
            expect(sends[0]).toEqual({
                sessionId: target.id,
                text: '上游 晨间数据（早间数据检查）状态 success，产出 0 个，最新 无，上次运行 无。'
            })

            const chainRun = store.scheduleRuns.list(downstream.id)[0]!
            expect(chainRun.trigger).toBe('chain')
            expect(chainRun.triggeredByRunId).toBe(started.run.id)
            expect(chainRun.status).toBe('running')

            // Same upstream run must never start the downstream twice.
            const trigger = (engine as unknown as {
                triggerAfterSchedules: (run: StoredScheduleRun) => void
            }).triggerAfterSchedules.bind(engine)
            trigger(started.run)
            trigger(started.run)
            expect(store.scheduleRuns.list(downstream.id)).toHaveLength(1)
            await new Promise((resolve) => setTimeout(resolve, 20))
            expect(sends).toHaveLength(1)

            const finished = events.find((event) =>
                event.type === 'schedule-run-finished' && event.runId === started.run.id
            )
            expect(finished).toMatchObject({
                type: 'schedule-run-finished',
                status: 'success',
                notifyMode: 'always'
            })
        } finally {
            unsubscribe()
            engine.stop()
            store.close()
        }
    })

    it('records a failed chain delivery and does not retry it', async () => {
        const store = new Store(':memory:')
        const target = store.sessions.getOrCreateSession('chain-fail', { path: '/tmp/chain' }, null, 'default')
        const upstream = store.schedules.createManual('default', {
            title: '上游',
            kind: 'daily',
            atTime: '09:00',
            timezone: 'Asia/Shanghai'
        }, Date.UTC(2026, 10, 24, 0, 0))
        const downstream = store.schedules.createManual('default', {
            title: '下游',
            kind: 'daily',
            atTime: '09:00',
            timezone: 'Asia/Shanghai',
            runMode: 'agent',
            prompt: '处理 {{upstream.title}}',
            targetSessionId: target.id,
            triggerType: 'after',
            afterScheduleId: upstream.id
        }, Date.UTC(2026, 10, 24, 0, 0))
        const engine = createEngine(store)
        ;(engine as unknown as { getSession: (id: string) => unknown }).getSession = (id: string) => ({
            id,
            namespace: 'default',
            active: true,
            metadata: { path: '/tmp/chain' }
        })
        ;(engine as unknown as { sendMessage: () => Promise<void> }).sendMessage = async () => {
            throw new Error('send boom')
        }

        try {
            const started = engine.runScheduleNow(upstream.id, 'default')
            if (started.outcome !== 'started') throw new Error('unreachable')
            await waitFor(() => store.scheduleRuns.list(downstream.id)[0]?.status === 'failed')
            expect(store.scheduleRuns.list(downstream.id)[0]?.error).toBe('send boom')

            ;(engine as unknown as {
                triggerAfterSchedules: (run: StoredScheduleRun) => void
            }).triggerAfterSchedules(started.run)
            expect(store.scheduleRuns.list(downstream.id)).toHaveLength(1)
        } finally {
            engine.stop()
            store.close()
        }
    })

    it('chains from a Windows snapshot completion', async () => {
        const store = new Store(':memory:')
        const target = store.sessions.getOrCreateSession('chain-windows', { path: '/tmp/chain' }, null, 'default')
        const engine = createEngine(store)
        const sends: string[] = []
        const events: SyncEvent[] = []
        const unsubscribe = engine.subscribe((event) => events.push(event))
        ;(engine as unknown as { getSession: (id: string) => unknown }).getSession = (id: string) => ({
            id,
            namespace: 'default',
            active: true,
            metadata: { path: '/tmp/chain' }
        })
        ;(engine as unknown as {
            sendMessage: (id: string, payload: { text: string }) => Promise<void>
        }).sendMessage = async (_id, payload) => {
            sends.push(payload.text)
        }

        try {
            const baseline = engine.upsertWindowsSchedules('default', [{
                externalId: '\\DouyinMonitor',
                title: '抖音监控',
                kind: 'daily',
                atTime: '09:17',
                timezone: 'Asia/Shanghai',
                nextAt: 1_700_000_000_000,
                lastRunAt: 1_700_000_000_000,
                lastResult: 0,
                lastOutputCount: 5
            }])
            expect(baseline.finishedRuns).toHaveLength(0)
            const windowsId = baseline.changedIds[0]!
            const downstream = engine.createSchedule('default', {
                title: '抖音汇总',
                kind: 'daily',
                atTime: '09:00',
                timezone: 'Asia/Shanghai',
                runMode: 'agent',
                prompt: '{{upstream.title}} 新增 {{upstream.outputCount}} 个产出',
                targetSessionId: target.id,
                triggerType: 'after',
                afterScheduleId: windowsId
            })

            const advanced = engine.upsertWindowsSchedules('default', [{
                externalId: '\\DouyinMonitor',
                title: '抖音监控',
                kind: 'daily',
                atTime: '09:17',
                timezone: 'Asia/Shanghai',
                nextAt: 1_700_000_100_000,
                lastRunAt: 1_700_000_100_000,
                lastResult: 0
            }])
            expect(advanced.finishedRuns).toHaveLength(1)
            await waitFor(() => sends.length === 1)
            expect(sends[0]).toBe('抖音监控 新增 5 个产出')

            const chainRun = store.scheduleRuns.list(downstream.id)[0]!
            expect(chainRun.trigger).toBe('chain')
            expect(chainRun.triggeredByRunId).toBe(advanced.finishedRuns[0]!.id)
            expect(events.some((event) =>
                event.type === 'schedule-run-finished'
                && event.runId === advanced.finishedRuns[0]!.id
                && event.notifyMode === 'failure'
            )).toBe(true)
        } finally {
            unsubscribe()
            engine.stop()
            store.close()
        }
    })
})
