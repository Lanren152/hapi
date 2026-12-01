import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import {
    RICH_BLOCK_MAX_BYTES,
    parseRichBlock
} from './richBlock'

const fixtures = join(import.meta.dir, '..', 'fixtures', 'rich-block')
const read = (name: string) => readFileSync(join(fixtures, name), 'utf8')

describe('parseRichBlock', () => {
    it.each([
        'metric.json', 'metrics.json', 'progress.json', 'timeline.json', 'ranking.json',
        'table.json', 'table-interactive.json', 'callout.json', 'actions.json', 'citations.json',
        'source.json', 'footnotes.json', 'qr.json', 'link.json', 'gallery.json',
        'tags.json', 'details.json', 'comparison.json', 'chart.json', 'chart-pie.json',
        'chart-gauge.json', 'chart-scatter.json', 'chart-heatmap.json', 'artifact.json'
    ])(
        'accepts %s',
        (name) => {
            const parsed = parseRichBlock(read(name))
            expect(parsed.ok).toBe(true)
            if (parsed.ok) expect(parsed.block.v).toBe(1)
        }
    )

    it('rejects an unknown type', () => {
        expect(parseRichBlock(read('invalid-unknown-type.json')).ok).toBe(false)
    })

    it('rejects an unknown artifact kind', () => {
        expect(parseRichBlock(read('invalid-artifact-kind.json')).ok).toBe(false)
    })

    it('rejects non-numeric chart values', () => {
        expect(parseRichBlock(read('invalid-chart-value.json')).ok).toBe(false)
    })

    it('rejects extra HTML fields', () => {
        expect(parseRichBlock(read('invalid-extra-field.json')).ok).toBe(false)
    })

    it('rejects a table row with an undeclared column', () => {
        const parsed = parseRichBlock(JSON.stringify({
            v: 1,
            type: 'table',
            columns: [{ key: 'a', label: 'A' }],
            rows: [{ a: 'ok', b: 'extra' }]
        }))
        expect(parsed.ok).toBe(false)
    })

    it('rejects invalid JSON and oversized blocks', () => {
        expect(parseRichBlock('{').ok).toBe(false)
        expect(parseRichBlock(JSON.stringify({
            v: 1,
            type: 'callout',
            tone: 'info',
            title: 'x',
            body: 'x'.repeat(RICH_BLOCK_MAX_BYTES)
        })).ok).toBe(false)
    })
})
