import { existsSync, statSync } from 'node:fs'
import { homedir } from 'node:os'
import { join } from 'node:path'

/**
 * Local model prices, for turning the hub's token ledger into money.
 *
 * The numbers come from CC Switch's `model_pricing` table (synced from
 * models.dev), the same table its own dashboard uses, so the estimate matches
 * what CC Switch shows for the same model. Nothing here is required: when the
 * file or table is missing, every model simply stays unpriced and the client
 * shows tokens without a cost.
 */

export type ModelPrice = {
    /** USD per million tokens. */
    input: number
    output: number
    cacheRead: number
    cacheCreation: number
}

type CacheEntry = {
    mtimeMs: number
    prices: Map<string, ModelPrice>
}

let cache: CacheEntry | null = null

function pricingDbPath(): string {
    return process.env.HAPI_MODEL_PRICING_DB
        ?? join(homedir(), '.cc-switch', 'cc-switch.db')
}

/** `claude-sonnet-4-6-20260217` → `claude-sonnet-4-6`, so dated ids hit too. */
function normalizeModelId(model: string): string {
    return model.trim().toLowerCase().replace(/-\d{8}$/, '')
}

function addPrice(map: Map<string, ModelPrice>, modelId: string, price: ModelPrice): void {
    map.set(modelId, price)
    const normalized = normalizeModelId(modelId)
    if (normalized !== modelId && !map.has(normalized)) map.set(normalized, price)
}

export async function loadModelPricing(): Promise<Map<string, ModelPrice>> {
    const path = pricingDbPath()
    if (!existsSync(path)) return new Map()

    let mtimeMs = 0
    try {
        mtimeMs = statSync(path).mtimeMs
    } catch {
        return new Map()
    }

    if (cache && cache.mtimeMs === mtimeMs) return cache.prices

    const prices = new Map<string, ModelPrice>()
    try {
        // Bun (and Node 22+) ship node:sqlite; a runtime without it degrades to
        // "no prices" instead of breaking the dashboard.
        const { DatabaseSync } = await import('node:sqlite')
        const db = new DatabaseSync(path, { readOnly: true })
        try {
            const rows = db
                .prepare('select model_id, input_cost_per_million, output_cost_per_million, cache_read_cost_per_million, cache_creation_cost_per_million from model_pricing')
                .all() as Array<Record<string, unknown>>
            for (const row of rows) {
                const id = typeof row.model_id === 'string' ? row.model_id : null
                if (!id) continue
                addPrice(prices, id.toLowerCase(), {
                    input: Number(row.input_cost_per_million) || 0,
                    output: Number(row.output_cost_per_million) || 0,
                    cacheRead: Number(row.cache_read_cost_per_million) || 0,
                    cacheCreation: Number(row.cache_creation_cost_per_million) || 0
                })
            }
        } finally {
            db.close()
        }
    } catch {
        // Missing table/extension: keep the empty map.
    }

    cache = { mtimeMs, prices }
    return prices
}

/** Cost in USD for one usage slice; unpriced models return 0. */
export function priceUsage(
    prices: Map<string, ModelPrice>,
    model: string | null,
    inputTokens: number,
    outputTokens: number,
    cacheReadTokens: number,
    cacheCreationTokens: number
): number {
    if (!model) return 0
    const price = prices.get(model.toLowerCase()) ?? prices.get(normalizeModelId(model))
    if (!price) return 0
    const cached = cacheReadTokens + cacheCreationTokens
    const uncachedInput = Math.max(0, inputTokens - cached)
    const cost = (
        uncachedInput * price.input
        + cacheReadTokens * price.cacheRead
        + cacheCreationTokens * price.cacheCreation
        + outputTokens * price.output
    ) / 1_000_000
    return Math.round(cost * 1_000_000) / 1_000_000
}
