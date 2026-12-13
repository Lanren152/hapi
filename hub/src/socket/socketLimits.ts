import { maxUploadRequestBodyBytes, parseMaxUploadBytes } from '@hapi/protocol'

// The largest generated media the CLI will serve inline: 25 MiB for images, 64 MiB for audio/video.
// Keep in sync with cli/src/claude/utils/startHappyServer.ts and cli/src/modules/common/generatedImages.ts.
export const MAX_GENERATED_IMAGE_BYTES = 64 * 1024 * 1024

// Generated media and ordinary chat attachments cross the /cli socket as base64 strings wrapped
// in a JSON-RPC envelope. Size the buffer for the largest allowed ordinary upload after base64
// plus framing headroom; the generated-media logical cap itself is 64 MB (audio/video only).
export const SOCKET_MAX_HTTP_BUFFER_SIZE = maxUploadRequestBodyBytes(
    parseMaxUploadBytes(process.env.HAPI_MAX_UPLOAD_BYTES)
)
