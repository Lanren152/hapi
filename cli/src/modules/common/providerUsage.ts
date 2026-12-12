import { execFile } from 'node:child_process'
import { createHash } from 'node:crypto'
import { homedir } from 'node:os'
import { join } from 'node:path'
import { existsSync } from 'node:fs'
import { readFile } from 'node:fs/promises'
import { getAgentLaunchCommand } from '@/agent/agentLaunchCommand'
import { logger } from '@/ui/logger'
import type {
    ListProviderUsageResponse,
    ProviderUsageEntry,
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
    /** Manual refresh: ignore the 60s cache and re-read the live config. */
    force?: boolean
    /**
     * Usage dashboard: return every plan in the same provider family
     * (`entries`), not just the one CC Switch is routing to. The session
     * badge leaves this off and gets the active provider only.
     */
    all?: boolean
}

type CacheEntry = {
    value: ListProviderUsageResponse
    at: number
}

const cache = new Map<string, CacheEntry>()

function cacheKey(request: ProviderUsageRequest): string {
    return `${request.flavor ?? ''}|${request.model ?? ''}|${request.all === true ? 'all' : 'one'}`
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

export type CcSwitchProvider = {
    id: string
    name: string
    appType: string
    baseUrl: string | null
    apiKey: string | null
    isCurrent: boolean
    inFailoverQueue: boolean
    /** `usage_script` and friends — how CC Switch itself reads this provider. */
    meta: Record<string, unknown>
}

type ProviderRow = {
    id?: string
    name?: string
    app_type?: string
    settings_config?: string
    meta?: string
    is_current?: number
    in_failover_queue?: number
}

function ccSwitchDbPath(): string {
    return join(homedir(), '.cc-switch', 'cc-switch.db')
}

function parseProviderRow(row: ProviderRow, appType: string): CcSwitchProvider | null {
    if (!row.id || !row.settings_config) return null

    let config: Record<string, unknown> = {}
    try {
        config = JSON.parse(row.settings_config) as Record<string, unknown>
    } catch {
        return null
    }
    let meta: Record<string, unknown> = {}
    if (typeof row.meta === 'string' && row.meta.trim()) {
        try {
            const parsed = JSON.parse(row.meta) as unknown
            if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
                meta = parsed as Record<string, unknown>
            }
        } catch {
            meta = {}
        }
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
        id: row.id,
        name: row.name ?? appType,
        appType: row.app_type ?? appType,
        baseUrl: baseUrl ?? null,
        apiKey: apiKey ?? null,
        isCurrent: row.is_current === 1,
        inFailoverQueue: row.in_failover_queue === 1,
        meta
    }
}

/**
 * CC Switch's configured candidates for one app type plus the provider that
 * actually served the latest successful request. `is_current` is only the
 * configured primary: when the proxy fails over, the primary stays put, so
 * using it as "in use" shows an exhausted plan while another one is serving.
 */
async function readCcSwitchState(appType: string): Promise<{ providers: CcSwitchProvider[]; activeId: string | null }> {
    const dbPath = ccSwitchDbPath()
    if (!existsSync(dbPath)) return { providers: [], activeId: null }

    // Bun ships node:sqlite; a plain Node runtime without it must not crash the
    // session, so the import is dynamic and every failure degrades to `null`.
    const { DatabaseSync } = await import('node:sqlite')
    const db = new DatabaseSync(dbPath, { readOnly: true })
    try {
        const rows = db
            .prepare(`select id, name, app_type, settings_config, meta, is_current, in_failover_queue
                      from providers
                      where app_type = ? and (is_current = 1 or in_failover_queue = 1)
                      order by is_current desc, coalesce(sort_index, 9999), name`)
            .all(appType) as ProviderRow[]
        const providers = rows
            .map((row) => parseProviderRow(row, appType))
            .filter((provider): provider is CcSwitchProvider => provider !== null)

        let activeId: string | null = null
        try {
            const last = db
                .prepare(`select provider_id from proxy_request_logs
                          where app_type = ? and status_code between 200 and 299
                          order by created_at desc limit 1`)
                .get(appType) as { provider_id?: string } | undefined
            activeId = last?.provider_id ?? null
        } catch {
            activeId = null
        }
        if (!activeId) {
            try {
                const healthy = db
                    .prepare(`select provider_id from provider_health
                              where app_type = ? and is_healthy = 1
                              order by last_success_at desc limit 1`)
                    .get(appType) as { provider_id?: string } | undefined
                activeId = healthy?.provider_id ?? null
            } catch {
                activeId = null
            }
        }
        return { providers, activeId }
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

// ---------------------------------------------------------------------------
// Official subscriptions: the CLI's own OAuth login
// ---------------------------------------------------------------------------

function asRecord(value: unknown): Record<string, unknown> | null {
    return value !== null && typeof value === 'object' && !Array.isArray(value)
        ? value as Record<string, unknown>
        : null
}

function asNumber(value: unknown): number | null {
    return typeof value === 'number' && Number.isFinite(value) ? value : null
}

async function readJsonFile(path: string): Promise<Record<string, unknown> | null> {
    try {
        const text = await readFile(path, 'utf8')
        const parsed = JSON.parse(text) as unknown
        return asRecord(parsed)
    } catch {
        return null
    }
}

async function fetchJson(
    url: string,
    headers: Record<string, string>,
    timeoutMs = HTTP_TIMEOUT_MS
): Promise<{ ok: boolean; status: number; json: unknown }> {
    const response = await fetch(url, {
        method: 'GET',
        headers: { 'User-Agent': 'hapi-provider-usage/1.0', ...headers },
        signal: AbortSignal.timeout(timeoutMs)
    })
    let json: unknown = null
    try {
        json = await response.json()
    } catch {
        json = null
    }
    return { ok: response.ok, status: response.status, json }
}

/** Claude subscription windows: usage API reports percent *used*. */
const CLAUDE_WINDOWS: Array<[string, string, string]> = [
    ['five_hour', '5h', '5 小时'],
    ['seven_day', 'weekly', '本周'],
    ['seven_day_opus', 'weekly-opus', '本周 Opus'],
    ['seven_day_sonnet', 'weekly-sonnet', '本周 Sonnet']
]

async function readClaudeOfficial(): Promise<ListProviderUsageResponse> {
    const dir = process.env.CLAUDE_CONFIG_DIR?.trim() || join(homedir(), '.claude')
    const creds = await readJsonFile(join(dir, '.credentials.json'))
    const oauth = asRecord(creds?.claudeAiOauth)
    const token = typeof oauth?.accessToken === 'string' ? oauth.accessToken : null
    if (!token) return unavailable('claude', 'not-configured', 'Claude CLI is not signed in')

    const result = await fetchJson('https://api.anthropic.com/api/oauth/usage', {
        Authorization: `Bearer ${token}`,
        'anthropic-beta': 'oauth-2025-04-20'
    })
    if (result.status === 401 || result.status === 403) {
        return unavailable('claude', 'auth-failed', `HTTP ${result.status}`)
    }
    if (!result.ok) return unavailable('claude', 'unavailable', `HTTP ${result.status}`)

    const payload = asRecord(result.json) ?? {}
    const windows: ProviderUsageWindow[] = []
    for (const [key, id, label] of CLAUDE_WINDOWS) {
        const entry = asRecord(payload[key])
        const used = asNumber(entry?.utilization)
        if (used === null) continue
        windows.push({
            id,
            label,
            remainingPercent: toPercent(100 - used),
            resetsAt: typeof entry?.resets_at === 'string' ? entry.resets_at : null
        })
    }
    if (windows.length === 0) return unavailable('claude', 'unavailable', 'usage payload had no windows')
    return {
        success: true,
        flavor: 'claude',
        providerName: 'Claude 订阅',
        windows,
        fetchedAt: new Date().toISOString()
    }
}

/** ChatGPT/Codex subscription: `wham/usage` reports used_percent + window seconds. */
async function readCodexOfficial(): Promise<ListProviderUsageResponse> {
    const dir = process.env.CODEX_HOME?.trim() || join(homedir(), '.codex')
    const auth = await readJsonFile(join(dir, 'auth.json'))
    const tokens = asRecord(auth?.tokens)
    const token = typeof tokens?.access_token === 'string' ? tokens.access_token : null
    const accountId = typeof tokens?.account_id === 'string' ? tokens.account_id : null
    if (!token) return unavailable('codex', 'not-configured', 'Codex CLI is not signed in')

    const result = await fetchJson('https://chatgpt.com/backend-api/wham/usage', {
        Authorization: `Bearer ${token}`,
        ...(accountId ? { 'ChatGPT-Account-Id': accountId } : {}),
        'User-Agent': 'codex-cli'
    })
    if (result.status === 401 || result.status === 403) {
        return unavailable('codex', 'auth-failed', `HTTP ${result.status}`)
    }
    if (!result.ok) return unavailable('codex', 'unavailable', `HTTP ${result.status}`)

    const payload = asRecord(result.json) ?? {}
    const rateLimit = asRecord(payload.rate_limit) ?? asRecord(payload.rateLimit) ?? {}
    const windows: ProviderUsageWindow[] = []
    for (const key of ['primary_window', 'secondary_window', 'primary', 'secondary']) {
        const entry = asRecord(rateLimit[key])
        if (!entry) continue
        const used = asNumber(entry.used_percent)
        if (used === null) continue
        const seconds = asNumber(entry.limit_window_seconds)
        const id = seconds !== null && seconds >= 6 * 24 * 3600 ? 'weekly' : '5h'
        if (windows.some((window) => window.id === id)) continue
        windows.push({
            id,
            label: windowLabel(id),
            remainingPercent: toPercent(100 - used),
            resetsAt: typeof entry.reset_at === 'string'
                ? entry.reset_at
                : typeof entry.resets_at === 'string' ? entry.resets_at : null
        })
    }
    if (windows.length === 0) return unavailable('codex', 'unavailable', 'usage payload had no windows')
    return {
        success: true,
        flavor: 'codex',
        providerName: 'ChatGPT 订阅',
        windows,
        fetchedAt: new Date().toISOString()
    }
}

// ---------------------------------------------------------------------------
// Third-party coding plans (CC Switch's built-in `token_plan` adapters)
// ---------------------------------------------------------------------------

function rootOf(baseUrl: string): string {
    return baseUrl.trim().replace(/\/+$/, '').replace(/\/v1$/i, '')
}

function money(amount: number, unit: string | undefined): string {
    const currency = (unit ?? '').trim().toUpperCase()
    if (currency === 'CNY' || currency === 'RMB' || unit === '¥') return `¥${amount.toFixed(2)}`
    if (currency === 'USD' || unit === '$' || !currency) return `$${amount.toFixed(2)}`
    return `${amount.toFixed(2)} ${unit}`
}

type GenericLimitsPayload = Record<string, unknown>

/** Pull `{label, remainingPercent, resetsAt}` out of the shapes CC Switch parses. */
function windowsFromLimits(payload: GenericLimitsPayload): ProviderUsageWindow[] {
    const windows: ProviderUsageWindow[] = []
    const limits = Array.isArray(payload.limits) ? payload.limits : []
    for (const raw of limits) {
        const limit = asRecord(raw)
        if (!limit) continue
        const type = typeof limit.type === 'string' ? limit.type : ''
        const detail = asRecord(limit.detail) ?? limit
        const used = asNumber(detail.usage_percentage) ?? asNumber(detail.used_ratio) ?? null
        let percent: number | null = null
        if (used !== null) percent = used <= 1 ? 100 - used * 100 : 100 - used
        const reset = limit.resets_at ?? limit.resetTime ?? detail.resetTime
        const id = /five|5h|hour/i.test(type) ? '5h' : /week|7d|day/i.test(type) ? 'weekly' : type
        if (!id) continue
        windows.push({
            id,
            label: windowLabel(id),
            remainingPercent: toPercent(percent),
            resetsAt: typeof reset === 'string' ? reset : null
        })
    }

    const usage = asRecord(payload.usage)
    const entries = Array.isArray(usage?.usages) ? usage!.usages as unknown[] : []
    for (const raw of entries) {
        const entry = asRecord(raw)
        if (!entry) continue
        const pairs: Array<[string, string]> = [
            ['limit_5h', '5h'],
            ['limit_7d', 'weekly'],
            ['limit_month_total', 'monthly']
        ]
        for (const [key, id] of pairs) {
            if (windows.some((window) => window.id === id)) continue
            const limit = asNumber(entry[key])
            const remaining = asNumber(entry[`remaining_${key}`])
            const ratio = asNumber(entry.used_ratio)
            let percent: number | null = null
            if (remaining !== null && limit !== null && limit > 0) percent = remaining / limit * 100
            else if (ratio !== null) percent = ratio <= 1 ? 100 - ratio * 100 : 100 - ratio
            if (percent === null) continue
            windows.push({
                id,
                label: windowLabel(id),
                remainingPercent: toPercent(percent),
                resetsAt: typeof entry.reset_time === 'string' ? entry.reset_time : null
            })
        }
    }
    return windows
}

async function readZhipu(provider: CcSwitchProvider): Promise<ListProviderUsageResponse> {
    if (!provider.apiKey) return unavailable(provider.appType, 'not-configured')
    const root = provider.baseUrl ? rootOf(provider.baseUrl) : 'https://open.bigmodel.cn'
    const url = `${root}/api/monitor/usage/quota/limit`
    const teamOrg = firstString(provider.meta.teamOrganizationId)
    const teamProject = firstString(provider.meta.teamProjectId)
    const result = await fetchJson(url, {
        Authorization: `Bearer ${provider.apiKey}`,
        ...(teamOrg ? { 'bigmodel-organization': teamOrg } : {}),
        ...(teamProject ? { 'bigmodel-project': teamProject } : {})
    })
    if (result.status === 401 || result.status === 403) {
        return unavailable(provider.appType, 'auth-failed', `HTTP ${result.status}`)
    }
    if (!result.ok) return unavailable(provider.appType, 'unavailable', `HTTP ${result.status}`)
    const data = asRecord(asRecord(result.json)?.data)
    if (!data) return unavailable(provider.appType, 'unavailable', 'missing data')
    const windows = windowsFromLimits(data)
    if (windows.length === 0) return unavailable(provider.appType, 'unavailable', 'no quota windows')
    return {
        success: true,
        flavor: provider.appType,
        providerName: provider.name,
        windows,
        fetchedAt: new Date().toISOString()
    }
}

async function readKimiLike(provider: CcSwitchProvider, url: string): Promise<ListProviderUsageResponse> {
    if (!provider.apiKey) return unavailable(provider.appType, 'not-configured')
    const result = await fetchJson(url, { Authorization: `Bearer ${provider.apiKey}` })
    if (result.status === 401 || result.status === 403) {
        return unavailable(provider.appType, 'auth-failed', `HTTP ${result.status}`)
    }
    if (!result.ok) return unavailable(provider.appType, 'unavailable', `HTTP ${result.status}`)
    const payload = asRecord(result.json) ?? {}
    const data = asRecord(payload.data) ?? payload
    const windows = windowsFromLimits(data)
    if (windows.length === 0) return unavailable(provider.appType, 'unavailable', 'no quota windows')
    return {
        success: true,
        flavor: provider.appType,
        providerName: provider.name,
        windows,
        fetchedAt: new Date().toISOString()
    }
}

async function readKimi(provider: CcSwitchProvider): Promise<ListProviderUsageResponse> {
    if (!provider.baseUrl) return unavailable(provider.appType, 'not-configured')
    return await readKimiLike(provider, `${rootOf(provider.baseUrl)}/usages`)
}

async function readMinimax(provider: CcSwitchProvider): Promise<ListProviderUsageResponse> {
    const root = provider.baseUrl && /minimaxi/i.test(provider.baseUrl)
        ? rootOf(provider.baseUrl)
        : provider.baseUrl && /minimax/i.test(provider.baseUrl)
            ? rootOf(provider.baseUrl)
            : 'https://api.minimax.io'
    return await readKimiLike(provider, `${root}/v1/api/openplatform/coding_plan/remains`)
}

async function readOllama(provider: CcSwitchProvider): Promise<ListProviderUsageResponse> {
    if (!provider.apiKey) return unavailable(provider.appType, 'not-configured')
    const result = await fetchJson('https://ollama.com/api/balance', {
        Authorization: `Bearer ${provider.apiKey}`
    })
    if (!result.ok) return unavailable(provider.appType, 'unavailable', `HTTP ${result.status}`)
    const payload = asRecord(result.json) ?? {}
    const allowance = asNumber(payload.allowance_usd)
    if (allowance === null) return unavailable(provider.appType, 'unavailable', 'no allowance')
    return {
        success: true,
        flavor: provider.appType,
        providerName: provider.name,
        windows: [{
            id: 'balance',
            label: '余额',
            remainingPercent: null,
            remainingText: money(allowance, 'USD'),
            resetsAt: null
        }],
        fetchedAt: new Date().toISOString()
    }
}

async function readMimoTokenPlan(provider: CcSwitchProvider): Promise<ListProviderUsageResponse> {
    if (!provider.apiKey) return unavailable(provider.appType, 'not-configured')
    const result = await fetchJson('https://token-plan-cn.xiaomimimo.com/v1/platform/token_plan', {
        Authorization: `Bearer ${provider.apiKey}`
    })
    if (result.status === 401 || result.status === 403) {
        return unavailable(provider.appType, 'auth-failed', `HTTP ${result.status}`)
    }
    if (!result.ok) return unavailable(provider.appType, 'unavailable', `HTTP ${result.status}`)
    const payload = asRecord(result.json) ?? {}
    const data = asRecord(payload.data) ?? payload
    const windows = windowsFromLimits(data)
    if (windows.length > 0) {
        return {
            success: true,
            flavor: provider.appType,
            providerName: provider.name,
            windows,
            fetchedAt: new Date().toISOString()
        }
    }
    const remaining = asNumber(data.remaining)
    if (remaining === null) return unavailable(provider.appType, 'unavailable', 'no balance')
    return {
        success: true,
        flavor: provider.appType,
        providerName: provider.name,
        windows: [{
            id: 'balance',
            label: '余额',
            remainingPercent: null,
            remainingText: money(remaining, typeof data.unit === 'string' ? data.unit : 'CNY'),
            resetsAt: null
        }],
        fetchedAt: new Date().toISOString()
    }
}

// ---------------------------------------------------------------------------
// Custom `usage_script`: the long tail of third-party providers
// ---------------------------------------------------------------------------

type UsageScript = {
    code?: string
    timeout?: number
    templateType?: string
    codingPlanProvider?: string
}

function interpolate(template: string, provider: CcSwitchProvider): string {
    return template
        .replaceAll('{{baseUrl}}', provider.baseUrl ?? '')
        .replaceAll('{{apiKey}}', provider.apiKey ?? '')
        .replaceAll('{{accessToken}}', provider.apiKey ?? '')
        .replaceAll('{{userId}}', firstString(provider.meta.userId) ?? '')
}

/** CC Switch's `UsageData`: percent or money, with an optional plan name. */
function responseFromScriptData(
    data: Record<string, unknown>,
    provider: CcSwitchProvider
): ListProviderUsageResponse {
    if (data.isValid === false) {
        return unavailable(
            provider.appType,
            'unavailable',
            typeof data.invalidMessage === 'string' ? data.invalidMessage : 'provider rejected the key'
        )
    }
    const remaining = asNumber(data.remaining)
    const total = asNumber(data.total)
    const unit = typeof data.unit === 'string' ? data.unit : undefined
    const label = typeof data.planName === 'string' && data.planName.trim()
        ? data.planName.trim()
        : '余额'
    if (remaining === null) return unavailable(provider.appType, 'unavailable', 'script returned no remaining')

    const isPercent = unit === '%' || /percent|percentage/i.test(unit ?? '')
    const percent = isPercent
        ? toPercent(remaining)
        : total !== null && total > 0 ? toPercent(remaining / total * 100) : null

    return {
        success: true,
        flavor: provider.appType,
        providerName: provider.name,
        windows: [{
            id: 'balance',
            label,
            remainingPercent: percent,
            remainingText: isPercent ? null : money(remaining, unit),
            resetsAt: null
        }],
        fetchedAt: new Date().toISOString()
    }
}

/**
 * Run the provider's own `usage_script`.
 *
 * The script is local configuration the user (or CC Switch) wrote, shaped as
 * `({ request, extractor })`. It only gets `fetch` inputs we build from its
 * request spec; no Node globals are exposed to the extractor.
 */
export async function runUsageScript(
    script: UsageScript,
    provider: CcSwitchProvider
): Promise<ListProviderUsageResponse> {
    const code = String(script.code ?? '')
    if (!code.trim()) return unavailable(provider.appType, 'unsupported-provider')

    let definition: Record<string, unknown>
    try {
        const factory = new Function(`"use strict"; return (${code});`)
        definition = factory() as Record<string, unknown>
    } catch (error) {
        return unavailable(provider.appType, 'unavailable', `script did not evaluate: ${String(error)}`)
    }

    const request = asRecord(definition.request) ?? {}
    const url = interpolate(String(request.url ?? ''), provider)
    if (!/^https?:\/\//i.test(url)) {
        return unavailable(provider.appType, 'unavailable', 'script url is not http(s)')
    }
    const method = String(request.method ?? 'GET').toUpperCase()
    const rawHeaders = asRecord(request.headers) ?? {}
    const headers: Record<string, string> = {}
    for (const [key, value] of Object.entries(rawHeaders)) {
        if (typeof value === 'string') headers[key] = interpolate(value, provider)
    }
    const rawBody = request.body
    const body = rawBody === undefined || rawBody === null
        ? undefined
        : interpolate(typeof rawBody === 'string' ? rawBody : JSON.stringify(rawBody), provider)

    const timeoutSeconds = Math.min(Math.max(Number(script.timeout) || 10, 1), 30)
    const response = await fetch(url, {
        method,
        headers,
        body,
        signal: AbortSignal.timeout(timeoutSeconds * 1000)
    })
    if (response.status === 401 || response.status === 403) {
        return unavailable(provider.appType, 'auth-failed', `HTTP ${response.status}`)
    }
    if (!response.ok) return unavailable(provider.appType, 'unavailable', `HTTP ${response.status}`)

    let payload: unknown = null
    try {
        payload = await response.json()
    } catch {
        payload = null
    }
    if (typeof definition.extractor !== 'function') {
        return unavailable(provider.appType, 'unavailable', 'script has no extractor')
    }
    let data: unknown
    try {
        data = (definition.extractor as (input: unknown) => unknown)(payload)
    } catch (error) {
        return unavailable(provider.appType, 'unavailable', `extractor failed: ${String(error)}`)
    }
    const record = asRecord(data)
    if (!record) return unavailable(provider.appType, 'unavailable', 'extractor returned no object')
    return responseFromScriptData(record, provider)
}

// ---------------------------------------------------------------------------
// Dispatch
// ---------------------------------------------------------------------------

const CODING_PLAN_ADAPTERS: Record<string, (provider: CcSwitchProvider) => Promise<ListProviderUsageResponse>> = {
    opencode_go: (provider) => readOpencodeUsage(provider),
    zhipu_glm: (provider) => readZhipu(provider),
    zhipu_glm_en: (provider) => readZhipu(provider),
    zhipu_team: (provider) => readZhipu(provider),
    kimi: (provider) => readKimi(provider),
    minimax: (provider) => readMinimax(provider),
    minimax_en: (provider) => readMinimax(provider),
    ollama: (provider) => readOllama(provider),
    xiaomi_mimo_token_plan: (provider) => readMimoTokenPlan(provider)
}

async function readProviderUsageFor(provider: CcSwitchProvider): Promise<ListProviderUsageResponse> {
    const flavor = provider.appType
    // No custom base URL means CC Switch points at the vendor's own
    // subscription; read the CLI's OAuth login instead of an API key.
    if (!provider.baseUrl) {
        if (flavor === 'claude') return await readClaudeOfficial()
        if (flavor === 'codex') return await readCodexOfficial()
        return unavailable(flavor, 'not-configured', 'no base URL and no official reader')
    }

    const script = asRecord(provider.meta.usage_script)
    // CC Switch's Claude entry for OpenCode carries a `/user/balance` script
    // that 404s; the provider's real quota route is `/v1/usage`. Trust the
    // base URL over a script that predates the coding-plan adapter.
    if (/opencode\.ai/i.test(provider.baseUrl)) {
        return await readOpencodeUsage(provider)
    }
    // CC Switch treats a disabled script as "no quota row" for this provider.
    if (script?.enabled === false) {
        return unavailable(flavor, 'not-configured', 'usage script disabled')
    }

    const template = typeof script?.templateType === 'string' ? script.templateType : null
    const codingPlan = typeof script?.codingPlanProvider === 'string' ? script.codingPlanProvider : null

    if (template === 'token_plan' && codingPlan) {
        const adapter = CODING_PLAN_ADAPTERS[codingPlan]
        if (adapter) return await adapter(provider)
        return unavailable(flavor, 'unsupported-provider', `coding plan ${codingPlan}`)
    }

    if (typeof script?.code === 'string' && script.code.trim()) {
        return await runUsageScript(script as UsageScript, provider)
    }

    if (template === 'balance') {
        // The built-in balance template: `GET {{baseUrl}}/user/balance`.
        const result = await fetchJson(`${rootOf(provider.baseUrl)}/user/balance`, {
            Authorization: `Bearer ${provider.apiKey ?? ''}`
        })
        if (!result.ok) return unavailable(flavor, 'unavailable', `HTTP ${result.status}`)
        const payload = asRecord(result.json) ?? {}
        const balance = asNumber(payload.balance)
        if (balance === null) return unavailable(flavor, 'unavailable', 'no balance')
        return {
            success: true,
            flavor,
            providerName: provider.name,
            windows: [{
                id: 'balance',
                label: '余额',
                remainingPercent: null,
                remainingText: money(balance, typeof payload.unit === 'string' ? payload.unit : 'USD'),
                resetsAt: null
            }],
            fetchedAt: new Date().toISOString()
        }
    }

    // Legacy heuristic kept for providers saved before `usage_script` existed.
    if (/opencode\.ai/i.test(provider.baseUrl)) {
        return await readOpencodeUsage(provider)
    }
    return unavailable(flavor, 'unsupported-provider', provider.baseUrl)
}

/** Providers that share the active provider's API root are one plan family. */
export function sameBaseFamily(providers: CcSwitchProvider[], anchor: CcSwitchProvider): CcSwitchProvider[] {
    if (!anchor.baseUrl) return [anchor]
    const root = rootOf(anchor.baseUrl).toLowerCase()
    const family = providers.filter(
        (provider) => provider.baseUrl && rootOf(provider.baseUrl).toLowerCase() === root
    )
    return family.length > 0 ? family : [anchor]
}

/** Stable, non-reversible account id so the phone can collapse claude/codex rows. */
function providerAccountKey(provider: CcSwitchProvider): string | undefined {
    if (!provider.apiKey) return undefined
    return createHash('sha256').update(provider.apiKey).digest('hex').slice(0, 12)
}

async function readCcSwitchUsage(flavor: string, all: boolean): Promise<ListProviderUsageResponse> {
    const state = await readCcSwitchState(flavor)
    if (state.providers.length === 0) return unavailable(flavor, 'not-configured')

    const active = state.providers.find((provider) => provider.id === state.activeId) ?? null
    const primary = state.providers.find((provider) => provider.isCurrent) ?? state.providers[0]
    const anchor = active ?? primary

    // Dashboard: every plan sharing the active provider's endpoint. Session
    // badge: the active provider, falling back to the configured primary.
    const candidates = all
        ? sameBaseFamily(state.providers, anchor)
        : [anchor, primary].filter((provider, index, list) =>
            list.findIndex((entry) => entry.id === provider.id) === index
        )

    const entries: ProviderUsageEntry[] = []
    let lastFailure: ListProviderUsageResponse | null = null
    for (const provider of candidates) {
        const result = await readProviderUsageFor(provider)
        if (result.success && result.windows && result.windows.length > 0) {
            entries.push({
                providerId: provider.id,
                providerName: result.providerName ?? provider.name,
                flavor,
                windows: result.windows,
                isCurrent: provider.isCurrent,
                isActive: provider.id === active?.id,
                accountKey: providerAccountKey(provider)
            })
        } else if (!lastFailure) {
            lastFailure = result
        }
    }
    if (entries.length === 0) return lastFailure ?? unavailable(flavor, 'unavailable')

    entries.sort((a, b) =>
        Number(b.isActive === true) - Number(a.isActive === true)
        || Number(b.isCurrent === true) - Number(a.isCurrent === true)
        || a.providerName.localeCompare(b.providerName)
    )
    const top = entries[0]
    return {
        success: true,
        flavor,
        providerName: top.providerName,
        windows: top.windows,
        entries: all ? entries : undefined,
        fetchedAt: new Date().toISOString()
    }
}

// ---------------------------------------------------------------------------

export async function listProviderUsage(request: ProviderUsageRequest): Promise<ListProviderUsageResponse> {
    const flavor = request.flavor?.trim().toLowerCase() ?? ''
    if (!flavor) return unavailable('', 'not-configured')

    const key = cacheKey({ flavor, model: request.model, all: request.all })
    const cached = cache.get(key)
    if (request.force !== true && cached && Date.now() - cached.at < CACHE_TTL_MS) {
        return cached.value
    }

    let value: ListProviderUsageResponse
    try {
        if (flavor === 'agy') {
            value = await readAgyUsage(request.model ?? null)
        } else if (flavor === 'claude' || flavor === 'codex') {
            value = await readCcSwitchUsage(flavor, request.all === true)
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
