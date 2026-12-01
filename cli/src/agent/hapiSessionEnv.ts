import { configuration } from '@/configuration';
import { HAPI_DISPATCHER_MODE_ENV, HAPI_PARENT_SESSION_ID_ENV } from '@hapi/protocol';

/**
 * Canonical env var name exported into the wrapped agent / CLI child process so
 * it can self-target its own hub session (REST, shell helpers) without listing
 * `/api/sessions`. See tiann/hapi#1119.
 */
export const HAPI_SESSION_ID_ENV = 'HAPI_SESSION_ID';

/** `0` disables hapi-block prompt/tool for this session; absent or `1` keeps it on. */
export const HAPI_RICH_BLOCKS_ENV = 'HAPI_RICH_BLOCKS';

/**
 * Publish the hub session id into `process.env` so every downstream agent spawn
 * inherits it. HAPI runs one hub session per CLI process (the runner forks a
 * fresh `hapi` child per session, and local invocations are 1:1), and every
 * flavor's agent spawn derives its child env from `process.env` — so setting it
 * here covers claude / codex / copilot / cursor / gemini / opencode / kimi / grok / pi at
 * once, including future flavors, without touching each launcher.
 *
 * Prefer the MCP `display_image` tool for inline media when it is available;
 * `HAPI_SESSION_ID` is the deterministic fallback for hub REST and shell tooling.
 * To discover / read / message another session, prefer MCP `list_peers` /
 * `inspect_peer` / `ping_peer` (or `hapi ping-peer --list` / `inspect-peer` /
 * `ping-peer`). To spawn a new peer with work, prefer MCP `spawn_peer` or
 * `hapi spawn-peer` - do not reinvent JWT+curl or stuff `message` into machine spawn.
 *
 * For lazy Codex sessions the id must only be exported after the hub row is
 * materialized — exporting the provisional id early makes GET /api/sessions/:id
 * fail until materialize completes.
 */
export type HapiSessionEnvOptions = {
    /**
     * Direct parent session id when this session was spawned by another
     * session (orchestration). Undefined leaves the variable untouched;
     * an explicit empty value clears it.
     */
    parentSessionId?: string | null
    /**
     * Dispatch-mode flag for a root session. Undefined leaves the variable
     * untouched; false clears it.
     */
    dispatcherMode?: boolean
    /** When false, export HAPI_RICH_BLOCKS=0 for the session process. */
    richBlocks?: boolean
}

export function exportHapiSessionEnv(sessionId: string, options: HapiSessionEnvOptions = {}): void {
    if (!sessionId) {
        return;
    }
    process.env[HAPI_SESSION_ID_ENV] = sessionId;
    if (options.parentSessionId !== undefined) {
        const parent = options.parentSessionId?.trim();
        if (parent) {
            process.env[HAPI_PARENT_SESSION_ID_ENV] = parent;
        } else {
            delete process.env[HAPI_PARENT_SESSION_ID_ENV];
        }
    }
    if (options.dispatcherMode !== undefined) {
        if (options.dispatcherMode) {
            process.env[HAPI_DISPATCHER_MODE_ENV] = '1';
        } else {
            delete process.env[HAPI_DISPATCHER_MODE_ENV];
        }
    }
    if (options.richBlocks !== undefined) {
        process.env[HAPI_RICH_BLOCKS_ENV] = options.richBlocks ? '1' : '0';
    }
}

/**
 * Mirror an explicit hub URL into `process.env` so child shells that spawn a
 * fresh `hapi` hit the same non-default hub the session CLI resolved from env
 * or settings. Never export the implicit localhost default (breaks hub
 * auto-start — #1372) and never mirror `CLI_API_TOKEN` into the agent
 * environment (settings/prompt-backed secrets must stay out of wrapped agents;
 * a fresh `hapi` re-reads settings, and env-backed tokens already inherit).
 *
 * Prefer MCP `list_peers` when available - it uses in-process credentials.
 * See tiann/hapi#1371.
 */
export type ExportHapiHubAuthEnvOptions = {
    /** When true, mirror `configuration.apiUrl` into `HAPI_API_URL`. */
    exportApiUrl?: boolean
}

export function exportHapiHubAuthEnv(options: ExportHapiHubAuthEnvOptions = {}): void {
    if (!options.exportApiUrl) {
        return;
    }
    const apiUrl = configuration.apiUrl?.trim();
    if (apiUrl) {
        process.env.HAPI_API_URL = apiUrl;
    }
}
