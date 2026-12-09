import {
    AgentFlavorSchema,
    MACHINE_CAPABILITIES,
    SpawnChildSessionRequestSchema,
    getAllowAllPermissionModeForFlavor,
    getPermissionModesForFlavor,
    isPermissionModeAllowedForFlavor,
    translatePermissionModeForFlavor,
    type AgentFlavor,
    type PermissionMode
} from '@hapi/protocol'
import { Hono } from 'hono'
import { getSettingsFile, readSettings } from '../../config/settings'
import type { SyncEngine } from '../../sync/syncEngine'
import type { WebAppEnv } from '../middleware/auth'
import { requireMachine, requireSessionFromParam, requireSyncEngine } from './guards'

/**
 * Session-spawned-session orchestration (2026-11-05).
 *
 * `POST /api/sessions/:id/spawn-child` lets a running session (via MCP
 * `spawn_session`) create another session on the same machine. The parent id
 * and the machine both come from the URL session, never from the caller:
 * a session may only spawn children of itself, on its own machine.
 *
 * The child's `metadata.parentSessionId` is written on the preallocated stub;
 * adoption preserves it, and the hub notifies the parent when the child ends a
 * turn, waits for approval, or exits (see sync/orchestration.ts).
 */
export function createOrchestrationRoutes(
    getSyncEngine: () => SyncEngine | null,
    dataDir: string
): Hono<WebAppEnv> {
    const app = new Hono<WebAppEnv>()

    /**
     * Hub policy for child permission modes. `allow` (default) runs the child
     * in its flavor's allow-all mode; `inherit` copies the parent's mode. A
     * corrupt settings file fails safe to `inherit` rather than granting
     * allow-all by accident.
     */
    async function resolvePermissionPolicy(): Promise<'allow' | 'inherit'> {
        const settings = await readSettings(getSettingsFile(dataDir))
        if (!settings) return 'inherit'
        return settings.orchestrationPermissionMode === 'inherit' ? 'inherit' : 'allow'
    }

    app.post('/sessions/:id/spawn-child', async (c) => {
        const engine = requireSyncEngine(c, getSyncEngine)
        if (engine instanceof Response) {
            return engine
        }

        const sessionResult = requireSessionFromParam(c, engine)
        if (sessionResult instanceof Response) {
            return sessionResult
        }
        const { sessionId: parentSessionId, session } = sessionResult

        const machineId = session.metadata?.machineId
        if (!machineId) {
            return c.json({ error: 'Parent session has no machine; cannot spawn a child' }, 409)
        }
        const machine = requireMachine(c, engine, machineId)
        if (machine instanceof Response) {
            return machine
        }
        if (!machine.metadata?.capabilities?.includes(MACHINE_CAPABILITIES.AgentAvailability)) {
            return c.json({
                type: 'error' as const,
                message: 'This runner must be upgraded before creating sessions',
                code: 'runner_upgrade_required' as const
            })
        }

        const body = await c.req.json().catch(() => null)
        const parsed = SpawnChildSessionRequestSchema.safeParse(body)
        if (!parsed.success) {
            return c.json({ error: 'Invalid body', issues: parsed.error.flatten() }, 400)
        }
        if (
            (parsed.data.agent === 'agy' || parsed.data.agent === 'dsh')
            && parsed.data.startingMode
            && parsed.data.startingMode !== 'remote'
        ) {
            return c.json({ error: `${parsed.data.agent.toUpperCase()} only supports remote mode` }, 400)
        }

        // Default to the parent's flavor so a supervisor spawns siblings of itself.
        const parentFlavor = AgentFlavorSchema.safeParse(session.metadata?.flavor)
        const agent: AgentFlavor = parsed.data.agent ?? (parentFlavor.success ? parentFlavor.data : 'claude')

        // Shared workspace: children inherit the parent's directory unless the
        // supervisor deliberately fans out to another project.
        const directory = parsed.data.directory ?? session.metadata?.path
        if (!directory) {
            return c.json({ error: 'Parent session has no workspace path; pass directory explicitly' }, 409)
        }

        // Permission policy: explicit spawn argument wins, then the hub policy.
        // `allow` (default) = flavor's allow-all mode; `inherit` = the parent's
        // current mode, translated to the child flavor's native name when the
        // parent is another flavor (2026-12-09: Claude bypassPermissions →
        // agy always-proceed; before this, the child fell back to "ask").
        const policy = await resolvePermissionPolicy()
        let permissionMode: PermissionMode | undefined = parsed.data.permissionMode
        if (permissionMode && !isPermissionModeAllowedForFlavor(permissionMode, agent)) {
            // `yolo` is the hub-level name for "run without prompts"; Claude and
            // Grok call it bypassPermissions, agy calls it always-proceed. Passing
            // an unknown name straight to the agent CLI kills it at startup.
            const requested = permissionMode
            const allowAll = requested === 'yolo' || requested === 'bypassPermissions' || requested === 'always-proceed'
            permissionMode = allowAll ? getAllowAllPermissionModeForFlavor(agent) : undefined
            if (!permissionMode) {
                return c.json({
                    error: `Permission mode "${requested}" is not supported for ${agent}`,
                    allowed: getPermissionModesForFlavor(agent)
                }, 400)
            }
        }
        if (!permissionMode) {
            if (policy === 'allow') {
                permissionMode = getAllowAllPermissionModeForFlavor(agent)
            } else if (session.permissionMode) {
                permissionMode = translatePermissionModeForFlavor(session.permissionMode, agent)
            }
        }

        const result = await engine.spawnSession(
            machineId,
            directory,
            agent,
            parsed.data.model,
            parsed.data.modelReasoningEffort,
            parsed.data.yolo,
            parsed.data.sessionType,
            parsed.data.worktreeName,
            undefined, // resumeSessionId
            parsed.data.effort,
            permissionMode,
            parsed.data.serviceTier,
            undefined,
            parsed.data.collaborationMode,
            parsed.data.copilotAgentMode,
            parsed.data.startingMode,
            c.get('namespace'),
            { parentSessionId, label: parsed.data.label }
        )
        return c.json(result)
    })

    return app
}
