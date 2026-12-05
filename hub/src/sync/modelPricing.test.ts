import { describe, expect, it } from 'bun:test'
import { priceUsage, type ModelPrice } from './modelPricing'

const PRICES = new Map<string, ModelPrice>([
    ['claude-sonnet-4-6', { input: 3, output: 15, cacheRead: 0.3, cacheCreation: 3.75 }]
])

describe('priceUsage', () => {
    it('bills uncached input, cache reads, cache writes and output separately', () => {
        const cost = priceUsage(PRICES, 'claude-sonnet-4-6-20260217', 1_000_000, 100_000, 400_000, 100_000)
        // 500k uncached × 3 + 400k read × 0.3 + 100k write × 3.75 + 100k out × 15
        expect(cost).toBeCloseTo(3.495, 6)
    })

    it('returns zero for unpriced or unknown models', () => {
        expect(priceUsage(PRICES, 'mystery-model', 1_000_000, 100_000, 0, 0)).toBe(0)
        expect(priceUsage(PRICES, null, 1_000_000, 100_000, 0, 0)).toBe(0)
    })

    it('never charges negative uncached input', () => {
        const cost = priceUsage(PRICES, 'claude-sonnet-4-6', 100, 1_000, 400, 400)
        expect(cost).toBeCloseTo((1_000 * 15 + 400 * 0.3 + 400 * 3.75) / 1_000_000, 9)
    })
})
