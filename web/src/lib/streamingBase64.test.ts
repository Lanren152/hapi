import { describe, expect, it } from 'vitest'
import { bytesToBase64, createJsonBase64BodyStream } from './streamingBase64'

async function readStreamText(stream: ReadableStream<Uint8Array>): Promise<string> {
    const reader = stream.getReader()
    const decoder = new TextDecoder()
    let text = ''
    for (;;) {
        const { done, value } = await reader.read()
        if (done) break
        text += decoder.decode(value, { stream: true })
    }
    text += decoder.decode()
    return text
}

describe('streamingBase64', () => {
    it('encodes bytes without padding artifacts', () => {
        expect(bytesToBase64(new Uint8Array([104, 105]))).toBe('aGk=')
        expect(bytesToBase64(new Uint8Array([]))).toBe('')
    })

    it('streams JSON with base64 content matching the blob across chunk boundaries', async () => {
        // 1000 bytes -> base64 spans many 3-byte carry boundaries regardless of stream chunking.
        const bytes = new Uint8Array(1000)
        for (let i = 0; i < bytes.length; i += 1) bytes[i] = (i * 37 + 11) % 256
        const blob = new Blob([bytes])
        const prefix = '{"filename":"a.bin","mimeType":"application/octet-stream","content":"'
        const suffix = '"}'
        const progress: Array<[number, number]> = []
        const stream = createJsonBase64BodyStream(blob, prefix, suffix, {
            onProgress: (loaded, total) => progress.push([loaded, total])
        })

        const text = await readStreamText(stream)
        const parsed = JSON.parse(text) as { filename: string; mimeType: string; content: string }
        expect(parsed.filename).toBe('a.bin')
        expect(parsed.mimeType).toBe('application/octet-stream')
        expect(parsed.content).toBe(bytesToBase64(bytes))
        expect(progress.at(-1)).toEqual([1000, 1000])
    })

    it('handles empty blobs', async () => {
        const stream = createJsonBase64BodyStream(new Blob([]), '{"content":"', '"}')
        expect(await readStreamText(stream)).toBe('{"content":""}')
    })

    it('errors with AbortError when the signal is already aborted', async () => {
        const controller = new AbortController()
        controller.abort()
        const stream = createJsonBase64BodyStream(new Blob([new Uint8Array(16)]), '{"content":"', '"}', {
            signal: controller.signal
        })
        const reader = stream.getReader()
        await expect((async () => {
            for (;;) {
                const { done } = await reader.read()
                if (done) break
            }
        })()).rejects.toMatchObject({ name: 'AbortError' })
    })
})
