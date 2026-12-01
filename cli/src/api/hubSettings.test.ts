import { describe, expect, it, vi } from 'vitest'
import type { AxiosInstance } from 'axios'
import { readOrchestrationHubSettings } from './hubSettings'

function createHttpMock(settings: unknown, status = 200) {
    return {
        post: vi.fn(async (url: string) => {
            if (url.endsWith('/api/auth')) return { status: 200, data: { token: 'jwt' } }
            throw new Error(`unexpected POST ${url}`)
        }),
        get: vi.fn(async (url: string) => {
            if (url.endsWith('/api/hub-settings')) return { status, data: settings }
            throw new Error(`unexpected GET ${url}`)
        })
    }
}

describe('readOrchestrationHubSettings', () => {
    it('reads the dispatch mode flag', async () => {
        const http = createHttpMock({ orchestrationDispatcherMode: true })
        await expect(readOrchestrationHubSettings({
            accessToken: 'tok',
            http: http as unknown as AxiosInstance
        })).resolves.toEqual({ dispatcherMode: true, richBlocks: true })
    })

    it('treats missing or non-boolean values as off', async () => {
        const missing = createHttpMock({})
        await expect(readOrchestrationHubSettings({
            accessToken: 'tok',
            http: missing as unknown as AxiosInstance
        })).resolves.toEqual({ dispatcherMode: false, richBlocks: true })

        const bogus = createHttpMock({ orchestrationDispatcherMode: 'yes' })
        await expect(readOrchestrationHubSettings({
            accessToken: 'tok',
            http: bogus as unknown as AxiosInstance
        })).resolves.toEqual({ dispatcherMode: false, richBlocks: true })
    })

    it('throws on a non-2xx response so bootstrap can fall back to off', async () => {
        const http = createHttpMock({ error: 'nope' }, 503)
        await expect(readOrchestrationHubSettings({
            accessToken: 'tok',
            http: http as unknown as AxiosInstance
        })).rejects.toThrow(/Failed to read hub settings/)
    })
})
