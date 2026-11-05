import { describe, expect, it, vi } from 'vitest'
import type { AxiosInstance } from 'axios'
import { PingPeerError } from '@/modules/pingPeer/pingPeer'
import { respondPeerPermission } from './peerPermissions'

type MockResponse = { status: number; data: unknown }

const CHILD_ID = 'aaaaaaaa-1111-4111-8111-111111111111'
const REQUEST_ID = 'req-123'

function createHttpMock(options: {
    active?: boolean
    decisionResponse?: MockResponse
}) {
    const decisionPosts: Array<{ url: string; body: unknown }> = []
    const http = {
        post: vi.fn(async (url: string, body?: unknown) => {
            if (url.endsWith('/api/auth')) return { status: 200, data: { token: 'jwt' } }
            if (url.includes('/permissions/')) {
                decisionPosts.push({ url, body })
                return options.decisionResponse ?? { status: 200, data: { ok: true } }
            }
            throw new Error(`unexpected POST ${url}`)
        }),
        get: vi.fn(async (url: string) => {
            if (url.endsWith('/api/sessions')) {
                return {
                    status: 200,
                    data: {
                        sessions: [{
                            id: CHILD_ID,
                            active: options.active ?? true,
                            metadata: { name: '研究员', flavor: 'claude' }
                        }]
                    }
                }
            }
            throw new Error(`unexpected GET ${url}`)
        })
    }
    return { http, decisionPosts }
}

describe('respondPeerPermission', () => {
    it('approves one request on the resolved peer session', async () => {
        const { http, decisionPosts } = createHttpMock({})

        const result = await respondPeerPermission({
            sessionIdPrefix: 'aaaaaaaa',
            requestId: REQUEST_ID,
            decision: 'approve',
            accessToken: 'tok',
            http: http as unknown as AxiosInstance
        })

        expect(result).toEqual({ sessionId: CHILD_ID, name: '研究员', decision: 'approve' })
        expect(decisionPosts).toHaveLength(1)
        expect(decisionPosts[0]?.url).toContain(`/api/sessions/${CHILD_ID}/permissions/${REQUEST_ID}/approve`)
        expect(decisionPosts[0]?.body).toEqual({ decision: 'approved' })
    })

    it('maps approve_for_session and deny to their endpoints and decisions', async () => {
        const sessionScoped = createHttpMock({})
        await respondPeerPermission({
            sessionIdPrefix: CHILD_ID,
            requestId: REQUEST_ID,
            decision: 'approve_for_session',
            accessToken: 'tok',
            http: sessionScoped.http as unknown as AxiosInstance
        })
        expect(sessionScoped.decisionPosts[0]?.url).toContain('/approve')
        expect(sessionScoped.decisionPosts[0]?.body).toEqual({ decision: 'approved_for_session' })

        const denied = createHttpMock({})
        await respondPeerPermission({
            sessionIdPrefix: CHILD_ID,
            requestId: REQUEST_ID,
            decision: 'deny',
            accessToken: 'tok',
            http: denied.http as unknown as AxiosInstance
        })
        expect(denied.decisionPosts[0]?.url).toContain('/deny')
        expect(denied.decisionPosts[0]?.body).toEqual({ decision: 'denied' })
    })

    it('refuses inactive sessions and hub errors', async () => {
        const inactive = createHttpMock({ active: false })
        await expect(respondPeerPermission({
            sessionIdPrefix: CHILD_ID,
            requestId: REQUEST_ID,
            decision: 'approve',
            accessToken: 'tok',
            http: inactive.http as unknown as AxiosInstance
        })).rejects.toMatchObject({ code: 'not_found' })

        const failed = createHttpMock({
            decisionResponse: { status: 409, data: { error: 'Request not found' } }
        })
        await expect(respondPeerPermission({
            sessionIdPrefix: CHILD_ID,
            requestId: REQUEST_ID,
            decision: 'approve',
            accessToken: 'tok',
            http: failed.http as unknown as AxiosInstance
        })).rejects.toMatchObject({ code: 'permission_failed' })
    })

    it('validates required arguments', async () => {
        await expect(respondPeerPermission({
            sessionIdPrefix: '',
            requestId: REQUEST_ID,
            decision: 'approve',
            accessToken: 'tok'
        })).rejects.toBeInstanceOf(PingPeerError)
        await expect(respondPeerPermission({
            sessionIdPrefix: CHILD_ID,
            requestId: ' ',
            decision: 'approve',
            accessToken: 'tok'
        })).rejects.toBeInstanceOf(PingPeerError)
    })
})
