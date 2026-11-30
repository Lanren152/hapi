import { describe, expect, it } from 'bun:test'
import {
    DEFAULT_MAX_UPLOAD_BYTES,
    MAX_UPLOAD_RPC_CHUNK_BYTES,
    formatMaxUploadBytes,
    maxUploadRequestBodyBytes,
    maxUploadRpcChunkBase64Chars,
    parseMaxUploadBytes
} from './attachmentLimits'

const MIB = 1024 * 1024

describe('attachment upload limits', () => {
    it('defaults ordinary chat attachments to 100 MiB', () => {
        expect(DEFAULT_MAX_UPLOAD_BYTES).toBe(100 * MIB)
        expect(parseMaxUploadBytes(undefined)).toBe(100 * MIB)
        expect(formatMaxUploadBytes(DEFAULT_MAX_UPLOAD_BYTES)).toBe('100MB')
    })

    it('accepts a positive safe integer environment override', () => {
        expect(parseMaxUploadBytes('104857600')).toBe(100 * MIB)
        expect(parseMaxUploadBytes(' 209715200 ')).toBe(200 * MIB)
        expect(parseMaxUploadBytes('1024')).toBe(1024)
    })

    it.each(['', 'abc', '0', '-1', '1.5', 'Infinity', '9007199254740992'])(
        'falls back to the default for invalid override %j',
        (raw) => {
            expect(parseMaxUploadBytes(raw)).toBe(100 * MIB)
        }
    )

    it('sizes the JSON body for base64 plus envelope headroom', () => {
        const max = 100 * MIB
        const base64 = Math.ceil(max / 3) * 4
        expect(maxUploadRequestBodyBytes(max)).toBe(base64 + MIB)
        expect(maxUploadRequestBodyBytes(1)).toBe(4 + MIB)
        expect(maxUploadRequestBodyBytes(200 * MIB)).toBeGreaterThan(maxUploadRequestBodyBytes(max))
    })

    it('keeps each Hub-to-CLI upload RPC below the websocket frame boundary', () => {
        expect(MAX_UPLOAD_RPC_CHUNK_BYTES).toBe(32 * MIB)
        const chars = maxUploadRpcChunkBase64Chars()
        expect(chars % 4).toBe(0)
        expect(Math.floor(chars * 3 / 4)).toBeLessThanOrEqual(MAX_UPLOAD_RPC_CHUNK_BYTES)
        expect(chars).toBeLessThan(128 * MIB)
    })

    it('formats non-MiB limits without losing the byte value', () => {
        expect(formatMaxUploadBytes(1024)).toBe('1024 bytes')
    })
})
