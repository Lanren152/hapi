import { describe, expect, it } from 'vitest'
import { resolveSharedFileOrigin } from './sharedFile'

describe('resolveSharedFileOrigin', () => {
    it('uses an explicit override and trims trailing slashes', () => {
        expect(resolveSharedFileOrigin(
            'https://hub.example.com:8443',
            'https://files.example.com/base/',
            'node.tail.example.ts.net',
            '100.94.162.30'
        )).toBe('https://files.example.com/base')
    })

    it('prefers Tailscale Funnel over a remote Hub URL', () => {
        expect(resolveSharedFileOrigin(
            'https://hub.example.com:8443',
            null,
            'node.tail.example.ts.net',
            null
        )).toBe('https://node.tail.example.ts.net')
    })

    it('falls back to the remote Hub URL when Funnel is unavailable', () => {
        expect(resolveSharedFileOrigin(
            'https://hub.example.com:8443',
            null,
            null,
            null
        )).toBe('https://hub.example.com:8443')
    })

    it('uses Tailscale IPv4 when the Hub URL is loopback', () => {
        expect(resolveSharedFileOrigin(
            'http://localhost:3006',
            null,
            null,
            '100.94.162.30'
        )).toBe('http://100.94.162.30:3006')
    })

    it('keeps the loopback Hub URL when no phone-reachable origin exists', () => {
        expect(resolveSharedFileOrigin(
            'http://localhost:3006',
            null,
            null,
            null
        )).toBe('http://localhost:3006')
    })
})
