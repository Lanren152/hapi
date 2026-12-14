import type { PermissionMode } from '@hapi/protocol'
import type { PreferredLaunchSettings } from '@/components/NewSession/preferences'

/**
 * Per-agent defaults for the new-session form (aligned with Android
 * NewSessionDefaults). Stored in localStorage; an explicit entry here wins over
 * the last-used per-machine launch settings and hub peer defaults.
 */
export type NewSessionDefaults = {
    /** 'auto' or a Claude preset id. */
    model: string
    /** Claude launch effort; 'auto' = do not send. */
    effort: string
    /** Codex reasoning effort; 'default' = do not send. */
    reasoningEffort: string
    /** Native permission mode for flavors with the native select. */
    permissionMode: PermissionMode
    /** YOLO toggle for flavors that still use it. */
    yolo: boolean
}

export const DEFAULT_NEW_SESSION_DEFAULTS: NewSessionDefaults = {
    model: 'auto',
    effort: 'auto',
    reasoningEffort: 'default',
    permissionMode: 'default',
    yolo: false
}

export const NEW_SESSION_DEFAULTS_STORAGE_KEY = 'hapi:newSession:defaults:v1'

export type NewSessionDefaultsMap = Record<string, Partial<NewSessionDefaults>>

function normalizeDefaults(raw: Partial<NewSessionDefaults> | undefined): NewSessionDefaults {
    return {
        model: typeof raw?.model === 'string' && raw.model ? raw.model : DEFAULT_NEW_SESSION_DEFAULTS.model,
        effort: typeof raw?.effort === 'string' && raw.effort ? raw.effort : DEFAULT_NEW_SESSION_DEFAULTS.effort,
        reasoningEffort: typeof raw?.reasoningEffort === 'string' && raw.reasoningEffort
            ? raw.reasoningEffort
            : DEFAULT_NEW_SESSION_DEFAULTS.reasoningEffort,
        permissionMode: typeof raw?.permissionMode === 'string'
            ? raw.permissionMode as PermissionMode
            : DEFAULT_NEW_SESSION_DEFAULTS.permissionMode,
        yolo: raw?.yolo === true
    }
}

export function loadNewSessionDefaultsMap(): NewSessionDefaultsMap {
    try {
        const raw = localStorage.getItem(NEW_SESSION_DEFAULTS_STORAGE_KEY)
        if (!raw) return {}
        const parsed = JSON.parse(raw) as unknown
        if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) return {}
        const out: NewSessionDefaultsMap = {}
        for (const [agent, value] of Object.entries(parsed as Record<string, unknown>)) {
            if (value && typeof value === 'object' && !Array.isArray(value)) {
                out[agent] = value as Partial<NewSessionDefaults>
            }
        }
        return out
    } catch {
        return {}
    }
}

export function loadNewSessionDefaults(agent: string): NewSessionDefaults | null {
    const entry = loadNewSessionDefaultsMap()[agent]
    return entry ? normalizeDefaults(entry) : null
}

export function saveNewSessionDefaultsMap(map: NewSessionDefaultsMap): void {
    try {
        localStorage.setItem(NEW_SESSION_DEFAULTS_STORAGE_KEY, JSON.stringify(map))
    } catch {
        // Ignore storage errors
    }
}

export function updateNewSessionDefaults(
    agent: string,
    transform: (current: NewSessionDefaults) => Partial<NewSessionDefaults>
): NewSessionDefaults {
    const map = loadNewSessionDefaultsMap()
    const current = normalizeDefaults(map[agent])
    const next = normalizeDefaults({ ...current, ...transform(current) })
    saveNewSessionDefaultsMap({ ...map, [agent]: next })
    return next
}

export function resetNewSessionDefaults(agent: string): void {
    const map = loadNewSessionDefaultsMap()
    if (!(agent in map)) return
    const next = { ...map }
    delete next[agent]
    saveNewSessionDefaultsMap(next)
}

export function newSessionDefaultsToPreferred(defaults: NewSessionDefaults | null): PreferredLaunchSettings | null {
    if (!defaults) return null
    return {
        model: defaults.model,
        cursorSelectedBase: 'auto',
        effort: defaults.effort,
        modelReasoningEffort: defaults.reasoningEffort,
        ...(defaults.permissionMode ? { permissionMode: defaults.permissionMode } : {})
    }
}
