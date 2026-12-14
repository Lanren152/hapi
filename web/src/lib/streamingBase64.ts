export function bytesToBase64(bytes: Uint8Array): string {
    let binary = ''
    const chunkSize = 0x8000
    for (let i = 0; i < bytes.length; i += chunkSize) {
        const slice = bytes.subarray(i, Math.min(i + chunkSize, bytes.length))
        binary += String.fromCharCode.apply(null, slice as unknown as number[])
    }
    return btoa(binary)
}

function concatBytes(a: Uint8Array, b: Uint8Array): Uint8Array {
    const out = new Uint8Array(a.byteLength + b.byteLength)
    out.set(a, 0)
    out.set(b, a.byteLength)
    return out
}

function readBlobToBytes(blob: Blob): Promise<Uint8Array> {
    if (typeof blob.arrayBuffer === 'function') {
        return blob.arrayBuffer().then((buffer) => new Uint8Array(buffer))
    }
    return new Promise((resolve, reject) => {
        const reader = new FileReader()
        reader.onload = () => resolve(new Uint8Array(reader.result as ArrayBuffer))
        reader.onerror = () => reject(reader.error ?? new Error('Failed to read blob'))
        reader.readAsArrayBuffer(blob)
    })
}

export type JsonBase64StreamOptions = {
    onProgress?: (loaded: number, total: number) => void
    signal?: AbortSignal
}

/**
 * Builds a streaming request body:
 *   <prefix><base64 of blob bytes><suffix>
 * so a large file can be uploaded as JSON `{...,"content":"<base64>"}`
 * without materialising the whole base64 string at once.
 */
export function createJsonBase64BodyStream(
    blob: Blob,
    prefix: string,
    suffix: string,
    options?: JsonBase64StreamOptions
): ReadableStream<Uint8Array> {
    const encoder = new TextEncoder()
    let source: ReadableStream<Uint8Array>
    if (typeof blob.stream === 'function') {
        source = blob.stream() as ReadableStream<Uint8Array>
    } else {
        let buffered: Uint8Array | null = null
        let offset = 0
        const fallbackChunkBytes = 64 * 1024
        source = new ReadableStream<Uint8Array>({
            async pull(controller) {
                if (!buffered) {
                    buffered = await readBlobToBytes(blob)
                }
                if (offset >= buffered.byteLength) {
                    controller.close()
                    return
                }
                const next = buffered.slice(offset, offset + fallbackChunkBytes)
                offset += next.byteLength
                controller.enqueue(next)
            }
        })
    }
    const reader = source.getReader()
    const total = blob.size
    let carry = new Uint8Array(0)
    let loaded = 0
    let closed = false

    const abortError = () => new DOMException('The upload was aborted.', 'AbortError')

    return new ReadableStream<Uint8Array>({
        start(controller) {
            controller.enqueue(encoder.encode(prefix))
        },
        async pull(controller) {
            if (closed) return
            if (options?.signal?.aborted) {
                closed = true
                await reader.cancel().catch(() => {})
                controller.error(abortError())
                return
            }
            let next: ReadableStreamReadResult<Uint8Array>
            try {
                next = await reader.read()
            } catch (error) {
                closed = true
                controller.error(error)
                return
            }
            if (next.done) {
                closed = true
                if (carry.byteLength > 0) {
                    controller.enqueue(encoder.encode(bytesToBase64(carry)))
                    carry = new Uint8Array(0)
                }
                controller.enqueue(encoder.encode(suffix))
                controller.close()
                options?.onProgress?.(total, total)
                return
            }
            const value = next.value
            if (!value || value.byteLength === 0) {
                return
            }
            const combined = carry.byteLength > 0 ? concatBytes(carry, value) : value
            const encodable = combined.byteLength - (combined.byteLength % 3)
            carry = encodable < combined.byteLength ? combined.slice(encodable) : new Uint8Array(0)
            if (encodable > 0) {
                controller.enqueue(encoder.encode(bytesToBase64(combined.subarray(0, encodable))))
            }
            loaded += value.byteLength
            options?.onProgress?.(loaded, total)
        },
        cancel(reason) {
            closed = true
            return reader.cancel(reason).catch(() => {})
        }
    })
}
