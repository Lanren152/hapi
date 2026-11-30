import { parseMaxUploadBytes } from '@hapi/protocol';

/** Pi image batches keep their existing 50 MiB aggregate ceiling. */
export const MAX_UPLOAD_BYTES = 50 * 1024 * 1024;

/** Ordinary chat uploads default to 100 MiB and honor HAPI_MAX_UPLOAD_BYTES. */
export function resolveMaxChatUploadBytes(raw: string | undefined = process.env.HAPI_MAX_UPLOAD_BYTES): number {
    return parseMaxUploadBytes(raw);
}

export const MAX_CHAT_UPLOAD_BYTES = resolveMaxChatUploadBytes();
