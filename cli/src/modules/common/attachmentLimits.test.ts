import { afterEach, describe, expect, it, vi } from 'vitest'
import {
    MAX_CHAT_UPLOAD_BYTES,
    MAX_UPLOAD_BYTES,
    resolveMaxChatUploadBytes
} from './attachmentLimits'

const MIB = 1024 * 1024

afterEach(() => {
    vi.unstubAllEnvs()
    vi.resetModules()
})

describe('CLI attachment limits', () => {
    it('keeps the Pi image batch limit at 50 MiB', () => {
        expect(MAX_UPLOAD_BYTES).toBe(50 * MIB)
    })

    it('uses 100 MiB for ordinary chat uploads by default', () => {
        expect(MAX_CHAT_UPLOAD_BYTES).toBe(100 * MIB)
        expect(resolveMaxChatUploadBytes(undefined)).toBe(100 * MIB)
    })

    it('honors HAPI_MAX_UPLOAD_BYTES for ordinary chat uploads only', () => {
        expect(resolveMaxChatUploadBytes('209715200')).toBe(200 * MIB)
        expect(resolveMaxChatUploadBytes('1024')).toBe(1024)
        expect(MAX_UPLOAD_BYTES).toBe(50 * MIB)
    })

    it('reads HAPI_MAX_UPLOAD_BYTES when the module loads', async () => {
        vi.stubEnv('HAPI_MAX_UPLOAD_BYTES', '209715200')
        vi.resetModules()
        const limits = await import('./attachmentLimits')
        expect(limits.MAX_CHAT_UPLOAD_BYTES).toBe(200 * MIB)
        expect(limits.MAX_UPLOAD_BYTES).toBe(50 * MIB)
    })

    it.each(['', 'nope', '0', '-1', '1.5'])('falls back for invalid override %j', (raw) => {
        expect(resolveMaxChatUploadBytes(raw)).toBe(100 * MIB)
    })
})
