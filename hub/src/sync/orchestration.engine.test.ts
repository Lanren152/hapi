import { describe, expect, it } from 'bun:test'
import { Store } from '../store'
import { RpcRegistry } from '../socket/rpcRegistry'
import { SyncEngine } from './syncEngine'

/**
 * End-to-end wiring for session-spawned-session orchestration: the stub keeps
 * parentSessionId/label through CLI adoption, a child turn end wakes the
 * parent, and a child exit tells it the session is gone.
 */
describe('SyncEngine orchestration notifications', () => {
    it('notifies the parent on child turn end and exit', async () => {
        const store = new Store(':memory:')
        const io = { of: () => ({ to: () => ({ emit() {} }) }) }
        const engine = new SyncEngine(store, io as never, new RpcRegistry(), { broadcast() {} } as never)

        try {
            engine.getOrCreateMachine(
                'machine-1',
                { host: 'localhost', platform: 'linux', happyCliVersion: '0.1.0' },
                null,
                'default'
            )
            engine.handleMachineAlive({ machineId: 'machine-1', time: Date.now() })

            const parent = engine.getOrCreateSession(
                'parent-tag',
                { path: '/work/parent', host: 'localhost', flavor: 'claude', machineId: 'machine-1' },
                null,
                'default'
            )

            let reserved: string | undefined
            ;(engine as unknown as { rpcGateway: { spawnSession: unknown } }).rpcGateway.spawnSession =
                async (...args: unknown[]) => {
                    reserved = args[17] as string | undefined
                    return { type: 'success' as const, sessionId: reserved! }
                }

            const result = await engine.spawnSession(
                'machine-1',
                '/work/child',
                'claude',
                undefined,
                undefined,
                undefined,
                undefined,
                undefined,
                undefined,
                undefined,
                undefined,
                undefined,
                undefined,
                undefined,
                undefined,
                undefined,
                'default',
                { parentSessionId: parent.id, label: '研究员' }
            )
            expect(result.type).toBe('success')
            const childId = result.type === 'success' ? result.sessionId : ''
            expect(childId.length).toBeGreaterThan(0)

            // The stub carries the orchestration fields before the CLI adopts it.
            const stubMeta = store.sessions.getSession(childId)?.metadata as
                | { parentSessionId?: string; name?: string }
                | null
            expect(stubMeta?.parentSessionId).toBe(parent.id)
            expect(stubMeta?.name).toBe('研究员')

            // The child CLI adopts the stub with its own create-time metadata,
            // which does not know the parent.
            store.sessions.adoptPreallocatedSession(
                childId,
                'cli-child-tag',
                {
                    path: '/work/child',
                    host: 'localhost',
                    flavor: 'claude',
                    machineId: 'machine-1',
                    startedBy: 'runner',
                    startedFromRunner: true
                },
                {},
                'default'
            )
            const adoptedMeta = store.sessions.getSession(childId)?.metadata as
                | { parentSessionId?: string; name?: string }
                | null
            expect(adoptedMeta?.parentSessionId).toBe(parent.id)
            expect(adoptedMeta?.name).toBe('研究员')

            const deliveries: Array<{ sessionId: string; text: string }> = []
            ;(engine as unknown as {
                sendMessage: (sessionId: string, payload: { text: string }) => Promise<void>
            }).sendMessage = async (sessionId, payload) => {
                deliveries.push({ sessionId, text: payload.text })
            }

            engine.handleSessionAlive({ sid: childId, time: Date.now(), thinking: true })
            expect(deliveries).toHaveLength(0)

            engine.handleSessionAlive({ sid: childId, time: Date.now(), thinking: false })
            expect(deliveries).toHaveLength(1)
            expect(deliveries[0]?.sessionId).toBe(parent.id)
            expect(deliveries[0]?.text).toContain('[子会话完成]')
            expect(deliveries[0]?.text).toContain(childId)

            engine.handleSessionEnd({ sid: childId, time: Date.now() })
            expect(deliveries).toHaveLength(2)
            expect(deliveries[1]?.sessionId).toBe(parent.id)
            expect(deliveries[1]?.text).toContain('[子会话结束]')
        } finally {
            engine.stop()
        }
    })

    it('steers a child receipt into an actively steerable parent turn', async () => {
        const store = new Store(':memory:')
        const io = { of: () => ({ to: () => ({ emit() {} }) }) }
        const engine = new SyncEngine(store, io as never, new RpcRegistry(), { broadcast() {} } as never)

        try {
            const parent = engine.getOrCreateSession(
                'parent-steer-tag',
                { path: '/work/parent', host: 'localhost', flavor: 'claude', machineId: 'machine-1' },
                null,
                'default'
            )
            const live = engine.getSession(parent.id)!
            live.active = true
            live.thinking = true
            live.agentState = { steeringActive: true } as never

            const deliveries: Array<{ text: string; localId?: string | null }> = []
            const steered: string[] = []
            ;(engine as unknown as {
                sendMessage: (sessionId: string, payload: { text: string; localId?: string | null }) => Promise<void>
            }).sendMessage = async (_sessionId, payload) => {
                deliveries.push(payload)
            }
            ;(engine as unknown as {
                steerQueuedMessage: (sessionId: string, messageId: string) => Promise<unknown>
            }).steerQueuedMessage = async (_sessionId, messageId) => {
                steered.push(messageId)
                return { status: 'steered', localId: messageId }
            }

            ;(engine as unknown as {
                deliverChildNotification: (notice: { parentSessionId: string; text: string }) => void
            }).deliverChildNotification({
                parentSessionId: parent.id,
                text: '[子会话完成] 「甲」(child-1) 完成了一轮工作。\n摘要：完成。'
            })
            await new Promise((resolve) => setTimeout(resolve, 0))

            expect(deliveries).toHaveLength(1)
            expect(deliveries[0]?.localId).toMatch(/^orchestrator-/)
            expect(steered).toEqual([deliveries[0]?.localId ?? ''])
        } finally {
            engine.stop()
        }
    })

    it('does not notify for sessions without a parent', () => {
        const store = new Store(':memory:')
        const io = { of: () => ({ to: () => ({ emit() {} }) }) }
        const engine = new SyncEngine(store, io as never, new RpcRegistry(), { broadcast() {} } as never)

        try {
            const root = engine.getOrCreateSession(
                'root-tag',
                { path: '/work/root', host: 'localhost', flavor: 'claude', machineId: 'machine-1' },
                null,
                'default'
            )

            const deliveries: unknown[] = []
            ;(engine as unknown as { sendMessage: (...args: unknown[]) => Promise<void> }).sendMessage =
                async (...args: unknown[]) => {
                    deliveries.push(args)
                }

            engine.handleSessionAlive({ sid: root.id, time: Date.now(), thinking: true })
            engine.handleSessionAlive({ sid: root.id, time: Date.now(), thinking: false })
            engine.handleSessionEnd({ sid: root.id, time: Date.now() })

            expect(deliveries).toHaveLength(0)
        } finally {
            engine.stop()
        }
    })
})
