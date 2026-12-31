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
            // 图片与图注不进入复制文本。
            return ''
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

const IMAGE_MARKER = '\u0000'
const IMAGE_GAP = /[ \t]*\u0000(?:[ \t]*\u0000)*[ \t]*/g
const IMAGE_REFERENCE_DEFINITION = /^ {0,3}\[([^\]]+)\]:/
const HTML_IMAGE_OPEN = /^<img(?=[\s/>])/i
const CJK_CHAR = /[\u3400-\u9fff\u3040-\u30ff\uac00-\ud7af]/
const CLOSING_PUNCTUATION = /^[，。；：！？、,.;:!?)\]}>》」』】]/
const OPENING_PUNCTUATION = /[（(\[【《「『<]$/
const IMAGE_ONLY_PREFIX = /^\s*(?:>\s*)*(?:(?:[-*+]|\d+[.)])\s*)?$/

type ParsedMarkdownImage = { end: number; referenceLabel?: string }

function normalizeReferenceLabel(label: string): string {
    return label.trim().replace(/\s+/g, ' ').toLowerCase()
}

function parseParenthesizedEnd(line: string, openParen: number): number {
    let cursor = openParen + 1
    let parens = 1
    let quote: string | null = null
    while (cursor < line.length) {
        const char = line[cursor]!
        if (char === '\\') {
            cursor += 2
            continue
        }
        if (quote !== null) {
            if (char === quote) quote = null
        } else if (char === '"' || char === "'") {
            quote = char
        } else if (char === '(') {
            parens += 1
        } else if (char === ')') {
            parens -= 1
            if (parens === 0) return cursor + 1
        }
        cursor += 1
    }
    return -1
}

function findClosingBackticks(line: string, from: number, runLength: number): number {
    let index = from
    while (index < line.length) {
        if (line[index] !== '`') {
            index += 1
            continue
        }
        let length = 1
        while (line[index + length] === '`') length += 1
        if (length === runLength) return index
        index += length
    }
    return -1
}

function parseMarkdownImageAt(line: string, start: number): ParsedMarkdownImage | null {
    // line[start] === '!' && line[start + 1] === '['
    let index = start + 2
    let depth = 1
    while (index < line.length) {
        const char = line[index]!
        if (char === '\\') {
            index += 2
            continue
        }
        if (char === '[') depth += 1
        if (char === ']') {
            depth -= 1
            if (depth === 0) break
        }
        index += 1
    }
    if (depth !== 0) return null
    const alt = line.slice(start + 2, index)
    const next = line[index + 1]
    if (next === '(') {
        const end = parseParenthesizedEnd(line, index + 1)
        return end === -1 ? null : { end }
    }
    if (next === '[') {
        let cursor = index + 2
        while (cursor < line.length) {
            const char = line[cursor]!
            if (char === '\\') {
                cursor += 2
                continue
            }
            if (char === ']') {
                const reference = line.slice(index + 2, cursor).trim()
                return { end: cursor + 1, referenceLabel: reference || alt }
            }
            cursor += 1
        }
        return null
    }
    return null
}

function findHtmlTagEnd(line: string, start: number): number {
    let index = start + 1
    let quote: string | null = null
    while (index < line.length) {
        const char = line[index]!
        if (quote !== null) {
            if (char === quote) quote = null
        } else if (char === '"' || char === "'") {
            quote = char
        } else if (char === '>') {
            return index + 1
        }
        index += 1
    }
    return -1
}

function tidyImageMarkers(line: string): string {
    return line.replace(IMAGE_GAP, (match, offset: number, whole: string) => {
        const before = offset > 0 ? whole[offset - 1]! : ''
        const afterIndex = offset + match.length
        const after = afterIndex < whole.length ? whole[afterIndex]! : ''
        if (!before || !after || /\s/.test(before) || /\s/.test(after)) return ''
        if (CLOSING_PUNCTUATION.test(after) || OPENING_PUNCTUATION.test(before)) return ''
        if (CJK_CHAR.test(before) && CJK_CHAR.test(after)) return ''
        return ' '
    })
}

function stripImagesFromLine(line: string): { text: string; referenceLabels: string[]; changed: boolean } {
    const referenceLabels: string[] = []
    let output = ''
    let changed = false
    let index = 0
    while (index < line.length) {
        const char = line[index]!
        if (char === '\\' && index + 1 < line.length) {
            output += line.slice(index, index + 2)
            index += 2
            continue
        }
        if (char === '`') {
            let runLength = 1
            while (line[index + runLength] === '`') runLength += 1
            const closing = findClosingBackticks(line, index + runLength, runLength)
            if (closing === -1) {
                output += line.slice(index, index + runLength)
                index += runLength
            } else {
                output += line.slice(index, closing + runLength)
                index = closing + runLength
            }
            continue
        }
        // Linked image: [![alt](src)](href) or [![alt][ref]][link]
        if (char === '[' && line[index + 1] === '!' && line[index + 2] === '[') {
            const image = parseMarkdownImageAt(line, index + 1)
            if (image && line[image.end] === ']') {
                const after = image.end + 1
                let linkEnd = -1
                if (line[after] === '(') {
                    const end = parseParenthesizedEnd(line, after)
                    if (end !== -1) linkEnd = end
                } else if (line[after] === '[') {
                    let cursor = after + 1
                    while (cursor < line.length) {
                        const linkChar = line[cursor]!
                        if (linkChar === '\\') {
                            cursor += 2
                            continue
                        }
                        if (linkChar === ']') {
                            linkEnd = cursor + 1
                            break
                        }
                        cursor += 1
                    }
                }
                if (linkEnd !== -1) {
                    changed = true
                    if (image.referenceLabel !== undefined) referenceLabels.push(image.referenceLabel)
                    output += IMAGE_MARKER
                    index = linkEnd
                    continue
                }
            }
        }
        if (char === '!' && line[index + 1] === '[') {
            const image = parseMarkdownImageAt(line, index)
            if (image) {
                changed = true
                if (image.referenceLabel !== undefined) referenceLabels.push(image.referenceLabel)
                output += IMAGE_MARKER
                index = image.end
                continue
            }
        }
        if (char === '<' && HTML_IMAGE_OPEN.test(line.slice(index))) {
            const end = findHtmlTagEnd(line, index)
            if (end !== -1) {
                changed = true
                output += IMAGE_MARKER
                index = end
                continue
            }
        }
        output += char
        index += 1
    }
    if (!changed) return { text: line, referenceLabels, changed }
    return { text: tidyImageMarkers(output).trimEnd(), referenceLabels, changed }
}

/**
 * Drop Markdown image syntax and HTML `<img>` tags from copy text, while
 * leaving fenced code blocks and inline code spans untouched.
 */
function stripMarkdownImages(text: string): string {
    type Entry = { text: string; imageOnly: boolean; referenceDefinition?: string }
    const entries: Entry[] = []
    const imageReferenceLabels = new Set<string>()
    let fence: Fence | null = null

    for (const rawLine of text.split('\n')) {
        if (fence) {
            entries.push({ text: rawLine, imageOnly: false })
            if (isClosingFence(rawLine, fence)) fence = null
            continue
        }
        const opening = openingFence(rawLine)
        if (opening) {
            fence = opening
            entries.push({ text: rawLine, imageOnly: false })
            continue
        }
        const stripped = stripImagesFromLine(stripCarriageReturn(rawLine))
        for (const label of stripped.referenceLabels) {
            const normalized = normalizeReferenceLabel(label)
            if (normalized) imageReferenceLabels.add(normalized)
        }
        const definition = IMAGE_REFERENCE_DEFINITION.exec(stripped.text)
        entries.push({
            text: stripped.text,
            imageOnly: stripped.changed && IMAGE_ONLY_PREFIX.test(stripped.text),
            referenceDefinition: definition?.[1],
        })
    }

    const kept = entries.filter((entry) => {
        if (entry.imageOnly) return false
        if (entry.referenceDefinition !== undefined) {
            const label = normalizeReferenceLabel(entry.referenceDefinition)
            if (imageReferenceLabels.has(label)) return false
        }
        return true
    })
    return kept.map((entry) => entry.text).join('\n')
}

/** Collapse blank-line runs outside code fences and trim outer blank lines. */
function normalizeCopySpacing(text: string): string {
    const output: string[] = []
    let fence: Fence | null = null
    for (const rawLine of text.split('\n')) {
        const line = stripCarriageReturn(rawLine)
        if (fence) {
            output.push(line)
            if (isClosingFence(line, fence)) fence = null
            continue
        }
        const opening = openingFence(line)
        if (opening) {
            fence = opening
            output.push(line)
            continue
        }
        if (line.trim() === '') {
            if (output.length === 0 || output[output.length - 1]!.trim() === '') continue
            output.push('')
            continue
        }
        output.push(line)
    }
    return output.join('\n').trim()
}

/** Replace valid hapi-block fences with summaries; strip image markup from prose. */
export function richBlockCopyText(text: string): string {
    const pieces = splitRichBlockMarkdown(text).map((part) => {
        if (part.kind === 'rich') {
            const summary = richBlockSummary(part.block)
            if (!summary) return ''
            return summary + (part.trailingNewline ? '\n' : '')
        }
        return stripMarkdownImages(part.text)
    })
    return normalizeCopySpacing(pieces.join(''))
}
