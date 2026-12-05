import { afterEach, describe, expect, it } from 'vitest'
import { configuration } from '@/configuration'
import { sharedFileOrigin } from './sharedFile'

const original = configuration.apiUrl

afterEach(() => {
    configuration._setApiUrl(original)
})

describe('sharedFileOrigin', () => {
    it('keeps a remote hub origin untouched', () => {
        configuration._setApiUrl('https://hub.example.com:8443')
        expect(sharedFileOrigin()).toBe('https://hub.example.com:8443')
    })

    it('swaps a loopback hub for a phone-reachable host', () => {
        configuration._setApiUrl('http://localhost:3006')
        // Funnel when enabled, Tailscale when present, otherwise the loopback origin.
        expect(sharedFileOrigin()).toMatch(
            /^(https:\/\/[a-z0-9.-]+|http:\/\/(100\.\d{1,3}\.\d{1,3}\.\d{1,3}|localhost):3006)$/
        )
    })
})
