import { buildSessionCitationSteerInstruction, SESSION_CITATION_DISABLED_STEER } from '@hapi/protocol/sessionCitation';
import type { HapiMcpToolName } from '@/claude/utils/startHappyServer';
import { DISPLAY_IMAGE_PROMPT_AGY, DISPLAY_MEDIA_PROMPT_AGY, DISPLAY_VIDEO_PROMPT_AGY } from '@/modules/common/displayImagePrompt';
import { isPeerToolsDisabled } from '@/modules/common/peerTools';
import { withRichBlockInstruction } from '@/modules/common/richBlockInstruction';
import { SKILL_LOOKUP_INSTRUCTION } from '@/modules/common/skillLookupInstruction';
import { withSessionJobInstruction } from '@/modules/common/sessionJobInstruction';
import { withSessionSummaryInstruction } from '@/modules/common/sessionSummaryInstruction';

/**
 * Self-session HAPI MCP tools safe to expose on Antigravity runtimes that can
 * invoke ACP-supplied MCP tools in default mode without requesting permission.
 * Includes `render_block` and `render_ui` (pure text validation with no
 * filesystem access) while excluding cross-session peer tools (`list_peers`, `ping_peer`,
 * `inspect_peer`, `spawn_peer`), metadata/external-ref mutations (`link_pr`),
 * and arbitrary local media readers (`display_*`).
 */
export const AGY_SAFE_HAPI_MCP_TOOLS: readonly HapiMcpToolName[] = [
    'change_title',
    'session_job',
    'skill_lookup',
    'render_block',
    'render_ui'
] as const;

/**
 * Tools exposed when agy acts as an orchestrator (project lead): the safe set
 * plus `display_*`/`send_file` media tools and peer discovery/messaging and
 * child-session spawning. `display_*`, `send_file` and spawn tools are excluded
 * from auto-approval so they still go through HAPI's permission surface;
 * ping/inspect/list/render_block are auto-approved so the lead loop does not
 * stall on every message.
 */
export const AGY_LEAD_HAPI_MCP_TOOLS: readonly HapiMcpToolName[] = [
    ...AGY_SAFE_HAPI_MCP_TOOLS,
    'display_image',
    'display_video',
    'display_media',
    'send_file',
    'list_peers',
    'inspect_peer',
    'ping_peer',
    'spawn_peer',
    'spawn_session'
] as const;

const SESSION_CITATION_UNEXPOSED_STEER =
    'When the user cites another HAPI session as [title](/sessions/<id>), ' +
    'Copy-reference prose See session "…" (/sessions/<id>) for context, ' +
    'or a bare /sessions/<id>, extract that <id>. ' +
    '/sessions/<id> is a HAPI hub path, not a local filesystem path - do not Grep, Glob, or Read it as a file. ' +
    'Peer session MCP tools are not exposed in this Antigravity session; ' +
    'ask the user to paste the relevant context from that session instead.';

/**
 * Builds durable HAPI session guidance injected via Antigravity ACP's
 * `_meta.antigravity.systemPrompt.append` channel rather than prepending to
 * user messages, keeping guidance strictly scoped to `enabledTools`.
 */
export function getAgySystemPromptAppend(
    enabledTools: readonly HapiMcpToolName[] = AGY_SAFE_HAPI_MCP_TOOLS,
    env: NodeJS.ProcessEnv = process.env
): string {
    const toolSet = new Set<HapiMcpToolName>(enabledTools);
    const lines: string[] = ['## HAPI Session Tools'];

    if (toolSet.has('change_title')) {
        lines.push(
            'For a new chat, call the "change_title" tool (on the "hapi" MCP server) once after the user\'s initial request is clear to set a concise task title. Do not rename for routine progress or substeps.'
        );
    }

    if (isPeerToolsDisabled(env)) {
        lines.push(SESSION_CITATION_DISABLED_STEER);
    } else if (toolSet.has('inspect_peer')) {
        // Prompt refactor (#8ae7729): citation steer is a short pointer; peer
        // contact rules live on the MCP tool descriptions.
        lines.push(buildSessionCitationSteerInstruction({
            inspectTool: 'inspect_peer',
            pingTool: 'ping_peer',
        }));
    } else {
        lines.push(SESSION_CITATION_UNEXPOSED_STEER);
    }

    if (toolSet.has('skill_lookup')) {
        lines.push(SKILL_LOOKUP_INSTRUCTION);
    }

    if (toolSet.has('display_image')) {
        lines.push(DISPLAY_IMAGE_PROMPT_AGY);
    }
    if (toolSet.has('display_video')) {
        lines.push(DISPLAY_VIDEO_PROMPT_AGY);
    }
    if (toolSet.has('display_media')) {
        lines.push(DISPLAY_MEDIA_PROMPT_AGY);
    }

    const base = lines.join('\n');
    const withJob = toolSet.has('session_job') ? withSessionJobInstruction(base) : base;
    const withRichBlocks = withRichBlockInstruction(withJob, env);
    return withSessionSummaryInstruction(withRichBlocks, env);
}
