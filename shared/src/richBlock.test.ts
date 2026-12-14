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
        'chart-gauge.json', 'chart-scatter.json', 'chart-heatmap.json', 'artifact.json',
        'choice.json', 'confirm.json', 'file.json'
    ])(
        'accepts %s',
        (name) => {
            const parsed = parseRichBlock(read(name))
            expect(parsed.ok).toBe(true)
            if (parsed.ok) expect(parsed.block.v).toBe(1)
        }
    )

    it('accepts the legacy table shape', () => {
        const parsed = parseRichBlock(JSON.stringify({
            v: 1,
            type: 'table',
            title: 'legacy',
            headers: ['A', 'B'],
            rows: [['1', '2']]
        }))
        expect(parsed.ok).toBe(true)
        if (parsed.ok && parsed.block.type === 'table') {
            expect(parsed.block.columns.map((column) => column.label)).toEqual(['A', 'B'])
            expect(parsed.block.rows[0]).toEqual({ c0: '1', c1: '2' })
        }
    })

    it('accepts legacy actions with items and prompt', () => {
        const parsed = parseRichBlock(JSON.stringify({
            v: 1,
            type: 'actions',
            items: [{ label: 'Go', prompt: 'go now' }]
        }))
        expect(parsed.ok).toBe(true)
        if (parsed.ok && parsed.block.type === 'actions') {
            expect(parsed.block.actions[0]?.message).toBe('go now')
            expect(parsed.block.actions[0]?.id).toBe('action-1')
        }
    })

    it('accepts a legacy primary callout tone', () => {
        const parsed = parseRichBlock(JSON.stringify({
            v: 1,
            type: 'callout',
            tone: 'primary',
            title: 'x',
            body: 'y'
        }))
        expect(parsed.ok).toBe(true)
        if (parsed.ok && parsed.block.type === 'callout') expect(parsed.block.tone).toBe('info')
    })

    it('accepts a download link on a private http host', () => {
        const parsed = parseRichBlock(JSON.stringify({
            v: 1,
            type: 'link',
            title: '剪辑-0.2.15.apk',
            url: 'http://100.94.162.30:3006/api/shared-files/abc/剪辑.apk'
        }))
        expect(parsed.ok).toBe(true)
    })

    it('rejects a public http link', () => {
        const parsed = parseRichBlock(JSON.stringify({
            v: 1,
            type: 'link',
            title: 'x',
            url: 'http://example.com/a'
        }))
        expect(parsed.ok).toBe(false)
    })

    it('rejects an unknown type', () => {
        expect(parseRichBlock(read('invalid-unknown-type.json')).ok).toBe(false)
    })

    it('rejects an unknown artifact kind', () => {
        expect(parseRichBlock(read('invalid-artifact-kind.json')).ok).toBe(false)
    })

    it('rejects binary artifact paths even when labeled text', () => {
        for (const path of ['shot.png', 'report.pdf', 'build.apk', 'clip.mp4', 'icon.svg', 'book.epub']) {
            const parsed = parseRichBlock(JSON.stringify({
                v: 1, type: 'artifact', title: 'x', kind: 'text', path
            }))
            expect(parsed.ok, path).toBe(false)
            if (!parsed.ok) expect(parsed.error).toContain('artifact is only for markdown/text/html reports')
        }
    })

    it('accepts text report artifact paths', () => {
        for (const path of ['reports/review.md', 'notes.txt', 'report.html']) {
            const parsed = parseRichBlock(JSON.stringify({
                v: 1, type: 'artifact', title: 'x', kind: 'text', path
            }))
            expect(parsed.ok, path).toBe(true)
        }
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
        if (!parsed.ok) expect(parsed.error).toContain('rows.0.b:')
    })

    it('includes field path when required "v" is missing', () => {
        const parsed = parseRichBlock(JSON.stringify({
            type: 'callout',
            tone: 'info',
            body: 'missing version literal'
        }))
        expect(parsed.ok).toBe(false)
        if (!parsed.ok) expect(parsed.error).toContain('v:')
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
