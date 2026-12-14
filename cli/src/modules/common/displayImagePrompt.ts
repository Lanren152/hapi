import { trimIdent } from '@/utils/trimIdent';

/**
 * Shared display_image MCP tool hints — one export per tool naming convention.
 * Inject into flavor system prompts and first-prompt bridge instructions.
 */
const FILE_SHARE_SIZE_NOTE = trimIdent(`
    Images larger than 25 MiB or audio/video larger than 64 MiB cannot be displayed inline. Call send_file with the absolute path instead: it posts a native download card and the hub streams the file from disk with Range support at any size. The card uses the shared-file download origin, which prefers Tailscale Funnel and is independent of the Hub public URL used for the phone connection. Do not construct the download URL manually. Only if send_file is unavailable, fall back to node D:/rain/dev/file-share/share.js "<absolute path>" and send the returned link.
    Documents (TXT, MD, PDF, code, logs, CSV) belong on a send_file card too; the phone previews text, Markdown and PDF in-app. Word, Excel and PowerPoint cards open in another app after download.
    If the file is remote (for example a GitHub release URL), do not paste the bare URL: render a file block with url/fileName/size. If it is a web page, render a link block.
`);

function withFileShareNote(prompt: string): string {
    return trimIdent(`${prompt}
${FILE_SHARE_SIZE_NOTE}`);
}

export const DISPLAY_IMAGE_PROMPT_CLAUDE = withFileShareNote(trimIdent(`
    When you create or find a local image file that the human user should see, call the tool "mcp__hapi__display_image" with the absolute filesystem path so HAPI can show it inline.
    This tool sends the image to the human user for inline display in HAPI. It is not an image-reading or image-understanding tool: it does not provide image input to the model and cannot be used to read, inspect, or analyze image contents.
`));

export const DISPLAY_IMAGE_PROMPT_CODEX = withFileShareNote(trimIdent(`
    When you create or find a local image file that the human user should see, call functions.hapi__display_image with the absolute filesystem path. If that exact tool name is unavailable, use an equivalent alias such as hapi__display_image, mcp__hapi__display_image, or hapi_display_image.
    This tool sends the image to the human user for inline display in HAPI. It is not an image-reading or image-understanding tool: it does not provide image input to the model and cannot be used to read, inspect, or analyze image contents.
`));

export const DISPLAY_IMAGE_PROMPT_HAPI_MCP = withFileShareNote(trimIdent(`
    When you create or find a local image file that the human user should see, call the tool "hapi_display_image" with the absolute filesystem path so HAPI can show it inline. If that exact tool name is unavailable, use an equivalent alias such as display_image or mcp__hapi__display_image.
    This tool sends the image to the human user for inline display in HAPI. It is not an image-reading or image-understanding tool: it does not provide image input to the model and cannot be used to read, inspect, or analyze image contents.
`));

export const DISPLAY_VIDEO_PROMPT_CLAUDE = withFileShareNote(trimIdent(`
    When you create or find a local mp4 or webm recording the user should see, call the tool "mcp__hapi__display_video" with the file path so HAPI can show it inline.
`));

export const DISPLAY_VIDEO_PROMPT_CODEX = withFileShareNote(trimIdent(`
    When you create or find a local mp4 or webm file the user should see, call functions.hapi__display_video with the file path. If that exact tool name is unavailable, use an equivalent alias such as hapi__display_video, mcp__hapi__display_video, or hapi_display_video.
`));

export const DISPLAY_VIDEO_PROMPT_HAPI_MCP = withFileShareNote(trimIdent(`
    When you create or find a local mp4 or webm recording the user should see, call the tool "hapi_display_video" with the file path so HAPI can show it inline. If that exact tool name is unavailable, use an equivalent alias such as display_video or mcp__hapi__display_video.
`));

export const DISPLAY_IMAGE_PROMPT_CURSOR = withFileShareNote(trimIdent(`
    When you create or find a local image file that the human user should see, call the tool "display_image" with the absolute filesystem path so HAPI can show it inline.
    This tool sends the image to the human user for inline display in HAPI. It is not an image-reading or image-understanding tool: it does not provide image input to the model and cannot be used to read, inspect, or analyze image contents.
`));

export const DISPLAY_VIDEO_PROMPT_CURSOR = withFileShareNote(trimIdent(`
    When you create or find a local mp4 or webm recording the user should see, call the tool "display_video" with the absolute filesystem path so HAPI can show it inline.
`));

export const DISPLAY_MEDIA_PROMPT_CLAUDE = withFileShareNote(trimIdent(`
    When you create or find a local audio file or other non-image file that the user should receive, call the tool "mcp__hapi__display_media" with the file path so HAPI can show a player or download card.
`));

export const DISPLAY_MEDIA_PROMPT_CODEX = withFileShareNote(trimIdent(`
    When you create or find a local audio file or other non-image file that the user should receive, call functions.hapi__display_media with the file path. If that exact tool name is unavailable, use an equivalent alias such as hapi__display_media, mcp__hapi__display_media, or hapi_display_media.
`));

export const DISPLAY_MEDIA_PROMPT_HAPI_MCP = withFileShareNote(trimIdent(`
    When you create or find a local audio file or other non-image file that the user should receive, call the tool "hapi_display_media" with the file path. If that exact tool name is unavailable, use an equivalent alias such as display_media or mcp__hapi__display_media.
`));

export const DISPLAY_MEDIA_PROMPT_CURSOR = withFileShareNote(trimIdent(`
    When you create or find a local audio file or other non-image file that the user should receive, call the tool "display_media" with the absolute filesystem path so HAPI can show a player or download card.
`));

export const DISPLAY_IMAGE_PROMPT_AGY = withFileShareNote(trimIdent(`
    When you create or find a local image file that the human user should see, call the tool "mcp_hapi_display_image" (or "display_image") with the absolute filesystem path so HAPI can show it inline.
    This tool sends the image to the human user for inline display in HAPI. It is not an image-reading or image-understanding tool: it does not provide image input to the model and cannot be used to read, inspect, or analyze image contents.
`));

export const DISPLAY_VIDEO_PROMPT_AGY = withFileShareNote(trimIdent(`
    When you create or find a local mp4 or webm recording the user should see, call the tool "mcp_hapi_display_video" (or "display_video") with the file path so HAPI can show it inline.
`));

export const DISPLAY_MEDIA_PROMPT_AGY = withFileShareNote(trimIdent(`
    When you create or find a local audio file or other non-image file that the user should receive, call the tool "mcp_hapi_display_media" (or "display_media") with the absolute filesystem path so HAPI can show a player or download card.
`));
