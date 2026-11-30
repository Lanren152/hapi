import { describe, expect, it } from 'bun:test'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { RoutineResultSchema } from './routineResult'

const fixturePath = join(import.meta.dir, 'fixtures', 'routine-result.example.json')

function fixture(): Record<string, unknown> {
    return JSON.parse(readFileSync(fixturePath, 'utf8')) as Record<string, unknown>
}

function rejected(mutate: (value: Record<string, any>) => void): boolean {
    const value = fixture()
    mutate(value)
    return !RoutineResultSchema.safeParse(value).success
}

describe('RoutineResultSchema', () => {
    it('parses the natgas routine-result fixture', () => {
        const parsed = RoutineResultSchema.safeParse(fixture())
        expect(parsed.success).toBe(true)
        if (!parsed.success) return
        expect(parsed.data.v).toBe(1)
        expect(parsed.data.status).toBe('changed')
        expect(parsed.data.reasons).toHaveLength(3)
        expect(parsed.data.reasons[0]?.tier).toBe('model')
        expect(parsed.data.links?.board).toBe('http://100.94.162.30:8092/')
        expect(parsed.data.outcome).toBe('open')
        expect(new TextEncoder().encode(JSON.stringify(parsed.data)).byteLength).toBe(992)
    })

    it('rejects overlong text fields', () => {
        expect(rejected(value => { value.conclusion = 'x'.repeat(61) })).toBe(true)
        expect(rejected(value => { value.change.summary = 'x'.repeat(61) })).toBe(true)
        expect(rejected(value => { value.reasons[0].detail = 'x'.repeat(81) })).toBe(true)
        expect(rejected(value => { value.next[0] = 'x'.repeat(61) })).toBe(true)
    })

    it('rejects unknown tiers, too many reasons, and too many next items', () => {
        expect(rejected(value => { value.reasons[0].tier = 'social' })).toBe(true)
        expect(rejected(value => { value.reasons.push({ title: 'x', detail: 'y', tier: 'official' }) })).toBe(true)
        expect(rejected(value => { value.next.push('x', 'y') })).toBe(true)
    })

    it('accepts only http(s) links', () => {
        expect(rejected(value => { value.links.report = 'ftp://example.com/report' })).toBe(true)
        expect(rejected(value => { value.links.source = 'javascript:alert(1)' })).toBe(true)
    })

    it('rejects the whole JSON when compact serialization exceeds 4KB', () => {
        expect(rejected(value => { value.title = 'x'.repeat(5000) })).toBe(true)
    })

    it('rejects invalid fields and unknown top-level keys', () => {
        expect(rejected(value => { value.v = 2 })).toBe(true)
        expect(rejected(value => { value.status = 'ok' })).toBe(true)
        expect(rejected(value => { value.reasons = undefined })).toBe(true)
        expect(rejected(value => { value.extra = true })).toBe(true)
    })
})
