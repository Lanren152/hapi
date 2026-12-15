/**
 * HAPI MCP server
 * Provides HAPI CLI specific tools including chat session title management
 */

import { McpServer } from "@modelcontextprotocol/sdk/server/mcp.js";
import { createServer, type IncomingMessage } from "node:http";
import { StreamableHTTPServerTransport } from "@modelcontextprotocol/sdk/server/streamableHttp.js";
import { AddressInfo } from "node:net";
import { rm } from "node:fs/promises";
import { resolve } from "node:path";
import { z } from "zod";
import { PeerDeliveryModeSchema, type PeerDeliveryMode } from '@/modules/pingPeer/deliveryMode';
import { logger } from "@/ui/logger";
import { ApiSessionClient } from "@/api/apiSession";
import { randomUUID } from "node:crypto";
import {
    detectDisplayMediaMimeType,
    detectImageMimeType,
    detectVideoMimeType,
    INLINE_LIMIT_ERROR,
    MAX_INLINE_MEDIA_BYTES,
    maxInlineBytesForMimeType,
    readBoundedRegularFile,
    registerGeneratedImage,
} from "@/modules/common/generatedImages";
import type { InlineMediaSource } from "@/modules/common/inlineMediaSource";
import { sharedFileOrigin, stageSharedFileOnHub } from "@/modules/common/sharedFile";
import { DISPLAY_IMAGE_PROMPT_CURSOR, DISPLAY_MEDIA_PROMPT_CURSOR, DISPLAY_VIDEO_PROMPT_CURSOR } from "@/modules/common/displayImagePrompt";
import { resolveSkill } from "@/modules/common/skills";
import { snapshotArtifactPath } from "@/modules/common/artifactSnapshot";
import { checkArtifactContent, type ArtifactContentCheck } from "@/modules/common/artifactGuard";
import { ARTIFACT_BINARY_HINT, PEER_HANDOFF_SUMMARY_LIMIT, SESSION_NAME_MAX_LENGTH, parseRichBlock, toSessionSummaryMetadata } from '@hapi/protocol'
import { auditConclusionCard, renderOpenUi } from '@hapi/protocol/openui'
import { isPeerToolsDisabled } from "@/modules/common/peerTools";
import {
    INSPECT_PEER_TOOL_DESCRIPTION,
    LIST_PEERS_INCLUDE_INACTIVE_PARAM_DESCRIPTION,
    LIST_PEERS_TOOL_DESCRIPTION,
    PEER_DELIVERY_MODE_DESCRIPTION,
    PEER_WAKE_PARAM_DESCRIPTION,
    PING_PEER_TOOL_DESCRIPTION,
    SESSION_ID_PREFIX_PARAM_DESCRIPTION,
    SPAWN_PEER_TOOL_DESCRIPTION,
} from '@hapi/protocol/sessionCitation'
import { CREATABLE_AGENT_FLAVORS } from '@hapi/protocol/modes'
import { PermissionModeSchema } from '@hapi/protocol/schemas'
import { PingPeerError, formatInspectPeerReport, formatPeerSessionsList, inspectPeer, listPeerSessions, peerListFetchLimit, pingPeer } from "@/modules/pingPeer/pingPeer";
import { spawnChildSession } from "@/modules/spawnSession/spawnSession";
import { AgentFlavorSchema } from '@hapi/protocol'

import { applySessionDisplayRename, normalizeSessionDisplayTitle } from "@/agent/sessionDisplayRename";
import {
    SESSION_JOB_TOOL_DESCRIPTION,
    SESSION_JOB_TOOL_NAME,
    handleSessionJobTool,
    sessionJobInputSchema,
    type SessionJobToolArgs,
} from "@/modules/sessionJob/sessionJobMcp";
import {
    SCHEDULE_TOOL_DESCRIPTION,
    SCHEDULE_TOOL_NAME,
    handleScheduleTool,
    scheduleInputSchema,
    type ScheduleToolArgs,
} from "@/modules/schedule/scheduleMcp";
import { SpawnPeerError, spawnPeer } from "@/modules/spawnPeer/spawnPeer";

export type HapiMcpToolName = string;

type StartHappyServerOptions = {
    /**
     * When true (default), change_title writes metadata.name (web rename
     * semantics). Set false for Codex collab so child agents do not rename
     * the parent HAPI session; the parent launcher applies the title later.
     */
    emitTitleSummary?: boolean;
    enableChangeTitle?: boolean;
    /**
     * Session project cwd for resolving relative `spawn_peer` directories.
     * Prefer the launcher's effective cwd (including Codex `--cd` overrides).
     * Falls back to `skillLookup.workingDirectory`, then hub metadata.path.
     */
    workingDirectory?: string;
    skillLookup?: {
        workingDirectory: string;
        flavor: string;
    };
    /** Optional subset of HAPI MCP tools to register and expose. */
    enabledTools?: readonly HapiMcpToolName[];
    /** Notified after change_title writes a new session title. */
    onChangeTitle?: (title: string) => void;
};

/**
 * Resolve the base cwd for MCP spawn_peer relative directories.
 * Prefer launcher workingDirectory (Codex --cd), then skillLookup, then
 * session metadata.path so bridges without skillLookup still anchor to the
 * session tree instead of the long-lived HAPI process cwd.
 */
export function resolveMcpSpawnPeerCwd(options: {
    workingDirectory?: string | null
    skillWorkingDirectory?: string | null
    sessionPath?: string | null
}): string | undefined {
    const fromLauncher = (options.workingDirectory ?? '').trim()
    if (fromLauncher) return fromLauncher
    const fromSkill = (options.skillWorkingDirectory ?? '').trim()
    if (fromSkill) return fromSkill
    const fromSession = (options.sessionPath ?? '').trim()
    return fromSession || undefined
}

/** Registered on the MCP server, but never pre-approved via Claude --allowedTools. */
const CLAUDE_MANUAL_APPROVAL_HAPI_TOOLS = new Set([
    'display_media',
    'display_video',
    // Reads an arbitrary local path and publishes it to the phone.
    'send_file',
    'ping_peer',
    'inspect_peer',
    // Spawning a session starts a new agent process: keep it prompt-required
    // until the operator opts in with an allow rule.
    'spawn_session',
    'spawn_peer'
]);

/**
 * Map HAPI MCP tool names to Claude `--allowedTools` entries.
 * Keeps `display_media` / `display_video` (arbitrary local-path readers), `ping_peer`,
 * `inspect_peer`, and `spawn_peer` off the auto-allow list so they still prompt.
 * `list_peers` stays allowed (discovery shortlist only).
 */
export function toClaudeAllowedHapiMcpTools(toolNames: string[]): string[] {
    return toolNames
        .filter((toolName) => !CLAUDE_MANUAL_APPROVAL_HAPI_TOOLS.has(toolName))
        .map((toolName) => `mcp__hapi__${toolName}`);
}

/** Compact byte size for download cards. */
function formatFileSize(bytes: number): string {
    if (bytes < 1024) return `${bytes} B`;
    if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
    if (bytes < 1024 * 1024 * 1024) return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
    return `${(bytes / (1024 * 1024 * 1024)).toFixed(2)} GB`;
}

function createHapiMcpServer(
    client: ApiSessionClient,
    emitTitleSummary: boolean,
    enableChangeTitle: boolean,
    skillLookup: StartHappyServerOptions['skillLookup'],
    workingDirectory: string | undefined,
    onChangeTitle?: (title: string) => void
): McpServer {
    const handler = async (title: string) => {
        logger.debug('[hapiMCP] Changing title to:', title);
        try {
            if (!normalizeSessionDisplayTitle(title)) return { success: false, error: 'Title must not be empty' };
            if (!await client.refreshMetadata()) {
                return { success: false, error: 'Could not read the current title lock from the Hub.' };
            }
            if (client.getMetadata()?.titleLocked) {
                return { success: false, error: 'Session title is locked by the user. Only the user can unlock it.' };
            }
            if (!emitTitleSummary) {
                // Codex collab: acknowledge the tool call without writing.
                // Parent-thread mcp_tool_call_end applies the rename later.
                return { success: true };
            }
            if (!applySessionDisplayRename(client, title)) {
                return { success: false, error: 'Title must not be empty' };
            }
            if (!await client.flushMetadata()) {
                return { success: false, error: 'Title update could not be confirmed by the Hub.' };
            }
            // The user may lock the title while this write is in flight.
            // The ACK carries the Hub's preserved title and lock.
            if (client.getMetadata()?.titleLocked) {
                return { success: false, error: 'Session title is locked by the user. Only the user can unlock it.' };
            }
            return { success: true };
        } catch (error) {
            return { success: false, error: String(error) };
        }
    };

    const mcp = new McpServer({
        name: "HAPI MCP",
        version: "1.0.0",
    });
    const richBlocksEnabled = process.env.HAPI_RICH_BLOCKS !== '0';

    const changeTitleInputSchema: z.ZodTypeAny = z.object({
        title: z.string().describe('The new title for the chat session'),
    });

    const displayImageInputSchema: z.ZodTypeAny = z.object({
        path: z.string().describe('Absolute filesystem path of the local image to display to the human user. This file is sent for user display, not provided to the model for image inspection'),
        title: z.string().optional().describe('Optional display title or filename shown to the human user'),
    });

    const skillLookupInputSchema: z.ZodTypeAny = z.object({
        name: z.string().trim().min(1).max(128).describe('Exact skill name shown by HAPI skill autocomplete'),
    });

    const displayVideoInputSchema: z.ZodTypeAny = z.object({
        path: z.string().describe('Local filesystem path of the video to display inline (mp4 or webm)'),
        title: z.string().optional().describe('Optional display title or filename for the video'),
    });

    const displayMediaInputSchema: z.ZodTypeAny = z.object({
        path: z.string().describe('Local filesystem path of the media or file to send to the user'),
        title: z.string().trim().min(1).max(255).optional().describe('Optional display title or filename'),
    });

    const sendFileInputSchema: z.ZodTypeAny = z.object({
        path: z.string().describe('Absolute local filesystem path of the file to send to the user'),
        title: z.string().trim().min(1).max(255).optional().describe('Optional Chinese display filename: project name + version + extension, e.g. 知音-2.6.7.apk. It must end with the same extension as the source file and have nothing after the extension — never append size, build flags or notes (put those in the message body). Defaults to the source basename.'),
    });

    const renderBlockInputSchema: z.ZodTypeAny = z.object({
        block: z.string().min(1).describe(
            'One hapi-block/v1 object serialized as JSON. The server validates it before rendering.',
        ),
    });

    const renderUiInputSchema: z.ZodTypeAny = z.object({
        program: z.string().min(1).describe(
            'One openui program: the lines that would go inside a ```openui fence, without the fence itself.',
        ),
    });

    const pingPeerInputSchema: z.ZodTypeAny = z.object({
        sessionIdPrefix: z.string().trim().min(1).describe(SESSION_ID_PREFIX_PARAM_DESCRIPTION),
        message: z.string().min(1).optional().describe('Short message text to deliver to the target session'),
        handoffFile: z.string().trim().min(1).optional()
            .describe(
                'Absolute path of a Markdown handoff document. Use for long reference material instead of pasting it into message; '
                + 'requires summary and is mutually exclusive with message.'
            ),
        summary: z.string().trim().min(1).max(PEER_HANDOFF_SUMMARY_LIMIT).optional()
            .describe('Short summary sent with handoffFile. Required when handoffFile is set.'),
        deliveryMode: PeerDeliveryModeSchema.optional().describe(PEER_DELIVERY_MODE_DESCRIPTION),
        wake: z.boolean().optional().describe(PEER_WAKE_PARAM_DESCRIPTION),
    }).refine(
        (data) => Boolean(data.message) !== Boolean(data.handoffFile),
        { message: 'provide exactly one of message or handoffFile', path: ['message'] }
    ).refine(
        (data) => !data.handoffFile || Boolean(data.summary),
        { message: 'summary is required with handoffFile', path: ['summary'] }
    );

    const spawnPeerInputSchema: z.ZodTypeAny = z.object({
        directory: z.string().trim().min(1)
            .describe('Working directory for the new session on the target machine (must exist there)'),
        message: z.string().min(1).describe('Required first user message (the remit). Empty spawn is a failed spawn.'),
        name: z.string().trim().min(1).max(SESSION_NAME_MAX_LENGTH).optional().describe('Session display name'),
        machine: z.string().trim().min(1).optional()
            .describe(
                'Optional target runner: hub machine UUID or hostname (metadata.host / displayName from GET /api/machines). '
                + 'Omit to spawn on this host.'
            ),
        agent: z.enum(CREATABLE_AGENT_FLAVORS as unknown as [string, ...string[]]).optional()
            .describe('Agent flavor override. When omitted, uses hub peerSpawnDefaults then stock claude.'),
        model: z.string().trim().min(1).optional()
            .describe('Model override for the resolved agent flavor.'),
        effort: z.string().trim().min(1).optional()
            .describe('Effort override (flavor-dependent).'),
        sessionType: z.enum(['simple', 'worktree']).optional()
            .describe('simple or worktree. Default simple (use directory as cwd). worktree creates a new tree from directory.'),
        permissionMode: PermissionModeSchema.optional()
            .describe(
                'Permission mode for the new session. Omit to use hub/stock default (yolo). '
                + 'Pass only to tighten or when the operator names a mode — do not clone the parent session.'
            ),
    });

    const maxInlineMediaBytes = MAX_INLINE_MEDIA_BYTES;

    // HAPI_DISABLE_PEER_TOOLS=1: peer tools are neither registered nor
    // advertised, so wrapped agents cannot browse or message other sessions.
    const peerToolsDisabled = isPeerToolsDisabled();

    const inspectPeerInputSchema: z.ZodTypeAny = z.object({
        sessionIdPrefix: z.string().trim().min(1).describe(SESSION_ID_PREFIX_PARAM_DESCRIPTION),
        messageLimit: z.number().int().min(1).max(100).optional().describe(
            'Recent message page size (default 30, max 100). Text snippets only.'
        ),
    });

    const listPeersInputSchema: z.ZodTypeAny = z.object({
        limit: z.number().int().min(1).max(100).optional().describe(
            'Max sessions to return (default 30, max 100). Newest updatedAt first.'
        ),
        includeInactive: z.boolean().optional().describe(LIST_PEERS_INCLUDE_INACTIVE_PARAM_DESCRIPTION),
    });

    const spawnSessionInputSchema: z.ZodTypeAny = z.object({
        directory: z.string().min(1).optional().describe(
            'Working directory for the child. Omit to share this session\'s workspace so every member sees the same files; pass another directory only to supervise a different project.'
        ),
        prompt: z.string().max(100_000).optional().describe(
            'First message sent to the child once it comes online. Omit to create the session empty.'
        ),
        label: z.string().trim().min(1).max(200).optional().describe(
            'Title shown in session lists, so the operator can tell children apart.'
        ),
        agent: AgentFlavorSchema.optional().describe(
            'Agent flavor for the child. Defaults to this session\'s flavor.'
        ),
        model: z.string().optional().describe('Model id for the child. Defaults to the agent default.'),
        effort: z.string().optional().describe('Reasoning effort for the child, when the flavor supports it.'),
        modelReasoningEffort: z.string().optional().describe('Model reasoning effort for the child (Codex family).'),
        permissionMode: PermissionModeSchema.optional().describe('Permission mode for the child.'),
        yolo: z.boolean().optional().describe('Run the child without permission prompts.'),
        sessionType: z.enum(['simple', 'worktree']).optional().describe(
            'Create a plain session or a git worktree session.'
        ),
    });

    async function displayInlineMedia(
        args: { path: string; title?: string },
        mediaKind: 'image' | 'video' | 'media',
        toolName: 'display_image' | 'display_video' | 'display_media'
    ) {
        const bytes = await readBoundedRegularFile(args.path, maxInlineMediaBytes, INLINE_LIMIT_ERROR);
        const mimeType = mediaKind === 'video'
            ? detectVideoMimeType(bytes)
            : mediaKind === 'image'
                ? detectImageMimeType(bytes)
                : detectDisplayMediaMimeType(bytes);
        if (!mimeType) {
            throw new Error(mediaKind === 'video' ? 'Unsupported video content' : 'Unsupported image content');
        }
        if (bytes.byteLength > maxInlineBytesForMimeType(mimeType)) {
            throw new Error(INLINE_LIMIT_ERROR);
        }

        const media = registerGeneratedImage({
            id: randomUUID(),
            path: args.path,
            fileName: args.title,
            mimeType,
            bytes
        });

        const source: InlineMediaSource = {
            ingress: 'mcp',
            toolName,
        };

        client.sendAgentMessage({
            type: 'generated-image',
            imageId: media.id,
            fileName: media.fileName,
            mimeType: media.mimeType,
            id: randomUUID(),
            source,
        });

        return media;
    }
    if (enableChangeTitle) {
        mcp.registerTool<any, any>('change_title', {
            description: 'Change the title of the current HAPI chat session. Call once when the user\'s primary objective is clear; use a concise task title.',
            title: 'Change Chat Title',
            inputSchema: changeTitleInputSchema,
        }, async (args: { title: string }) => {
            const response = await handler(args.title);
            logger.debug('[hapiMCP] Response:', response);
            const displayTitle = normalizeSessionDisplayTitle(args.title) ?? args.title;

            if (response.success) {
                onChangeTitle?.(displayTitle);
                return {
                    content: [
                        {
                            type: 'text' as const,
                            text: `Successfully changed chat title to: "${displayTitle}"`,
                        },
                    ],
                    isError: false,
                };
            }

            return {
                content: [
                    {
                        type: 'text' as const,
                        text: `Failed to change chat title: ${response.error || 'Unknown error'}`,
                    },
                ],
                isError: true,
            };
        });
    }

    mcp.registerTool<any, any>('display_image', {
        description: `Display a local image file to the human user inline in the current HAPI chat session. ${DISPLAY_IMAGE_PROMPT_CURSOR}`,
        title: 'Display Image',
        inputSchema: displayImageInputSchema,
    }, async (args: { path: string; title?: string }) => {
        logger.debug('[hapiMCP] Display image:', args.path);

        try {
            const image = await displayInlineMedia(args, 'image', 'display_image');

            return {
                content: [
                    {
                        type: 'text' as const,
                        text: `Displayed image: ${image.fileName}`,
                    },
                ],
                isError: false,
            };
        } catch (error) {
            const message = error instanceof Error ? error.message : String(error);
            logger.debug('[hapiMCP] Failed to display image:', message);
            return {
                content: [
                    {
                        type: 'text' as const,
                        text: `Failed to display image: ${message}`,
                    },
                ],
                isError: true,
            };
        }
    });

    mcp.registerTool<any, any>('display_video', {
        description: `Display a local mp4 or webm file inline in the current HAPI chat session. ${DISPLAY_VIDEO_PROMPT_CURSOR}`,
        title: 'Display Video',
        inputSchema: displayVideoInputSchema,
    }, async (args: { path: string; title?: string }) => {
        logger.debug('[hapiMCP] Display video:', args.path);

        try {
            const video = await displayInlineMedia(args, 'video', 'display_video');

            return {
                content: [
                    {
                        type: 'text' as const,
                        text: `Displayed video: ${video.fileName}`,
                    },
                ],
                isError: false,
            };
        } catch (error) {
            const message = error instanceof Error ? error.message : String(error);
            logger.debug('[hapiMCP] Failed to display video:', message);
            return {
                content: [
                    {
                        type: 'text' as const,
                        text: `Failed to display video: ${message}`,
                    },
                ],
                isError: true,
            };
        }
    });

    mcp.registerTool<any, any>('display_media', {
        description: `Send a local image, video, audio, or other file to the current HAPI chat session. Recognized media is shown inline; other files use a download card. ${DISPLAY_MEDIA_PROMPT_CURSOR}`,
        title: 'Display Media',
        inputSchema: displayMediaInputSchema,
    }, async (args: { path: string; title?: string }) => {
        logger.debug('[hapiMCP] Display media:', args.path);

        try {
            const media = await displayInlineMedia(args, 'media', 'display_media');
            return {
                content: [{ type: 'text' as const, text: `Displayed media: ${media.fileName}` }],
                isError: false,
            };
        } catch (error) {
            const message = error instanceof Error ? error.message : String(error);
            logger.debug('[hapiMCP] Failed to display media:', message);
            return {
                content: [{ type: 'text' as const, text: `Failed to display media: ${message}` }],
                isError: true,
            };
        }
    });

    mcp.registerTool<any, any>('send_file', {
        description: 'Send a local file to the user\'s phone as a native download card (save/share in-app, no browser hop). Works at any size; the hub streams it from disk with Range support, so use this instead of display_media for APKs, archives, or anything over the inline limit (25 MiB images, 64 MiB audio/video). The card filename should be the Chinese project name + version (e.g. 知音-2.6.7.apk) and must end at the file extension with nothing after it; never append size, build flags, or notes — put all explanation in the message body. The card uses the shared-file download origin, preferring Tailscale Funnel and independent of the Hub public URL used for the phone connection. For a remote direct-download URL, use render_block with type "file" instead; send_file only accepts a local path.',
        title: 'Send File',
        inputSchema: sendFileInputSchema,
    }, async (args: { path: string; title?: string }) => {
        logger.debug('[hapiMCP] Send file:', args.path);

        try {
            const staged = await stageSharedFileOnHub(args.path, args.title);
            const url = sharedFileOrigin() + staged.urlPath;
            const size = formatFileSize(staged.size);
            const message = richBlocksEnabled
                ? '```hapi-block\n' + JSON.stringify({
                    v: 1,
                    type: 'file',
                    url,
                    fileName: staged.name,
                    size: staged.size
                }) + '\n```'
                : `[${staged.name}](${url})`;

            client.sendAgentMessage({ type: 'message', id: randomUUID(), message });

            return {
                content: [{
                    type: 'text' as const,
                    text: `Posted a download card for ${staged.name} (${size}). The card is already in the chat; do not paste the raw URL again.`
                }],
                isError: false,
            };
        } catch (error) {
            const message = error instanceof Error ? error.message : String(error);
            logger.debug('[hapiMCP] Failed to send file:', message);
            return {
                content: [{ type: 'text' as const, text: `Failed to send file: ${message}` }],
                isError: true,
            };
        }
    });

    if (richBlocksEnabled) mcp.registerTool<any, any>('render_block', {
        description: 'Render one validated hapi-block/v1 structured block to the human user in the current HAPI chat. Pass one raw JSON object string with required "v":1 (no markdown fence). Use it only for shapes openui cannot express: a decision (choice/confirm), a QR payload, a link card, a file download card, an artifact, citations, a gallery, tags, a long appendix, or heatmap/scatter/gauge charts. An artifact is only for markdown/text/html reports; images use display_image/gallery, media use display_video/display_media, downloads use file, and local files use send_file. Use link for a web page/repo and file for a direct-download URL; never paste a bare URL when a card is possible. Relations between numbers belong in render_ui. Do not use it for prose, explanation, or real code. Invalid blocks are rejected.',
        title: 'Render Structured Block',
        inputSchema: renderBlockInputSchema,
    }, async (args: { block: string }) => {
        const parsed = parseRichBlock(args.block);
        if (!parsed.ok) {
            return {
                content: [{
                    type: 'text' as const,
                    text: `Rejected hapi-block: ${parsed.error}. Use ordinary Markdown or fix the fields.`,
                }],
                isError: true,
            };
        }
        if (parsed.block.type === 'artifact') {
            // ReadFile only serves the session working directory. Snapshot an
            // outside file here so the card cannot render and then fail on tap.
            const cwd = workingDirectory ?? process.cwd();
            const originalPath = parsed.block.path;
            const snapshot = await snapshotArtifactPath(originalPath, cwd);
            if (!snapshot.ok) {
                return {
                    content: [{
                        type: 'text' as const,
                        text: `Rejected hapi-block: ${snapshot.error}`,
                    }],
                    isError: true,
                };
            }
            const inspectPath = resolve(cwd, snapshot.path);
            let content: ArtifactContentCheck;
            try {
                content = await checkArtifactContent(inspectPath);
            } catch (error) {
                const message = error instanceof Error ? error.message : String(error);
                return {
                    content: [{
                        type: 'text' as const,
                        text: `Rejected hapi-block: could not inspect artifact: ${message}`,
                    }],
                    isError: true,
                };
            }
            if (!content.ok) {
                if (snapshot.copied) {
                    await rm(inspectPath, { force: true }).catch(() => {});
                }
                return {
                    content: [{
                        type: 'text' as const,
                        text: `Rejected hapi-block: "${content.fileName}" looks like ${content.reason}. ${ARTIFACT_BINARY_HINT}.`,
                    }],
                    isError: true,
                };
            }
            if (snapshot.copied) {
                logger.debug('[hapiMCP] artifact outside the workspace, card points at snapshot:', snapshot.path);
            }
            parsed.block.path = snapshot.path;
        }
        const fence = '```hapi-block\n' + JSON.stringify(parsed.block) + '\n```';
        client.sendAgentMessage({
            type: 'message',
            message: fence,
            id: randomUUID(),
        });
        return {
            content: [{ type: 'text' as const, text: 'Rendered structured block.' }],
            isError: false,
        };
    });

    if (richBlocksEnabled) mcp.registerTool<any, any>('render_ui', {
        description: 'Render one openui program inline in the current HAPI chat. Pass the program (the lines that would go inside a ```openui fence). Prefer it whenever the numbers have a relation — before/after, trend, share, rank, detail, progress — because the components render where the sentence was; a Panel frame is only for a whole deliverable to keep or forward. The server parses it first: a program with no root is rejected with the parser issues, and a program that renders with issues is still shown but the issues come back so the next one can be clean.',
        title: 'Render Openui',
        inputSchema: renderUiInputSchema,
    }, async (args: { program: string }) => {
        const evaluation = renderOpenUi(args.program);
        if (!evaluation.root) {
            const detail = evaluation.issues
                .slice(0, 5)
                .map((issue) => `line ${issue.line}: ${issue.code} ${issue.message}`)
                .join('; ');
            return {
                content: [{
                    type: 'text' as const,
                    text: `Rejected openui: ${detail || 'no root component'}. Fix the program and call render_ui again, or use ordinary Markdown.`,
                }],
                isError: true,
            };
        }
        const violations = auditConclusionCard(evaluation.root);
        if (violations.length > 0) {
            const detail = violations.map((v) => `${v.rule} (${v.detail})`).join('; ');
            return {
                content: [{
                    type: 'text' as const,
                    text: `Rejected openui card shape: ${detail}. Rewrite the card so the lead line is the first row, it stays under six sentences, paths and URLs move to the Markdown above the card, and it closes with 需要你：…; then call render_ui again. Ordinary Markdown is the other way out.`,
                }],
                isError: true,
            };
        }
        const fence = '```openui\n' + args.program.trim() + '\n```';
        client.sendAgentMessage({
            type: 'message',
            message: fence,
            id: randomUUID(),
        });
        const issues = evaluation.issues
            .slice(0, 5)
            .map((issue) => `line ${issue.line}: ${issue.code}`)
            .join('; ');
        // 2026-12-08：卡不是每轮都要收尾。回执在模型准备写“收尾段”之前给一句
        // 明确指令，比提示词里的规则更靠得住；组件裸嵌正文时同样适用。
        return {
            content: [{
                type: 'text' as const,
                text: issues.length > 0
                    ? `Rendered, but some nodes degraded (${issues}). Do not restate these numbers in prose; explain around them instead.`
                    : 'Rendered. Do not restate these numbers in prose; write the explanation around the component, or end the turn here.',
            }],
            isError: false,
        };
    });

    mcp.registerTool<any, any>(SESSION_JOB_TOOL_NAME, {
        description: SESSION_JOB_TOOL_DESCRIPTION,
        title: 'Session-Attached Job',
        inputSchema: sessionJobInputSchema,
    }, async (args: SessionJobToolArgs) => {
        logger.debug('[hapiMCP] session_job:', args.action, args.jobKey);
        const result = await handleSessionJobTool(args, client.sessionId);
        return {
            content: [{ type: 'text' as const, text: result.text }],
            isError: result.isError,
        };
    });

    mcp.registerTool<any, any>(SCHEDULE_TOOL_NAME, {
        description: SCHEDULE_TOOL_DESCRIPTION,
        title: 'Schedules & Routines',
        inputSchema: scheduleInputSchema,
    }, async (args: ScheduleToolArgs) => {
        logger.debug('[hapiMCP] schedule:', args.action, args.id);
        const result = await handleScheduleTool(args);
        return {
            content: [{ type: 'text' as const, text: result.text }],
            isError: result.isError,
        };
    });

    if (!peerToolsDisabled) {
        mcp.registerTool<any, any>('ping_peer', {
            description: PING_PEER_TOOL_DESCRIPTION,
            title: 'Ping Peer Session',
            inputSchema: pingPeerInputSchema,
        }, async (args: {
            sessionIdPrefix: string;
            message?: string;
            handoffFile?: string;
            summary?: string;
            deliveryMode?: PeerDeliveryMode;
            wake?: boolean;
        }) => {
            logger.debug('[hapiMCP] ping_peer:', args.sessionIdPrefix);
            try {
                const result = await pingPeer({
                    sessionIdPrefix: args.sessionIdPrefix,
                    ...(args.handoffFile
                        ? { handoff: { filePath: args.handoffFile, summary: args.summary ?? '' } }
                        : { message: args.message ?? '' }),
                    deliveryMode: args.deliveryMode,
                    wake: args.wake === true,
                });
                return {
                    content: [
                        {
                            type: 'text' as const,
                            text: (result.delivery === 'accepted'
                                ? `Accepted for ${result.sessionId}${result.resumed ? ' (resumed)' : ''} (${result.name}) localId=${result.localId} — delivery shows in the recipient chat when its runtime consumes it`
                                : `${result.delivery} to ${result.sessionId}${result.resumed ? ' (resumed)' : ''} (${result.name}) localId=${result.localId}`)
                                + (result.handoffPath ? `\nHandoff: ${result.handoffPath}` : ''),
                        },
                    ],
                    isError: false,
                };
            } catch (error) {
                const message = error instanceof PingPeerError
                    ? error.message
                    : error instanceof Error
                        ? error.message
                        : String(error);
                logger.debug('[hapiMCP] ping_peer failed:', message);
                return {
                    content: [
                        {
                            type: 'text' as const,
                            text: `Failed to ping peer: ${message}`,
                        },
                    ],
                    isError: true,
                };
            }
        });

        mcp.registerTool<any, any>('spawn_peer', {
            description: SPAWN_PEER_TOOL_DESCRIPTION,
            title: 'Spawn Peer Session',
            inputSchema: spawnPeerInputSchema,
        }, async (args: {
            directory: string
            message: string
            name?: string
            machine?: string
            agent?: string
            model?: string
            effort?: string
            sessionType?: 'simple' | 'worktree'
            permissionMode?: string
        }) => {
            logger.debug('[hapiMCP] spawn_peer:', args.directory, args.machine ? `machine=${args.machine}` : '');
            try {
                const metadata = client.getMetadata()
                const summaryMeta = toSessionSummaryMetadata(metadata)
                const result = await spawnPeer({
                    directory: args.directory,
                    cwd: resolveMcpSpawnPeerCwd({
                        workingDirectory,
                        skillWorkingDirectory: skillLookup?.workingDirectory,
                        sessionPath: metadata?.path,
                    }),
                    message: args.message,
                    name: args.name,
                    machine: args.machine,
                    agent: args.agent as Parameters<typeof spawnPeer>[0]['agent'],
                    model: args.model,
                    effort: args.effort,
                    sessionType: args.sessionType,
                    permissionMode: args.permissionMode as Parameters<typeof spawnPeer>[0]['permissionMode'],
                    parent: {
                        sessionId: client.sessionId,
                        name: metadata?.name ?? null,
                        agentSessionId: summaryMeta?.agentSessionId ?? null,
                    },
                    requireParent: true,
                });
                return {
                    content: [
                        {
                            type: 'text' as const,
                            text: `Spawned ${result.sessionId} (${result.name})`,
                        },
                    ],
                    isError: false,
                };
            } catch (error) {
                const message = error instanceof SpawnPeerError
                    ? error.message
                    : error instanceof Error
                        ? error.message
                        : String(error);
                logger.debug('[hapiMCP] spawn_peer failed:', message);
                return {
                    content: [
                        {
                            type: 'text' as const,
                            text: `Failed to spawn peer: ${message}`,
                        },
                    ],
                    isError: true,
                };
            }
        });

        mcp.registerTool<any, any>('inspect_peer', {
            description: INSPECT_PEER_TOOL_DESCRIPTION,
            title: 'Inspect Peer Session',
            inputSchema: inspectPeerInputSchema,
        }, async (args: { sessionIdPrefix: string; messageLimit?: number }) => {
            logger.debug('[hapiMCP] inspect_peer:', args.sessionIdPrefix);
            try {
                const result = await inspectPeer({
                    sessionIdPrefix: args.sessionIdPrefix,
                    messageLimit: args.messageLimit,
                });
                return {
                    content: [
                        {
                            type: 'text' as const,
                            text: formatInspectPeerReport(result),
                        },
                    ],
                    isError: false,
                };
            } catch (error) {
                const message = error instanceof PingPeerError
                    ? error.message
                    : error instanceof Error
                        ? error.message
                        : String(error);
                logger.debug('[hapiMCP] inspect_peer failed:', message);
                return {
                    content: [
                        {
                            type: 'text' as const,
                            text: `Failed to inspect peer: ${message}`,
                        },
                    ],
                    isError: true,
                };
            }
        });

        mcp.registerTool<any, any>('list_peers', {
            description: LIST_PEERS_TOOL_DESCRIPTION,
            title: 'List Peer Sessions',
            inputSchema: listPeersInputSchema,
        }, async (args: { limit?: number; includeInactive?: boolean }) => {
            logger.debug('[hapiMCP] list_peers');
            try {
                const limit = args.limit ?? 30;
                const includeInactive = args.includeInactive === true;
                const sessions = await listPeerSessions({
                    limit: peerListFetchLimit(limit, { excludeCaller: true }),
                    includeInactive,
                });
                const peerCount = sessions.filter((session) => session.id !== client.sessionId).length;
                return {
                    content: [
                        {
                            type: 'text' as const,
                            text: formatPeerSessionsList(sessions, {
                                maxRows: limit,
                                hasMore: peerCount > limit,
                                excludeSessionId: client.sessionId,
                                includeInactive,
                            }),
                        },
                    ],
                    isError: false,
                };
            } catch (error) {
                const message = error instanceof PingPeerError
                    ? error.message
                    : error instanceof Error
                        ? error.message
                        : String(error);
                logger.debug('[hapiMCP] list_peers failed:', message);
                return {
                    content: [
                        {
                            type: 'text' as const,
                            text: `Failed to list peers: ${message}`,
                        },
                    ],
                    isError: true,
                };
            }
        });
    }

    mcp.registerTool<any, any>('spawn_session', {
        description:
            'Spawn a child HAPI session on this machine and optionally send it a first prompt. '
            + 'Use spawn for a new workstream (own context, can run in parallel); use ping_peer to continue an existing child instead of spawning again. '
            + 'Children share this session\'s workspace by default (same directory on disk, edits visible to everyone); pass directory only to supervise another project. '
            + 'One assignment per child, name it with label. '
            + 'When the user asks for a 子窗口 / 子会话 / independent session that can receive follow-up instructions while it runs, use this tool - NOT the built-in Agent/Task subagent, which runs inside the current turn and cannot receive messages until the turn ends. '
            + 'Children report back automatically when a turn ends, waits for approval, or exits - do not poll. '
            + 'Child permission mode follows the hub orchestration policy (allow-all by default; explicit permissionMode wins). '
            + 'Multi-level: a child may spawn its own children. Requires user approval unless allowed.',
        title: 'Spawn Child Session',
        inputSchema: spawnSessionInputSchema,
    }, async (args: {
        directory: string;
        prompt?: string;
        label?: string;
        agent?: string;
        model?: string;
        effort?: string;
        modelReasoningEffort?: string;
        permissionMode?: string;
        yolo?: boolean;
        sessionType?: 'simple' | 'worktree';
    }) => {
        logger.debug('[hapiMCP] spawn_session:', args.directory);
        try {
            const result = await spawnChildSession({
                parentSessionId: client.sessionId,
                directory: args.directory,
                prompt: args.prompt,
                label: args.label,
                agent: args.agent,
                model: args.model,
                effort: args.effort,
                modelReasoningEffort: args.modelReasoningEffort,
                permissionMode: args.permissionMode,
                yolo: args.yolo,
                sessionType: args.sessionType,
            });
            const lines = [
                `已创建子会话${result.name ? `「${result.name}」` : ''} (${result.sessionId})。`,
            ];
            if (args.prompt) {
                lines.push(result.promptDelivered ? '首条提示词已送达。' : '首条提示词未送达。');
            }
            if (result.warning) {
                lines.push(result.warning);
            }
            lines.push('子会话结束一轮 / 等待授权 / 退出时，这里会收到系统通知，不用轮询。');
            return {
                content: [{ type: 'text' as const, text: lines.join('\n') }],
                isError: false,
            };
        } catch (error) {
            const message = error instanceof Error ? error.message : String(error);
            logger.debug('[hapiMCP] spawn_session failed:', message);
            return {
                content: [{ type: 'text' as const, text: `Failed to spawn session: ${message}` }],
                isError: true,
            };
        }
    });

    if (skillLookup) {
        mcp.registerTool<any, any>('skill_lookup', {
            description: 'Load a HAPI skill by exact name. When a user message starts with $name, call this tool with that name before acting.',
            title: 'Look Up Skill',
            inputSchema: skillLookupInputSchema,
        }, async (args: { name: string }) => {
            logger.debug('[hapiMCP] Looking up skill:', args.name);
            try {
                const skill = await resolveSkill(args.name, skillLookup.workingDirectory, {
                    flavor: skillLookup.flavor
                });
                if (!skill) {
                    throw new Error(`Skill not found: ${args.name}`);
                }

                const header = [
                    `Skill: ${skill.name}`,
                    ...(skill.description ? [`Description: ${skill.description}`] : [])
                ].join('\n');
                return {
                    content: [
                        {
                            type: 'text' as const,
                            text: `${header}\n\n${skill.body}`,
                        },
                    ],
                    isError: false,
                };
            } catch (error) {
                const message = error instanceof Error ? error.message : String(error);
                logger.debug('[hapiMCP] Failed to look up skill:', message);
                return {
                    content: [
                        {
                            type: 'text' as const,
                            text: `Failed to look up skill: ${message}`,
                        },
                    ],
                    isError: true,
                };
            }
        });
    }

    return mcp;
}

function readMcpSessionId(req: IncomingMessage): string | undefined {
    const raw = req.headers['mcp-session-id'];
    if (typeof raw === 'string') {
        return raw;
    }
    if (Array.isArray(raw)) {
        return raw[0];
    }
    return undefined;
}

export async function startHappyServer(client: ApiSessionClient, options: StartHappyServerOptions = {}) {
    const emitTitleSummary = options.emitTitleSummary ?? true;
    const enableChangeTitle = options.enableChangeTitle ?? true;
    const transports = new Map<string, StreamableHTTPServerTransport>();
    const mcps = new Map<string, McpServer>();

    const createMcpTransport = () => {
        const mcp = createHapiMcpServer(
            client,
            emitTitleSummary,
            enableChangeTitle,
            options.skillLookup,
            options.workingDirectory,
            options.onChangeTitle
        );
        const transport = new StreamableHTTPServerTransport({
            sessionIdGenerator: () => randomUUID(),
            onsessioninitialized: (sessionId) => {
                transports.set(sessionId, transport);
                mcps.set(sessionId, mcp);
            },
            onsessionclosed: (sessionId) => {
                transports.delete(sessionId);
                const server = mcps.get(sessionId);
                mcps.delete(sessionId);
                void server?.close();
            },
        });
        void mcp.connect(transport);
        return transport;
    };

    const server = createServer(async (req, res) => {
        try {
            const sessionId = readMcpSessionId(req);
            const transport = sessionId
                ? transports.get(sessionId)
                : createMcpTransport();

            if (!transport) {
                if (!res.headersSent) {
                    res.writeHead(404).end();
                }
                return;
            }

            await transport.handleRequest(req, res);
        } catch (error) {
            logger.debug("Error handling request:", error);
            if (!res.headersSent) {
                res.writeHead(500).end();
            }
        }
    });

    const baseUrl = await new Promise<URL>((resolve) => {
        server.listen(0, "127.0.0.1", () => {
            const addr = server.address() as AddressInfo;
            resolve(new URL(`http://127.0.0.1:${addr.port}`));
        });
    });

    const mcpUrl = baseUrl.toString();
    client.updateMetadata((metadata) => ({
        ...metadata,
        hapiMcpUrl: mcpUrl,
    }));

    const peerToolsDisabled = isPeerToolsDisabled();
    const richBlocksEnabled = process.env.HAPI_RICH_BLOCKS !== '0';
    const allToolNames = [
        ...(enableChangeTitle ? ['change_title'] : []),
        'display_image',
        'display_video',
        'display_media',
        'send_file',
        ...(richBlocksEnabled ? ['render_block', 'render_ui'] : []),
        SESSION_JOB_TOOL_NAME,
        SCHEDULE_TOOL_NAME,
        ...(peerToolsDisabled ? [] : (['list_peers', 'ping_peer', 'inspect_peer', 'spawn_peer', 'spawn_session'] as const)),
    ];
    if (options.skillLookup) {
        allToolNames.push('skill_lookup');
    }
    const enabled = options.enabledTools ? new Set<string>(options.enabledTools) : null;
    const toolNames = enabled ? allToolNames.filter((name) => enabled.has(name)) : allToolNames;

    return {
        url: mcpUrl,
        toolNames,
        stop: () => {
            logger.debug('[hapiMCP] Stopping server');
            for (const mcp of mcps.values()) {
                mcp.close();
            }
            transports.clear();
            mcps.clear();
            server.close();
        }
    };
}
