import { describe, expect, it, vi } from 'vitest'
import type { AxiosInstance } from 'axios'
import { PingPeerError } from '@/modules/pingPeer/pingPeer'
import { spawnChildSession } from './spawnSession'

type MockResponse = { status: number; data: unknown }

function createHttpMock(handlers: {
    post?: (url: string, body?: unknown) => MockResponse | Promise<MockResponse>
    get?: (url: string) => MockResponse | Promise<MockResponse>
}) {
    return {
        post: vi.fn(async (url: string, body?: unknown) => {
            if (!handlers.post) throw new Error(`unexpected POST ${url}`)
            return handlers.post(url, body)
        }),
        get: vi.fn(async (url: string) => {
            if (!handlers.get) throw new Error(`unexpected GET ${url}`)
            return handlers.get(url)
        })
    }
}

const PARENT_ID = 'parent-0000-0000-0000-000000000000'
const CHILD_ID = 'child-1111-1111-1111-111111111111'

describe('spawnChildSession', () => {
    it('spawns via the parent session and delivers the first prompt', async () => {
        const http = createHttpMock({
            post: (url, body) => {
                if (url.endsWith('/api/auth')) return { status: 200, data: { token: 'jwt' } }
                if (url.endsWith(`/api/sessions/${PARENT_ID}/spawn-child`)) {
                    expect(body).toEqual({ directory: '/work/child', label: '研究员', agent: 'claude' })
                    return { status: 200, data: { type: 'success', sessionId: CHILD_ID } }
                }
                if (url.endsWith(`/api/sessions/${CHILD_ID}/messages`)) {
                    const text = (body as { text: string }).text
                    // Identity header first, then the supervisor's prompt.
                    expect(text).toContain('[会话身份]')
                    expect(text).toContain(`(${PARENT_ID})`)
                    expect(text).toContain('请调研接口')
                    return { status: 200, data: { ok: true } }
                }
                throw new Error(`unexpected POST ${url}`)
            },
            get: (url) => {
                if (url.endsWith(`/api/sessions/${PARENT_ID}`)) {
                    return {
                        status: 200,
                        data: { session: { id: PARENT_ID, active: true, metadata: { name: '主会话', path: '/work/parent' } } }
                    }
                }
                if (url.endsWith(`/api/sessions/${CHILD_ID}`)) {
                    return {
                        status: 200,
                        data: { session: { id: CHILD_ID, active: true, metadata: { name: '研究员' } } }
                    }
                }
                throw new Error(`unexpected GET ${url}`)
            }
        })

        const result = await spawnChildSession({
            parentSessionId: PARENT_ID,
            directory: '/work/child',
            label: '研究员',
            agent: 'claude',
            prompt: '请调研接口',
            accessToken: 'tok',
            http: http as unknown as AxiosInstance
        })

        expect(result).toEqual({
            sessionId: CHILD_ID,
            name: '研究员',
            promptDelivered: true
        })
    })

    it('omits directory so the child shares the parent workspace', async () => {
        let spawnBody: unknown = null
        const http = createHttpMock({
            post: (url, body) => {
                if (url.endsWith('/api/auth')) return { status: 200, data: { token: 'jwt' } }
                if (url.endsWith('/spawn-child')) {
                    spawnBody = body
                    return { status: 200, data: { type: 'success', sessionId: CHILD_ID } }
                }
                throw new Error(`unexpected POST ${url}`)
            },
            get: () => ({
                status: 200,
                data: { session: { id: CHILD_ID, active: false, metadata: { name: '子任务' } } }
            })
        })

        await spawnChildSession({
            parentSessionId: PARENT_ID,
            accessToken: 'tok',
            http: http as unknown as AxiosInstance
        })

        expect(spawnBody).not.toHaveProperty('directory')
    })

    it('creates the session without waiting when no prompt is given', async () => {
        const http = createHttpMock({
            post: (url) => {
                if (url.endsWith('/api/auth')) return { status: 200, data: { token: 'jwt' } }
                if (url.endsWith('/spawn-child')) return { status: 200, data: { type: 'success', sessionId: CHILD_ID } }
                throw new Error(`unexpected POST ${url}`)
            },
            get: () => ({
                status: 200,
                data: { session: { id: CHILD_ID, active: false, metadata: { name: '子任务' } } }
            })
        })

        const result = await spawnChildSession({
            parentSessionId: PARENT_ID,
            directory: '/work/child',
            accessToken: 'tok',
            http: http as unknown as AxiosInstance
        })

        expect(result.promptDelivered).toBe(false)
        expect(result.name).toBe('子任务')
        // Only the session read; no message POST, no active polling loop.
        expect(http.post).toHaveBeenCalledTimes(2)
    })

    it('surfaces hub spawn errors', async () => {
        const http = createHttpMock({
            post: (url) => {
                if (url.endsWith('/api/auth')) return { status: 200, data: { token: 'jwt' } }
                return {
                    status: 200,
                    data: { type: 'error', message: 'outside workspace roots', code: 'outside_workspace_roots' }
                }
            }
        })

        await expect(spawnChildSession({
            parentSessionId: PARENT_ID,
            directory: '/etc',
            accessToken: 'tok',
            http: http as unknown as AxiosInstance
        })).rejects.toMatchObject({ code: 'spawn_failed' })
    })

    it('keeps the session and warns when the child never comes online', async () => {
        let clock = 0
        const http = createHttpMock({
            post: (url) => {
                if (url.endsWith('/api/auth')) return { status: 200, data: { token: 'jwt' } }
                if (url.endsWith('/spawn-child')) return { status: 200, data: { type: 'success', sessionId: CHILD_ID } }
                throw new Error(`unexpected POST ${url}`)
            },
            get: () => ({
                status: 200,
                data: { session: { id: CHILD_ID, active: false, metadata: {} } }
            })
        })

        const result = await spawnChildSession({
            parentSessionId: PARENT_ID,
            directory: '/work/child',
            prompt: '开始吧',
            waitActiveSecs: 1,
            accessToken: 'tok',
            now: () => clock,
            sleep: async (ms) => { clock += ms },
            http: http as unknown as AxiosInstance
        })

        expect(result.sessionId).toBe(CHILD_ID)
        expect(result.promptDelivered).toBe(false)
        expect(result.warning).toContain('首条提示词未送达')
        expect(http.post).toHaveBeenCalledTimes(2)
    })

    it('validates required arguments', async () => {
        await expect(spawnChildSession({
            parentSessionId: '',
            directory: '/work/child',
            accessToken: 'tok'
        })).rejects.toBeInstanceOf(PingPeerError)
        await expect(spawnChildSession({
            parentSessionId: PARENT_ID,
            directory: '  ',
            accessToken: 'tok'
        })).rejects.toBeInstanceOf(PingPeerError)
    })
})
