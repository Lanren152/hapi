import { parseRichBlock, type RichBlock } from '@hapi/protocol'

/**
 * hapi-block/v1 Markdown helpers shared by chat copy and tests.
 *
 * The wire contract lives in `shared/src/richBlock.ts`. This module adds the
 * document-level splitter: a fenced `hapi-block` section is replaced with a
 * readable summary for copy/share, while invalid, oversized, unknown or
 * half-open fences stay in the Markdown stream so the existing renderer keeps
 * showing them as ordinary code blocks.
 */

export type RichBlockMarkdownPart =
    | { kind: 'markdown'; text: string }
    | { kind: 'rich'; block: RichBlock; raw: string; trailingNewline: boolean }

/**
 * `richCandidate`: a `json` or unlabelled fence may carry a v1 block —
 * proxy-routed models keep writing ```json. Only a body that passes the
 * contract is taken; ordinary JSON stays a code block.
 */
type Fence = { char: string; length: number; hapiBlock: boolean; richCandidate: boolean }

const OPENING_FENCE = /^ {0,3}(`{3,}|~{3,})(.*)$/
const CLOSING_FENCE = /^ {0,3}(`{3,}|~{3,})[ \t]*$/

function stripCarriageReturn(line: string): string {
    return line.endsWith('\r') ? line.slice(0, -1) : line
}

function openingFence(line: string): Fence | null {
    const match = OPENING_FENCE.exec(stripCarriageReturn(line))
    if (!match) return null
    const run = match[1]!
    const info = match[2]!.trim()
    const language = info.split(/\s+/)[0]!.toLowerCase()
    return {
        char: run[0]!,
        length: run.length,
        hapiBlock: language === 'hapi-block',
        richCandidate: language === '' || language === 'json',
    }
}

function isClosingFence(line: string, opening: Fence): boolean {
    const match = CLOSING_FENCE.exec(stripCarriageReturn(line))
    if (!match) return false
    const run = match[1]!
    return run[0] === opening.char && run.length >= opening.length
}

/** Split assistant Markdown into ordinary sections and valid rich sections. */
export function splitRichBlockMarkdown(text: string): RichBlockMarkdownPart[] {
    const lines = text.split('\n')
    const parts: RichBlockMarkdownPart[] = []
    let markdown = ''
    let index = 0

    const flushMarkdown = () => {
        if (!markdown) return
        parts.push({ kind: 'markdown', text: markdown })
        markdown = ''
    }

    while (index < lines.length) {
        const line = lines[index]!
        const opening = openingFence(line)
        if (opening) {
            let closing = index + 1
            while (closing < lines.length && !isClosingFence(lines[closing]!, opening)) closing += 1
            if (closing < lines.length) {
                const rawFence = lines.slice(index, closing + 1).join('\n')
                if (opening.hapiBlock || opening.richCandidate) {
                    const body = lines.slice(index + 1, closing).join('\n')
                    const parsed = parseRichBlock(body)
                    if (parsed.ok) {
                        flushMarkdown()
                        parts.push({
                            kind: 'rich',
                            block: parsed.block,
                            raw: rawFence,
                            // The closing fence's own newline belongs to the
                            // fence; keep it so copy does not glue the summary
                            // to the next non-empty line.
                            trailingNewline: closing < lines.length - 1,
                        })
                        index = closing + 1
                        continue
                    }
                }
                // Ordinary fences, and invalid/oversized hapi-block fences, stay
                // Markdown: the renderer shows them as ordinary code blocks.
                // Consuming the whole fence also prevents a nested hapi-block
                // line inside a normal code sample from being interpreted.
                markdown += rawFence
                if (closing < lines.length - 1) markdown += '\n'
                index = closing + 1
                continue
            }
        }
        markdown += line
        if (index < lines.length - 1) markdown += '\n'
        index += 1
    }

    flushMarkdown()
    return parts.length > 0 ? parts : [{ kind: 'markdown', text }]
}

function cellText(value: string | number | boolean | null | undefined): string {
    if (value === null || value === undefined) return ''
    return String(value)
}

/** One-line (or short multi-line) human summary for copy/share. */
export function richBlockSummary(block: RichBlock): string {
    switch (block.type) {
        case 'metric':
            return [block.title, block.value, block.delta]
                .filter((value): value is string => Boolean(value))
                .join(' · ')
        case 'table': {
            const lines: string[] = []
            if (block.title) lines.push(block.title)
            lines.push(block.columns.map((column) => column.label).join(' | '))
            for (const row of block.rows) {
                lines.push(block.columns.map((column) => cellText(row[column.key])).join(' | '))
            }
            return lines.join('\n')
        }
        case 'callout':
            return [block.title, block.body]
                .filter((value): value is string => Boolean(value))
                .join('：')
        case 'actions':
            return [block.title, block.actions.map((action) => action.label).join(' / ')]
                .filter((value): value is string => Boolean(value))
                .join('：')
        case 'choice':
            return [block.title, block.question, block.options.map((option) => option.label).join(' / ')]
                .filter((value): value is string => Boolean(value))
                .join('：')
        case 'confirm':
            return [block.title, block.question, block.detail, `${block.cancelLabel ?? '取消'} / ${block.confirmLabel}`]
                .filter((value): value is string => Boolean(value))
                .join('：')
        case 'artifact':
            return [block.title, block.summary, block.path]
                .filter((value): value is string => Boolean(value))
                .join(' · ')
        case 'metrics':
            return [
                block.title,
                ...block.items.map((item) =>
                    [item.label, item.value, item.delta].filter((value): value is string => Boolean(value)).join(' · ')
                ),
            ].filter((value): value is string => Boolean(value)).join('\n')
        case 'progress': {
            const head = [block.title, block.percent !== undefined ? `${block.percent}%` : block.label, block.detail]
                .filter((value): value is string => Boolean(value))
                .join(' · ')
            const steps = (block.steps ?? []).map((step) => `${step.status} ${step.label}`)
            return [head, ...steps].filter(Boolean).join('\n')
        }
        case 'timeline':
            return [
                block.title,
                ...block.items.map((item) =>
                    [item.time, item.title, item.body].filter((value): value is string => Boolean(value)).join(' ')
                ),
            ].filter((value): value is string => Boolean(value)).join('\n')
        case 'ranking':
            return [
                block.title,
                ...block.items.map((item, index) =>
                    `${index + 1}. ${item.label} ${item.value}${block.unit ?? ''}${item.delta ? `（${item.delta}）` : ''}`
                ),
            ].filter((value): value is string => Boolean(value)).join('\n')
        case 'citations':
            return [
                block.title,
                ...block.items.map((item, index) => `${index + 1}. ${item.title}${item.url ? ` ${item.url}` : ''}`),
            ].filter((value): value is string => Boolean(value)).join('\n')
        case 'source':
            return [block.title, block.text, block.url]
                .filter((value): value is string => Boolean(value))
                .join('：')
        case 'qr':
            return [block.title, block.label, block.text]
                .filter((value): value is string => Boolean(value))
                .join('：')
        case 'link':
            return [block.title, block.site, block.url]
                .filter((value): value is string => Boolean(value))
                .join(' · ')
        case 'file':
            return [block.title, block.fileName, block.description]
                .filter((value): value is string => Boolean(value))
                .join(' · ')
        case 'footnotes':
            return [
                block.title,
                ...block.items.map((item, index) => `${index + 1}. ${item.text}${item.url ? ` ${item.url}` : ''}`),
            ].filter((value): value is string => Boolean(value)).join('\n')
        case 'gallery':
            return [block.title, ...block.items.map((item) => item.caption ?? item.alt ?? '')]
                .filter((value): value is string => Boolean(value))
                .join('：')
        case 'tags':
            return [block.title, block.items.map((item) => item.label).join(' / ')]
                .filter((value): value is string => Boolean(value))
                .join('：')
        case 'details':
            return `${block.title}：${block.body}`
        case 'comparison':
            return [
                block.title,
                block.columns.join(' | '),
                ...block.rows.map((row) => `${row.label} | ${row.values.join(' | ')}`),
            ].filter((value): value is string => Boolean(value)).join('\n')
        case 'chart':
            return [
                block.title,
                ...block.data.map((point) => {
                    const readings = block.series
                        .map((series) => {
                            const value = point[series.key]
                            if (typeof value !== 'number') return null
                            return `${series.label} ${cellText(value)}${block.unit ?? ''}`
                        })
                        .filter((value): value is string => Boolean(value))
                    return `${cellText(point[block.xKey] as string | number | null | undefined)} ${readings.join('，')}`
                }),
            ].join('\n')
    }
}

/** Table → CSV with RFC4180 escaping, matching the Android export. */
export function tableCsvText(
    columns: { key: string; label: string }[],
    rows: Record<string, unknown>[],
): string {
    const cell = (value: unknown) => {
        const text = value == null ? '' : String(value)
        return /[",\r\n]/.test(text) ? `"${text.replace(/"/g, '""')}"` : text
    }
    const lines = [columns.map((column) => cell(column.label)).join(',')]
    rows.forEach((row) => {
        lines.push(columns.map((column) => cell(row[column.key])).join(','))
    })
    return lines.join('\r\n') + '\r\n'
}

/** Replace valid hapi-block fences with summaries; leave everything else intact. */
export function richBlockCopyText(text: string): string {
    return splitRichBlockMarkdown(text)
        .map((part) => part.kind === 'rich'
            ? richBlockSummary(part.block) + (part.trailingNewline ? '\n' : '')
            : part.text)
        .join('')
        .trimEnd()
}
