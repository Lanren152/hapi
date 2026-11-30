import { describe, expect, it } from 'bun:test'
import { SOCKET_MAX_HTTP_BUFFER_SIZE } from '../socket/socketLimits'
import { resolveServerMaxRequestBodySize } from './server'

describe('HTTP request body limit', () => {
    it('uses the base64 upload envelope instead of the legacy 68 MiB ceiling', () => {
        expect(resolveServerMaxRequestBodySize(1024)).toBe(SOCKET_MAX_HTTP_BUFFER_SIZE)
    })

    it('keeps a larger socket-engine limit when present', () => {
        const largerSocketLimit = SOCKET_MAX_HTTP_BUFFER_SIZE + 1024
        expect(resolveServerMaxRequestBodySize(largerSocketLimit)).toBe(largerSocketLimit)
    })
})
