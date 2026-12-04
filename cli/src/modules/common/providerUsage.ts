import { execFile } from 'node:child_process'
import { homedir } from 'node:os'
import { join } from 'node:path'
import { existsSync } from 'node:fs'
import { getAgentLaunchCommand } from '@/agent/agentLaunchCommand'
import { logger } from '@/ui/logger'
import type {
    ListProviderUsageResponse,
    ProviderUsageWindow
} from '@hapi/protocol/apiTypes'

/**
 * Remaining quota windows of the provider an agent is actually wired to.
 *
 * Two very different sources, one shape:
 * - agy reports its own quota (`agy usage --json`), grouped per model family.
 * - claude / codex go through CC Switch: its database names the current
 *   provider (base URL + key), and OpenCode Zen answers `{base}/v1/usage`
 *   with rolling / weekly / monthly percentages.
 *
 * Everything here is best effort. A provider we cannot read returns a
 * `reason` instead of numbers so the client can hide the row.
 */

const CACHE_TTL_MS = 60_000
const AGY_TIMEOUT_MS = 20_000
const HTTP_TIMEOUT_MS = 10_000

export type ProviderUsageRequest = {
    flavor?: string
    /** Model the session runs, used to pick agy's quota group. */
    model?: string | null
}

type CacheEntry = {
    value: ListProviderUsageResponse
    at: number
}

const cache = new Map<string, CacheEntry>()

function cacheKey(request: ProviderUsageRequest): string {
    return `${request.flavor ?? ''}|${request.model ?? ''}`
}

function unavailable(flavor: string, reason: NonNullable<ListProviderUsageResponse['reason']>, error?: string): ListProviderUsageResponse {
    return { success: false, flavor, reason, error }
}

function toPercent(value: unknown): number | null {
    if (typeof value !== 'number' || !Number.isFinite(value)) return null
    return Math.max(0, Math.min(100, Math.round(value * 10) / 10))
}

function windowLabel(id: string): string {
    switch (id) {
        case '5h':
        case 'rolling':
            return '5 小时'
        case 'weekly':
            return '本周'
        case 'monthly':
            return '本月'
        default:
            return id
    }
}

// ---------------------------------------------------------------------------
// agy: `agy usage --json`
// ---------------------------------------------------------------------------

type AgyBucket = {
    id?: string
    window?: string
    remaining_fraction?: number
    reset_time?: string
}

type AgyGroup = {
    name?: string
    buckets?: AgyBucket[]
}

function pickAgyGroup(groups: AgyGroup[], model: string | null | undefined): AgyGroup | undefined {
    const wantsClaude = typeof model === 'string' && /^(claude|gpt)/i.test(model.trim())
    const preferred = groups.find((group) =>
        wantsClaude
            ? /claude|gpt/i.test(group.name ?? '')
            : /gemini/i.test(group.name ?? '')
    )
    return preferred ?? groups[0]
}

/** `Gemini Models` -> `Gemini`, `Claude and GPT models` -> `Claude/GPT`. */
function agyGroupPrefix(name: string | undefined): string {
    if (typeof name !== 'string') return ''
    if (/claude|gpt/i.test(name)) return 'Claude/GPT'
    if (/gemini/i.test(name)) return 'Gemini'
    return ''
}

function agyBucketsToWindows(buckets: AgyBucket[], prefix = ''): ProviderUsageWindow[] {
    const windows: ProviderUsageWindow[] = []
    for (const bucket of buckets) {
        // `id` is per-group (`gemini-weekly`); the window is what the app keys on.
        const window = bucket.window === '5h' ? '5h' : (bucket.window ?? bucket.id)
        if (!window) continue
        const id = prefix ? `${prefix.toLowerCase()}:${window}` : window
        if (windows.some((entry) => entry.id === id)) continue
        windows.push({
            id,
            label: prefix ? `${prefix} ${windowLabel(window)}` : windowLabel(window),
            remainingPercent: toPercent(
                typeof bucket.remaining_fraction === 'number' ? bucket.remaining_fraction * 100 : null
            ),
            resetsAt: typeof bucket.reset_time === 'string' ? bucket.reset_time : null
        })
    }
    return windows
}

export function parseAgyUsage(stdout: string, model: string | null | undefined): ProviderUsageWindow[] {
    const payload = JSON.parse(stdout) as {
        command?: { data?: { groups?: AgyGroup[] } }
    }
    const groups = payload.command?.data?.groups
    if (!Array.isArray(groups) || groups.length === 0) return []

    // Without a session model (usage dashboard) every family is shown, each
    // prefixed, so Gemini and Claude keep their separate 5-hour/weekly quotas.
    if (!model) {
        const all: ProviderUsageWindow[] = []
        for (const group of groups) {
            const buckets = Array.isArray(group.buckets) ? group.buckets : []
            all.push(...agyBucketsToWindows(buckets, agyGroupPrefix(group.name)))
        }
        return all.sort((a, b) => rank(a.id) - rank(b.id))
    }

    const group = pickAgyGroup(groups, model)
    const buckets = Array.isArray(group?.buckets) ? group!.buckets! : []
    // 5h first, then weekly, then anything else.
    return agyBucketsToWindows(buckets).sort((a, b) => rank(a.id) - rank(b.id))
}

function rank(id: string): number {
    const window = id.includes(':') ? id.slice(id.lastIndexOf(':') + 1) : id
    if (window === '5h' || window === 'rolling') return 0
    if (window === 'weekly') return 1
    if (window === 'monthly') return 2
    return 3
}

async function readAgyUsage(model: string | null | undefined): Promise<ListProviderUsageResponse> {
    const command = getAgentLaunchCommand('agy')
    const stdout = await new Promise<string>((resolve, reject) => {
        execFile(
            command,
            ['usage', '--json'],
            { timeout: AGY_TIMEOUT_MS, windowsHide: true, maxBuffer: 4 * 1024 * 1024 },
            (error, out) => {
                if (error) reject(error)
                else resolve(out)
            }
        )
    })
    const windows = parseAgyUsage(stdout, model)
    if (windows.length === 0) {
        return unavailable('agy', 'unavailable', 'agy usage returned no quota buckets')
    }
    return {
        success: true,
        flavor: 'agy',
        providerName: 'Antigravity',
        windows,
        fetchedAt: new Date().toISOString()
    }
}

// ---------------------------------------------------------------------------
// claude / codex: CC Switch's current provider
// ---------------------------------------------------------------------------

type CcSwitchProvider = {
    name: string
    appType: string
    baseUrl: string | null
    apiKey: string | null
}

type ProviderRow = {
    name?: string
    app_type?: string
    settings_config?: string
}

function ccSwitchDbPath(): string {
    return join(homedir(), '.cc-switch', 'cc-switch.db')
}

async function readCurrentProvider(appType: string): Promise<CcSwitchProvider | null> {
    const dbPath = ccSwitchDbPath()
    if (!existsSync(dbPath)) return null

    // Bun ships node:sqlite; a plain Node runtime without it must not crash the
    // session, so the import is dynamic and every failure degrades to `null`.
    const { DatabaseSync } = await import('node:sqlite')
    const db = new DatabaseSync(dbPath, { readOnly: true })
    try {
        const row = db
            .prepare('select name, app_type, settings_config from providers where app_type = ? and is_current = 1 limit 1')
            .get(appType) as ProviderRow | undefined
        if (!row?.settings_config) return null

        let config: Record<string, unknown> = {}
        try {
            config = JSON.parse(row.settings_config) as Record<string, unknown>
        } catch {
            return null
        }
        const env = (config.env ?? {}) as Record<string, unknown>
        const auth = (config.auth ?? {}) as Record<string, unknown>
        // Codex keeps its endpoint inside the TOML block, not in `env`.
        const configText = typeof config.config === 'string' ? config.config : ''
        const tomlBase = /base_url\s*=\s*"([^"]+)"/.exec(configText)?.[1]
        const baseUrl = firstString(env.ANTHROPIC_BASE_URL, env.OPENAI_BASE_URL, config.base_url, tomlBase)
        const apiKey = firstString(
            env.ANTHROPIC_API_KEY,
            env.OPENAI_API_KEY,
            auth.OPENAI_API_KEY,
            config.api_key
        )
        return {
            name: row.name ?? appType,
            appType: row.app_type ?? appType,
            baseUrl: baseUrl ?? null,
            apiKey: apiKey ?? null
        }
    } finally {
        db.close()
    }
}

function firstString(...values: unknown[]): string | undefined {
    for (const value of values) {
        if (typeof value === 'string' && value.trim().length > 0) return value.trim()
    }
    return undefined
}

type OpencodeUsagePayload = {
    usage?: Record<string, { percent?: number; resetsAt?: string } | undefined>
}

async function readOpencodeUsage(provider: CcSwitchProvider): Promise<ListProviderUsageResponse> {
    if (!provider.baseUrl || !provider.apiKey) {
        return unavailable(provider.appType, 'not-configured')
    }
    // Codex's TOML base already ends in `/v1`; the usage route adds it once.
    const root = provider.baseUrl.replace(/\/+$/, '').replace(/\/v1$/i, '')
    const url = `${root}/v1/usage`
    const response = await fetch(url, {
        method: 'GET',
        headers: {
            Authorization: `Bearer ${provider.apiKey}`,
            'User-Agent': 'hapi-provider-usage/1.0'
        },
        signal: AbortSignal.timeout(HTTP_TIMEOUT_MS)
    })
    if (response.status === 401 || response.status === 403) {
        return unavailable(provider.appType, 'auth-failed', `HTTP ${response.status}`)
    }
    if (!response.ok) {
        return unavailable(provider.appType, 'unavailable', `HTTP ${response.status}`)
    }

    const payload = await response.json() as OpencodeUsagePayload
    const usage = payload.usage ?? {}
    const windows: ProviderUsageWindow[] = []
    for (const id of ['rolling', 'weekly', 'monthly']) {
        const entry = usage[id]
        if (!entry) continue
        // OpenCode reports the used share; the app shows what is left.
        const remaining = typeof entry.percent === 'number' ? 100 - entry.percent : null
        windows.push({
            id,
            label: windowLabel(id),
            remainingPercent: toPercent(remaining),
            resetsAt: typeof entry.resetsAt === 'string' ? entry.resetsAt : null
        })
    }
    if (windows.length === 0) {
        return unavailable(provider.appType, 'unavailable', 'usage payload had no windows')
    }
    return {
        success: true,
        flavor: provider.appType,
        providerName: provider.name,
        windows,
        fetchedAt: new Date().toISOString()
    }
}

async function readCcSwitchUsage(flavor: string): Promise<ListProviderUsageResponse> {
    const provider = await readCurrentProvider(flavor)
    if (!provider) return unavailable(flavor, 'not-configured')
    if (!provider.baseUrl) return unavailable(flavor, 'not-configured')

    // OpenCode Zen (and its Go plan) is the one third-party base we can read.
    if (/opencode\.ai/i.test(provider.baseUrl)) {
        return await readOpencodeUsage(provider)
    }
    return unavailable(flavor, 'unsupported-provider', provider.baseUrl)
}

// ---------------------------------------------------------------------------

export async function listProviderUsage(request: ProviderUsageRequest): Promise<ListProviderUsageResponse> {
    const flavor = request.flavor?.trim().toLowerCase() ?? ''
    if (!flavor) return unavailable('', 'not-configured')

    const key = cacheKey({ flavor, model: request.model })
    const cached = cache.get(key)
    if (cached && Date.now() - cached.at < CACHE_TTL_MS) {
        return cached.value
    }

    let value: ListProviderUsageResponse
    try {
        if (flavor === 'agy') {
            value = await readAgyUsage(request.model ?? null)
        } else if (flavor === 'claude' || flavor === 'codex') {
            value = await readCcSwitchUsage(flavor)
        } else {
            value = unavailable(flavor, 'unsupported-provider')
        }
    } catch (error) {
        logger.debug('[provider-usage] collect failed', error)
        value = unavailable(flavor, 'unavailable', error instanceof Error ? error.message : String(error))
    }

    cache.set(key, { value, at: Date.now() })
    return value
}

export function resetProviderUsageCache(): void {
    cache.clear()
}
