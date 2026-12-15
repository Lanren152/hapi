/**
 * HAPI MCP STDIO Bridge
 *
 * Minimal STDIO MCP server exposing HAPI tools such as `change_title`, `display_image`, `display_video`, `display_media`, `list_peers`, `ping_peer`, `inspect_peer`, and `spawn_peer`.
 * On invocation it forwards the tool call to an existing HAPI HTTP MCP server
 * using the StreamableHTTPClientTransport.
 *
 * Configure the target HTTP MCP URL via env var `HAPI_HTTP_MCP_URL` or
 * via CLI flag `--url <http://127.0.0.1:PORT>`.
 *
 * Note: This process must not print to stdout as it would break MCP STDIO.
 */

import { McpServer } from '@modelcontextprotocol/sdk/server/mcp.js';
import { StdioServerTransport } from '@modelcontextprotocol/sdk/server/stdio.js';
import { Client } from '@modelcontextprotocol/sdk/client/index.js';
import { StreamableHTTPClientTransport } from '@modelcontextprotocol/sdk/client/streamableHttp.js';
import { z } from 'zod';
import { PeerDeliveryModeSchema } from '@/modules/pingPeer/deliveryMode';
import { DISPLAY_IMAGE_PROMPT_CURSOR, DISPLAY_MEDIA_PROMPT_CURSOR, DISPLAY_VIDEO_PROMPT_CURSOR } from '@/modules/common/displayImagePrompt';
import { AgentFlavorSchema } from '@hapi/protocol';
import { PermissionModeSchema } from '@hapi/protocol/schemas';
import {
  INSPECT_PEER_TOOL_DESCRIPTION,
  LIST_PEERS_INCLUDE_INACTIVE_PARAM_DESCRIPTION,
  LIST_PEERS_TOOL_DESCRIPTION,
  PEER_DELIVERY_MODE_DESCRIPTION,
  PEER_WAKE_PARAM_DESCRIPTION,
  PING_PEER_TOOL_DESCRIPTION,
  SESSION_ID_PREFIX_PARAM_DESCRIPTION,
  SPAWN_PEER_TOOL_DESCRIPTION,
} from '@hapi/protocol/sessionCitation';
import { PEER_HANDOFF_SUMMARY_LIMIT, SESSION_NAME_MAX_LENGTH } from '@hapi/protocol';
import { CREATABLE_AGENT_FLAVORS } from '@hapi/protocol/modes';
;
import { isPeerToolsDisabled, PEER_TOOL_NAMES } from '@/modules/common/peerTools';
import {
  SESSION_JOB_TOOL_DESCRIPTION,
  SESSION_JOB_TOOL_NAME,
  sessionJobInputSchema,
} from '@/modules/sessionJob/sessionJobMcp';
import {
  SCHEDULE_TOOL_DESCRIPTION,
  SCHEDULE_TOOL_NAME,
  scheduleInputSchema,
} from '@/modules/schedule/scheduleMcp';

const DEFAULT_TOOL_NAMES = ['change_title', 'display_image', 'display_video', 'display_media', 'send_file', 'render_block', 'render_ui', 'list_peers', 'ping_peer', 'inspect_peer', 'spawn_peer', 'spawn_session', SESSION_JOB_TOOL_NAME, SCHEDULE_TOOL_NAME];

function parseArgs(argv: string[]): { url: string | null; toolNames: Set<string> } {
  let url: string | null = null;
  let toolNames = new Set(DEFAULT_TOOL_NAMES);
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a === '--url' && i + 1 < argv.length) {
      url = argv[i + 1];
      i++;
    } else if (a === '--tools' && i + 1 < argv.length) {
      toolNames = new Set(argv[i + 1].split(',').map((name) => name.trim()).filter(Boolean));
      i++;
    } else if (a === '--hapi-session-id' && i + 1 < argv.length) {
      // Orphan-reap stamp only (#2003); consume so the value is not left as a stray argv token.
      i++;
    } else if (a.startsWith('--hapi-session-id=')) {
      // `--hapi-session-id=<uuid>` form — nothing further to consume.
    }
  }
  return { url, toolNames };
}

export async function runHappyMcpStdioBridge(argv: string[]): Promise<void> {
  try {
    // Resolve target HTTP MCP URL
    const { url: urlFromArgs, toolNames } = parseArgs(argv);

    // HAPI_DISABLE_PEER_TOOLS=1: drop peer tools even when explicitly listed,
    // so a wrapped agent cannot re-enable them via a stale --tools value.
    if (isPeerToolsDisabled()) {
      for (const name of PEER_TOOL_NAMES) toolNames.delete(name);
      // spawn_session is HAPI's orchestration peer tool; same gate as spawn_peer.
      toolNames.delete('spawn_session');
    }

    if (process.env.HAPI_RICH_BLOCKS === '0') {
      toolNames.delete('render_block');
      toolNames.delete('render_ui');
    }

    const baseUrl = urlFromArgs || process.env.HAPI_HTTP_MCP_URL || '';

    if (!baseUrl) {
      // Write to stderr; never stdout.
      process.stderr.write(
        '[hapi-mcp] Missing target URL. Set HAPI_HTTP_MCP_URL or pass --url <http://127.0.0.1:PORT>\n'
      );
      process.exit(2);
    }

    let httpClient: Client | null = null;

    async function ensureHttpClient(): Promise<Client> {
      if (httpClient) return httpClient;
      const client = new Client(
        { name: 'hapi-stdio-bridge', version: '1.0.0' },
        { capabilities: {} }
      );

      const transport = new StreamableHTTPClientTransport(new URL(baseUrl));
      await client.connect(transport);
      httpClient = client;
      return client;
    }

    // Create STDIO MCP server
    const server = new McpServer({
      name: 'HAPI MCP Bridge',
      version: '1.0.0',
    });

    // Register tools and forward to HTTP MCP
    const changeTitleInputSchema: z.ZodTypeAny = z.object({
      title: z.string().describe('The new title for the chat session'),
    });

    if (toolNames.has('change_title')) {
      server.registerTool<any, any>(
        'change_title',
        {
          description: 'Change the title of the current chat session',
          title: 'Change Chat Title',
          inputSchema: changeTitleInputSchema,
        },
        async (args: Record<string, unknown>) => {
          try {
            const client = await ensureHttpClient();
            const response = await client.callTool({ name: 'change_title', arguments: args });
            // Pass-through response from HTTP server
            return response as any;
          } catch (error) {
            return {
              content: [
                { type: 'text' as const, text: `Failed to change chat title: ${error instanceof Error ? error.message : String(error)}` },
              ],
              isError: true,
            };
          }
        }
      );
    }


    const displayImageInputSchema: z.ZodTypeAny = z.object({
      path: z.string().describe('Absolute filesystem path of the local image to display to the human user. This file is sent for user display, not provided to the model for image inspection'),
      title: z.string().optional().describe('Optional display title or filename shown to the human user'),
    });

    if (toolNames.has('display_image')) {
      server.registerTool<any, any>(
        'display_image',
        {
          description: `Display a local image file to the human user inline in the current HAPI chat session. ${DISPLAY_IMAGE_PROMPT_CURSOR}`,
          title: 'Display Image',
          inputSchema: displayImageInputSchema,
        },
        async (args: Record<string, unknown>) => {
          try {
            const client = await ensureHttpClient();
            const response = await client.callTool({ name: 'display_image', arguments: args });
            return response as any;
          } catch (error) {
            return {
              content: [
                { type: 'text' as const, text: `Failed to display image: ${error instanceof Error ? error.message : String(error)}` },
              ],
              isError: true,
            };
          }
        }
      );
    }

    const displayVideoInputSchema: z.ZodTypeAny = z.object({
      path: z.string().describe('Local filesystem path of the video to display inline (mp4 or webm)'),
      title: z.string().optional().describe('Optional display title or filename for the video'),
    });

    if (toolNames.has('display_video')) {
      server.registerTool<any, any>(
        'display_video',
        {
          description: `Display a local mp4 or webm file inline in the current HAPI chat session. ${DISPLAY_VIDEO_PROMPT_CURSOR}`,
          title: 'Display Video',
          inputSchema: displayVideoInputSchema,
        },
        async (args: Record<string, unknown>) => {
          try {
            const client = await ensureHttpClient();
            const response = await client.callTool({ name: 'display_video', arguments: args });
            return response as any;
          } catch (error) {
            return {
              content: [
                { type: 'text' as const, text: `Failed to display video: ${error instanceof Error ? error.message : String(error)}` },
              ],
              isError: true,
            };
          }
        }
      );
    }

    const displayMediaInputSchema: z.ZodTypeAny = z.object({
      path: z.string().describe('Local filesystem path of the media or file to send to the user'),
      title: z.string().trim().min(1).max(255).optional().describe('Optional display title or filename'),
    });

    if (toolNames.has('display_media')) {
      server.registerTool<any, any>(
        'display_media',
        {
          description: `Send a local image, video, audio, or other file to the current HAPI chat session. ${DISPLAY_MEDIA_PROMPT_CURSOR}`,
          title: 'Display Media',
          inputSchema: displayMediaInputSchema,
        },
        async (args: Record<string, unknown>) => {
          try {
            const client = await ensureHttpClient();
            return await client.callTool({ name: 'display_media', arguments: args }) as any;
          } catch (error) {
            return {
              content: [{ type: 'text' as const, text: `Failed to display media: ${error instanceof Error ? error.message : String(error)}` }],
              isError: true,
            };
          }
        }
      );
    }

    const sendFileInputSchema: z.ZodTypeAny = z.object({
      path: z.string().describe('Local filesystem path of the file to send to the user'),
      title: z.string().trim().min(1).max(255).optional().describe('Optional Chinese display filename (project name + version + extension, e.g. 知音-2.6.7.apk); must end with the same extension as the source file with nothing after it; never append notes'),
    });

    if (toolNames.has('send_file')) {
      server.registerTool<any, any>(
        'send_file',
        {
          description: 'Send a local file to the current HAPI chat session as a native download card. Use this instead of display_media for APKs, archives, or anything over the inline limit (25 MiB images, 64 MiB audio/video). The card uses the shared-file download origin, preferring Tailscale Funnel.',
          title: 'Send File',
          inputSchema: sendFileInputSchema,
        },
        async (args: Record<string, unknown>) => {
          try {
            const client = await ensureHttpClient();
            return await client.callTool({ name: 'send_file', arguments: args }) as any;
          } catch (error) {
            return {
              content: [{ type: 'text' as const, text: `Failed to send file: ${error instanceof Error ? error.message : String(error)}` }],
              isError: true,
            };
          }
        }
      );
    }

    const renderBlockInputSchema: z.ZodTypeAny = z.object({
      block: z.string().min(1).describe(
        'One hapi-block/v1 object serialized as JSON. The server validates it before rendering.'
      ),
    });

    if (toolNames.has('render_block')) {
      server.registerTool<any, any>(
        'render_block',
        {
          description: 'Render one hapi-block/v1 structured block to the human user in the current HAPI chat. Use it only for shapes openui cannot express: a decision (choice/confirm), a QR payload, a file or produced artifact, citations, a gallery, tags, a long appendix, or heatmap/scatter/gauge charts. Relations between numbers belong in render_ui. Do not use it for prose, explanation, or real code. Invalid blocks are rejected.',
          title: 'Render Structured Block',
          inputSchema: renderBlockInputSchema,
        },
        async (args: Record<string, unknown>) => {
          try {
            const client = await ensureHttpClient();
            const response = await client.callTool({ name: 'render_block', arguments: args });
            return response as any;
          } catch (error) {
            return {
              content: [
                { type: 'text' as const, text: `Failed to render block: ${error instanceof Error ? error.message : String(error)}` },
              ],
              isError: true,
            };
          }
        }
      );
    }

    const renderUiInputSchema: z.ZodTypeAny = z.object({
      program: z.string().min(1).describe(
        'One openui program: the lines that would go inside a ```openui fence, without the fence itself.'
      ),
    });

    if (toolNames.has('render_ui')) {
      server.registerTool<any, any>(
        'render_ui',
        {
          description: 'Render one openui program inline in the current HAPI chat. Prefer it whenever the numbers have a relation — before/after, trend, share, rank, detail, progress — because the components render where the sentence was; a Panel frame is only for a whole deliverable to keep or forward.',
          title: 'Render Openui',
          inputSchema: renderUiInputSchema,
        },
        async (args: Record<string, unknown>) => {
          try {
            const client = await ensureHttpClient();
            const response = await client.callTool({ name: 'render_ui', arguments: args });
            return response as any;
          } catch (error) {
            return {
              content: [
                { type: 'text' as const, text: `Failed to render card: ${error instanceof Error ? error.message : String(error)}` },
              ],
              isError: true,
            };
          }
        }
      );
    }

    const pingPeerInputSchema: z.ZodTypeAny = z.object({
      sessionIdPrefix: z.string().trim().min(1).describe(SESSION_ID_PREFIX_PARAM_DESCRIPTION),
      message: z.string().min(1).optional().describe('Short message text to deliver to the target session'),
      handoffFile: z.string().trim().min(1).optional()
        .describe('Absolute path of a Markdown handoff document; requires summary and is mutually exclusive with message.'),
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

    if (toolNames.has(SESSION_JOB_TOOL_NAME)) {
      server.registerTool<any, any>(
        SESSION_JOB_TOOL_NAME,
        {
          description: SESSION_JOB_TOOL_DESCRIPTION,
          title: 'Session-Attached Job',
          inputSchema: sessionJobInputSchema,
        },
        async (args: Record<string, unknown>) => {
          try {
            const client = await ensureHttpClient();
            const response = await client.callTool({ name: SESSION_JOB_TOOL_NAME, arguments: args });
            return response as any;
          } catch (error) {
            return {
              content: [
                {
                  type: 'text' as const,
                  text: `Failed to run session_job: ${error instanceof Error ? error.message : String(error)}`,
                },
              ],
              isError: true,
            };
          }
        }
      );
    }

    if (toolNames.has(SCHEDULE_TOOL_NAME)) {
      server.registerTool<any, any>(
        SCHEDULE_TOOL_NAME,
        {
          description: SCHEDULE_TOOL_DESCRIPTION,
          title: 'Schedules & Routines',
          inputSchema: scheduleInputSchema,
        },
        async (args: Record<string, unknown>) => {
          try {
            const client = await ensureHttpClient();
            const response = await client.callTool({ name: SCHEDULE_TOOL_NAME, arguments: args });
            return response as any;
          } catch (error) {
            return {
              content: [
                {
                  type: 'text' as const,
                  text: `Failed to run schedule: ${error instanceof Error ? error.message : String(error)}`,
                },
              ],
              isError: true,
            };
          }
        }
      );
    }

    if (toolNames.has('ping_peer')) {
      server.registerTool<any, any>(
        'ping_peer',
        {
          description: PING_PEER_TOOL_DESCRIPTION,
          title: 'Ping Peer Session',
          inputSchema: pingPeerInputSchema,
        },
        async (args: Record<string, unknown>) => {
          try {
            const client = await ensureHttpClient();
            const response = await client.callTool({ name: 'ping_peer', arguments: args });
            return response as any;
          } catch (error) {
            return {
              content: [
                { type: 'text' as const, text: `Failed to ping peer: ${error instanceof Error ? error.message : String(error)}` },
              ],
              isError: true,
            };
          }
        }
      );
    }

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

    if (toolNames.has('spawn_peer')) {
      server.registerTool<any, any>(
        'spawn_peer',
        {
          description: SPAWN_PEER_TOOL_DESCRIPTION,
          title: 'Spawn Peer Session',
          inputSchema: spawnPeerInputSchema,
        },
        async (args: Record<string, unknown>) => {
          try {
            const client = await ensureHttpClient();
            const response = await client.callTool({ name: 'spawn_peer', arguments: args });
            return response as any;
          } catch (error) {
            return {
              content: [
                { type: 'text' as const, text: `Failed to spawn peer: ${error instanceof Error ? error.message : String(error)}` },
              ],
              isError: true,
            };
          }
        }
      );
    }

    const inspectPeerInputSchema: z.ZodTypeAny = z.object({
      sessionIdPrefix: z.string().trim().min(1).describe(SESSION_ID_PREFIX_PARAM_DESCRIPTION),
      messageLimit: z.number().int().min(1).max(100).optional().describe(
        'Recent message page size (default 30, max 100). Text snippets only.'
      ),
    });

    if (toolNames.has('inspect_peer')) {
      server.registerTool<any, any>(
        'inspect_peer',
        {
          description: INSPECT_PEER_TOOL_DESCRIPTION,
          title: 'Inspect Peer Session',
          inputSchema: inspectPeerInputSchema,
        },
        async (args: Record<string, unknown>) => {
          try {
            const client = await ensureHttpClient();
            const response = await client.callTool({ name: 'inspect_peer', arguments: args });
            return response as any;
          } catch (error) {
            return {
              content: [
                { type: 'text' as const, text: `Failed to inspect peer: ${error instanceof Error ? error.message : String(error)}` },
              ],
              isError: true,
            };
          }
        }
      );
    }

    const listPeersInputSchema: z.ZodTypeAny = z.object({
      limit: z.number().int().min(1).max(100).optional().describe(
        'Max sessions to return (default 30, max 100). Newest updatedAt first.'
      ),
      includeInactive: z.boolean().optional().describe(LIST_PEERS_INCLUDE_INACTIVE_PARAM_DESCRIPTION),
    });

    if (toolNames.has('list_peers')) {
      server.registerTool<any, any>(
        'list_peers',
        {
          description: LIST_PEERS_TOOL_DESCRIPTION,
          title: 'List Peer Sessions',
          inputSchema: listPeersInputSchema,
        },
        async (args: Record<string, unknown>) => {
          try {
            const client = await ensureHttpClient();
            const response = await client.callTool({ name: 'list_peers', arguments: args });
            return response as any;
          } catch (error) {
            return {
              content: [
                { type: 'text' as const, text: `Failed to list peers: ${error instanceof Error ? error.message : String(error)}` },
              ],
              isError: true,
            };
          }
        }
      );
    }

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
      agent: AgentFlavorSchema.optional().describe('Agent flavor for the child. Defaults to this session\'s flavor.'),
      model: z.string().optional().describe('Model id for the child. Defaults to the agent default.'),
      effort: z.string().optional().describe('Reasoning effort for the child, when the flavor supports it.'),
      modelReasoningEffort: z.string().optional().describe('Model reasoning effort for the child (Codex family).'),
      permissionMode: PermissionModeSchema.optional().describe('Permission mode for the child.'),
      yolo: z.boolean().optional().describe('Run the child without permission prompts.'),
      sessionType: z.enum(['simple', 'worktree']).optional().describe('Create a plain session or a git worktree session.'),
    });

    if (toolNames.has('spawn_session')) {
      server.registerTool<any, any>(
        'spawn_session',
        {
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
        },
        async (args: Record<string, unknown>) => {
          try {
            const client = await ensureHttpClient();
            const response = await client.callTool({ name: 'spawn_session', arguments: args });
            return response as any;
          } catch (error) {
            return {
              content: [
                { type: 'text' as const, text: `Failed to spawn session: ${error instanceof Error ? error.message : String(error)}` },
              ],
              isError: true,
            };
          }
        }
      );
    }

    const skillLookupInputSchema: z.ZodTypeAny = z.object({
      name: z.string().trim().min(1).max(128).describe('Exact skill name shown by HAPI skill autocomplete'),
    });

    if (toolNames.has('skill_lookup')) {
      server.registerTool<any, any>(
        'skill_lookup',
        {
          description: 'Load a HAPI skill by exact name. When a user message starts with $name, call this tool with that name before acting.',
          title: 'Look Up Skill',
          inputSchema: skillLookupInputSchema,
        },
        async (args: Record<string, unknown>) => {
          try {
            const client = await ensureHttpClient();
            const response = await client.callTool({ name: 'skill_lookup', arguments: args });
            return response as any;
          } catch (error) {
            return {
              content: [
                { type: 'text' as const, text: `Failed to look up skill: ${error instanceof Error ? error.message : String(error)}` },
              ],
              isError: true,
            };
          }
        }
      );
    }

    // Start STDIO transport
    const stdio = new StdioServerTransport();
    await server.connect(stdio);
  } catch (err) {
    try {
      process.stderr.write(`[hapi-mcp] Fatal: ${err instanceof Error ? err.message : String(err)}\n`);
    } finally {
      process.exit(1);
    }
  }
}
