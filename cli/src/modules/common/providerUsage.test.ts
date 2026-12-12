import { afterEach, describe, expect, it, vi } from 'vitest'
import { parseAgyUsage, runUsageScript, sameBaseFamily, type CcSwitchProvider } from './providerUsage'

const FIXTURE = JSON.stringify({
    command: {
        data: {
            groups: [
                {
                    name: 'Gemini Models',
                    buckets: [
                        { id: 'gemini-weekly', window: 'weekly', remaining_fraction: 0.85 },
                        { id: 'gemini-5h', window: '5h', remaining_fraction: 0.42 }
                    ]
                },
                {
                    name: 'Claude and GPT models',
                    buckets: [
                        { id: '3p-weekly', window: 'weekly', remaining_fraction: 0.99 },
                        { id: '3p-5h', window: '5h', remaining_fraction: 0.97 }
                    ]
                }
            ]
        }
    }
})

describe('parseAgyUsage', () => {
    it('picks the family the session model belongs to', () => {
        const windows = parseAgyUsage(FIXTURE, 'Claude Opus 5.5')
        expect(windows.map((w) => w.id)).toEqual(['5h', 'weekly'])
        expect(windows[0].remainingPercent).toBe(97)
    })

    it('flattens every family when there is no session model', () => {
        const windows = parseAgyUsage(FIXTURE, null)
        expect(windows.map((w) => w.id)).toEqual([
            'gemini:5h',
            'claude/gpt:5h',
            'gemini:weekly',
            'claude/gpt:weekly'
        ])
        expect(windows[0].label).toBe('Gemini 5 小时')
        expect(windows[1].label).toBe('Claude/GPT 5 小时')
    })

    it('returns nothing when the payload has no groups', () => {
        expect(parseAgyUsage('{"command":{"data":{}}}', 'Gemini 4 Neon')).toEqual([])
    })
})

describe('sameBaseFamily', () => {
    const base = {
        appType: 'claude',
        apiKey: null,
        isCurrent: false,
        inFailoverQueue: true,
        meta: {}
    }
    it('keeps only plans on the anchor API root', () => {
        const providers: CcSwitchProvider[] = [
            { ...base, id: 'a', name: 'OpenCode Go 11.30', baseUrl: 'https://opencode.ai/zen/go' },
            { ...base, id: 'b', name: 'OpenCode Go 12.2', baseUrl: 'https://opencode.ai/zen/go/' },
            { ...base, id: 'c', name: 'DeepSeek', baseUrl: 'https://api.deepseek.com/anthropic' }
        ]
        expect(sameBaseFamily(providers, providers[0]).map((p) => p.id)).toEqual(['a', 'b'])
    })

    it('keeps the anchor alone when it has no base URL', () => {
        const providers: CcSwitchProvider[] = [
            { ...base, id: 'official', name: 'Claude Official', baseUrl: null }
        ]
        expect(sameBaseFamily(providers, providers[0]).map((p) => p.id)).toEqual(['official'])
    })
})

describe('runUsageScript', () => {
    const provider: CcSwitchProvider = {
        id: 'test',
        name: 'Xiaomi MiMo',
        appType: 'claude',
        baseUrl: 'https://api.xiaomimimo.com/anthropic',
        apiKey: 'test-key',
        isCurrent: true,
        inFailoverQueue: false,
        meta: {}
    }

    afterEach(() => {
        vi.unstubAllGlobals()
    })

    it('substitutes and maps a money balance', async () => {
        let seenUrl = ''
        let seenAuth = ''
        vi.stubGlobal('fetch', async (url: string, init: RequestInit) => {
            seenUrl = String(url)
            seenAuth = String((init.headers as Record<string, string>).Authorization)
            return new Response(JSON.stringify({ is_active: true, balance: 12.5 }), { status: 200 })
        })

        const result = await runUsageScript({
            timeout: 5,
            code: `({
                request: { url: "{{baseUrl}}/user/balance", method: "GET",
                           headers: { Authorization: "Bearer {{apiKey}}" } },
                extractor: function (response) {
                    return { isValid: response.is_active || true, remaining: response.balance, unit: "USD" };
                }
            })`
        }, provider)

        expect(seenUrl).toBe('https://api.xiaomimimo.com/anthropic/user/balance')
        expect(seenAuth).toBe('Bearer test-key')
        expect(result.success).toBe(true)
        expect(result.windows?.[0].remainingText).toBe('$12.50')
        expect(result.windows?.[0].remainingPercent).toBeNull()
    })

    it('maps a percentage script and rejects an invalid key', async () => {
        vi.stubGlobal('fetch', async () => new Response(JSON.stringify({ remaining: 42, unit: '%' }), { status: 200 }))
        const ok = await runUsageScript({
            code: `({ request: { url: "{{baseUrl}}/quota" }, extractor: function (r) { return { remaining: r.remaining, unit: r.unit }; } })`
        }, provider)
        expect(ok.windows?.[0].remainingPercent).toBe(42)

        vi.stubGlobal('fetch', async () => new Response(JSON.stringify({}), { status: 200 }))
        const bad = await runUsageScript({
            code: `({ request: { url: "{{baseUrl}}/quota" }, extractor: function () { return { isValid: false, invalidMessage: "key rejected" }; } })`
        }, provider)
        expect(bad.success).toBe(false)
        expect(bad.error).toBe('key rejected')
    })
})
