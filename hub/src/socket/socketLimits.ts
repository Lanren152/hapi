import { maxUploadRequestBodyBytes, parseMaxUploadBytes } from '@hapi/protocol'

// The largest generated image the CLI will serve inline. Must stay in sync with the CLI-side
// limits in cli/src/claude/utils/startHappyServer.ts and cli/src/modules/common/generatedImages.ts.
export const MAX_GENERATED_IMAGE_BYTES = 25 * 1024 * 1024

// Generated images and ordinary chat attachments cross the /cli socket as base64 strings wrapped
// in a JSON-RPC envelope. Size the buffer for the largest allowed ordinary upload after base64
// plus framing headroom; the generated-image logical cap itself remains 25 MB.
export const SOCKET_MAX_HTTP_BUFFER_SIZE = maxUploadRequestBodyBytes(
    parseMaxUploadBytes(process.env.HAPI_MAX_UPLOAD_BYTES)
)
