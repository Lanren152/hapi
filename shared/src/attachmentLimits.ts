/** Default decoded-byte ceiling for ordinary chat attachments. */
export const DEFAULT_MAX_UPLOAD_BYTES = 100 * 1024 * 1024

/** JSON/base64 envelope headroom above the encoded payload. */
export const MAX_UPLOAD_BODY_ENVELOPE_BYTES = 1024 * 1024

/**
 * Hub→CLI RPC payload ceiling per chunk, measured as decoded bytes. The Bun
 * websocket transport truncates single messages near 128 MiB, so large uploads
 * are split below that boundary. Raise HAPI_MAX_UPLOAD_BYTES without changing
 * this value; only the number of chunks grows.
 */
export const MAX_UPLOAD_RPC_CHUNK_BYTES = 32 * 1024 * 1024

/** Base64 characters for one chunk; a multiple of 4 keeps chunks decodable. */
export function maxUploadRpcChunkBase64Chars(): number {
    return Math.floor(MAX_UPLOAD_RPC_CHUNK_BYTES / 3) * 4
}


/** Parse HAPI_MAX_UPLOAD_BYTES; invalid or non-positive values use the default. */
export function parseMaxUploadBytes(raw: string | undefined): number {
    const trimmed = raw?.trim()
    if (!trimmed) return DEFAULT_MAX_UPLOAD_BYTES
    const parsed = Number(trimmed)
    return Number.isSafeInteger(parsed) && parsed > 0
        ? parsed
        : DEFAULT_MAX_UPLOAD_BYTES
}

/** Maximum JSON request size for a base64 upload plus envelope headroom. */
export function maxUploadRequestBodyBytes(maxBytes: number): number {
    const safeMax = Number.isSafeInteger(maxBytes) && maxBytes > 0
        ? maxBytes
        : DEFAULT_MAX_UPLOAD_BYTES
    return Math.ceil(safeMax / 3) * 4 + MAX_UPLOAD_BODY_ENVELOPE_BYTES
}

/** Compact user-facing limit label. */
export function formatMaxUploadBytes(maxBytes: number): string {
    const safeMax = Number.isSafeInteger(maxBytes) && maxBytes > 0
        ? maxBytes
        : DEFAULT_MAX_UPLOAD_BYTES
    if (safeMax % (1024 * 1024) === 0) {
        return `${safeMax / (1024 * 1024)}MB`
    }
    return `${safeMax} bytes`
}
