/**
 * openui/v0.2 — a line-oriented UI language for assistant messages.
 *
 * v0.2 moves the catalogue from "boxes" to "statements": the model declares the
 * data and what it is saying, the client picks the shape. `Compare`, `Trend`,
 * `Rank`, `Breakdown`, `Kpi`, `Table`, `Timeline`, `Progress` each carry their
 * own set of views, so nothing is assembled out of pre-made cards.
 *
 * Wire contract mirrors OpenUI Lang 1.0: `name = expression`, positional or
 * named arguments, `$vars` for local state, `@actions` for host events, and a
 * bad node degrades on its own. Android mirrors this file in
 * `android/app/src/main/kotlin/app/hapi/companion/ui/markdown/OpenUi.kt`.
 *
 * Example:
 *   $agents = ["Claude", "Codex"]
 *   cmp = Compare($agents, [["Token", "18.2M", "9.4M"], ["耗时(h)", "6.5", "3.2"]])
 *   root = Panel("Agent 对比", [cmp, Note("Claude 单位时间产出更高。", "info")])
 */

export const OPENUI_VERSION = 'openui/v0.2'
export const OPENUI_MAX_BYTES = 16 * 1024
export const OPENUI_MAX_LINES = 200
export const OPENUI_MAX_DEPTH = 12
export const OPENUI_MAX_CHILDREN = 24
export const OPENUI_MAX_TEXT = 2000
export const OPENUI_MAX_URL = 1024

export type OpenUiIssueCode =
    | 'parse-failed'
    | 'unknown-component'
    | 'unknown-function'
    | 'unknown-ref'
    | 'unknown-action'
    | 'missing-required'
    | 'type-mismatch'
    | 'excess-args'
    | 'depth-exceeded'
    | 'missing-root'
    | 'no-root'
    | 'unknown-view'

export interface OpenUiIssue {
    code: OpenUiIssueCode
    line: number
    message: string
}

export type OpenUiTone =
    | 'neutral'
    | 'positive'
    | 'negative'
    | 'info'
    | 'warning'
    | 'danger'
    | 'success'

export const OPENUI_TONES: readonly OpenUiTone[] = [
    'neutral', 'positive', 'negative', 'info', 'warning', 'danger', 'success'
]

export type OpenUiTextStyle = 'body' | 'label' | 'mono' | 'lead'

export type OpenUiAction =
    | { kind: 'send'; message: string; context?: string }
    | { kind: 'open'; url: string }
    | { kind: 'set'; name: string; value: OpenUiLiteral }
    | { kind: 'reset'; names: string[] }

export type OpenUiLiteral = string | number | boolean | null

/** Every shape a data component can take. The client only ever picks from the
 * component's own list; `auto` means "let the client decide". */
export type OpenUiViewId =
    | 'auto'
    | 'table' | 'compact'
    | 'groupedBar' | 'bar' | 'delta' | 'bars' | 'line' | 'area'
    | 'donut' | 'stackedBar'
    | 'inline' | 'cards'
    | 'timeline' | 'steps' | 'ring'

export interface OpenUiRow {
    label: string
    values: string[]
    tone?: OpenUiTone
    status?: string
}

export type OpenUiNode =
    | { kind: 'panel'; title?: string; children: OpenUiNode[] }
    | { kind: 'section'; title?: string; children: OpenUiNode[] }
    | { kind: 'row'; gap: number; children: OpenUiNode[] }
    | { kind: 'text'; text: string; style: OpenUiTextStyle; tone?: OpenUiTone }
    | { kind: 'badge'; text: string; tone?: OpenUiTone }
    | { kind: 'note'; title?: string; body: string; tone: OpenUiTone }
    | { kind: 'button'; label: string; style: 'primary' | 'secondary'; action?: OpenUiAction }
    | {
        kind: 'compare'
        title?: string
        view: OpenUiViewId
        objects: string[]
        metrics: OpenUiRow[]
    }
    | {
        kind: 'trend'
        title?: string
        view: OpenUiViewId
        series: string[]
        data: OpenUiRow[]
        unit?: string
    }
    | { kind: 'rank'; title?: string; view: OpenUiViewId; items: OpenUiRow[]; unit?: string }
    | { kind: 'breakdown'; title?: string; view: OpenUiViewId; items: OpenUiRow[]; unit?: string }
    | { kind: 'kpi'; title?: string; view: OpenUiViewId; items: OpenUiRow[] }
    | {
        kind: 'table'
        title?: string
        view: OpenUiViewId
        columns: string[]
        rows: string[][]
        sortable: boolean
        filterable: boolean
    }
    | { kind: 'timeline'; title?: string; view: OpenUiViewId; items: OpenUiRow[] }
    | { kind: 'progress'; title?: string; view: OpenUiViewId; items: OpenUiRow[]; value?: number }
    | { kind: 'unsupported'; name: string; reason: string }

// ---------------------------------------------------------------- registry

type PropType =
    | 'string' | 'number' | 'boolean' | 'tone' | 'nodes' | 'action'
    | 'strings' | 'rows' | 'view'

interface PropSpec {
    name: string
    type: PropType
    required?: boolean
    fallback?: OpenUiLiteral
}

interface ComponentSpec {
    name: string
    props: PropSpec[]
}

const VIEWS: Record<string, readonly OpenUiViewId[]> = {
    compare: ['table', 'groupedBar', 'delta'],
    trend: ['line', 'area', 'bar'],
    rank: ['bars', 'bar', 'table'],
    breakdown: ['donut', 'stackedBar', 'table'],
    kpi: ['inline'],
    table: ['table', 'compact'],
    timeline: ['timeline', 'steps'],
    progress: ['steps', 'ring']
}

export function openUiViewsFor(kind: string): readonly OpenUiViewId[] {
    return VIEWS[kind] ?? []
}

const dataView = (kind: keyof typeof VIEWS): PropSpec => ({
    name: 'view',
    type: 'view',
    fallback: 'auto'
})

/**
 * The v0.2 catalogue: three containers, four atoms, eight statements.
 * `props` order is the positional-argument contract.
 */
export const OPENUI_COMPONENTS: readonly ComponentSpec[] = [
    // containers
    { name: 'Panel', props: [{ name: 'children', type: 'nodes', required: true }, { name: 'title', type: 'string' }] },
    { name: 'Section', props: [{ name: 'children', type: 'nodes', required: true }, { name: 'title', type: 'string' }] },
    { name: 'Row', props: [{ name: 'children', type: 'nodes', required: true }, { name: 'gap', type: 'number', fallback: 8 }] },
    // atoms
    { name: 'Text', props: [{ name: 'text', type: 'string', required: true }, { name: 'tone', type: 'tone' }, { name: 'style', type: 'string', fallback: 'body' }] },
    { name: 'Badge', props: [{ name: 'text', type: 'string', required: true }, { name: 'tone', type: 'tone' }] },
    { name: 'Note', props: [{ name: 'body', type: 'string', required: true }, { name: 'title', type: 'string' }, { name: 'tone', type: 'tone', fallback: 'info' }] },
    { name: 'Button', props: [{ name: 'label', type: 'string', required: true }, { name: 'action', type: 'action' }, { name: 'style', type: 'string', fallback: 'primary' }] },
    // statements
    {
        name: 'Compare',
        props: [
            { name: 'objects', type: 'strings', required: true },
            { name: 'metrics', type: 'rows', required: true },
            { name: 'title', type: 'string' },
            dataView('compare')
        ]
    },
    {
        name: 'Trend',
        props: [
            { name: 'series', type: 'strings', required: true },
            { name: 'data', type: 'rows', required: true },
            { name: 'title', type: 'string' },
            { name: 'unit', type: 'string' },
            dataView('trend')
        ]
    },
    {
        name: 'Rank',
        props: [
            { name: 'items', type: 'rows', required: true },
            { name: 'title', type: 'string' },
            { name: 'unit', type: 'string' },
            dataView('rank')
        ]
    },
    {
        name: 'Breakdown',
        props: [
            { name: 'items', type: 'rows', required: true },
            { name: 'title', type: 'string' },
            { name: 'unit', type: 'string' },
            dataView('breakdown')
        ]
    },
    {
        name: 'Kpi',
        props: [
            { name: 'items', type: 'rows', required: true },
            { name: 'title', type: 'string' },
            dataView('kpi')
        ]
    },
    {
        name: 'Table',
        props: [
            { name: 'columns', type: 'strings', required: true },
            { name: 'rows', type: 'rows', required: true },
            { name: 'title', type: 'string' },
            { name: 'sortable', type: 'boolean', fallback: false },
            { name: 'filterable', type: 'boolean', fallback: false },
            dataView('table')
        ]
    },
    {
        name: 'Timeline',
        props: [
            { name: 'items', type: 'rows', required: true },
            { name: 'title', type: 'string' },
            dataView('timeline')
        ]
    },
    {
        name: 'Progress',
        props: [
            { name: 'items', type: 'rows', required: true },
            { name: 'title', type: 'string' },
            { name: 'value', type: 'number' },
            dataView('progress')
        ]
    }
]

export const OPENUI_ACTIONS = ['ToAssistant', 'OpenUrl', 'Set', 'Reset'] as const

export function openUiComponentNames(): string[] {
    return OPENUI_COMPONENTS.map((component) => component.name)
}

// ---------------------------------------------------------------- lexer

type Token =
    | { kind: 'ident'; text: string }
    | { kind: 'string'; text: string }
    | { kind: 'number'; value: number }
    | { kind: 'punct'; text: string }
    | { kind: 'eof'; text: '' }

class OpenUiSyntaxError extends Error {}

const PUNCT = ['==', '!=', '<=', '>=', '&&', '||', '?', ':', ',', '(', ')', '[', ']', '=', '<', '>', '+', '-', '*', '/', '%', '!']

function tokenize(line: string): Token[] {
    const tokens: Token[] = []
    let index = 0
    while (index < line.length) {
        const char = line[index]!
        if (char === ' ' || char === '\t') { index += 1; continue }
        if (char === '"' || char === "'") {
            const quote = char
            let value = ''
            index += 1
            let closed = false
            while (index < line.length) {
                const next = line[index]!
                if (next === '\\') {
                    const escape = line[index + 1]
                    if (escape === undefined) break
                    value += escape === 'n' ? '\n' : escape === 't' ? '\t' : escape
                    index += 2
                    continue
                }
                if (next === quote) { index += 1; closed = true; break }
                value += next
                index += 1
            }
            if (!closed) throw new OpenUiSyntaxError('unterminated string')
            tokens.push({ kind: 'string', text: value })
            continue
        }
        if (/[0-9]/.test(char) || (char === '.' && /[0-9]/.test(line[index + 1] ?? ''))) {
            let raw = ''
            while (index < line.length && /[0-9.]/.test(line[index]!)) { raw += line[index]!; index += 1 }
            const value = Number(raw)
            if (!Number.isFinite(value)) throw new OpenUiSyntaxError(`bad number "${raw}"`)
            tokens.push({ kind: 'number', value })
            continue
        }
        if (/[A-Za-z_$@]/.test(char)) {
            let raw = ''
            while (index < line.length && /[A-Za-z0-9_$@]/.test(line[index]!)) { raw += line[index]!; index += 1 }
            tokens.push({ kind: 'ident', text: raw })
            continue
        }
        const two = line.slice(index, index + 2)
        if (PUNCT.includes(two)) { tokens.push({ kind: 'punct', text: two }); index += 2; continue }
        if (PUNCT.includes(char)) { tokens.push({ kind: 'punct', text: char }); index += 1; continue }
        throw new OpenUiSyntaxError(`unexpected character "${char}"`)
    }
    tokens.push({ kind: 'eof', text: '' })
    return tokens
}

// ---------------------------------------------------------------- AST

export type OpenUiExpr =
    | { kind: 'literal'; value: OpenUiLiteral }
    | { kind: 'ref'; name: string }
    | { kind: 'var'; name: string }
    | { kind: 'list'; items: OpenUiExpr[] }
    | { kind: 'call'; name: string; args: OpenUiArg[]; line: number }
    | { kind: 'action'; name: string; args: OpenUiArg[]; line: number }
    | { kind: 'binary'; op: string; left: OpenUiExpr; right: OpenUiExpr }
    | { kind: 'unary'; op: string; operand: OpenUiExpr }
    | { kind: 'ternary'; test: OpenUiExpr; then: OpenUiExpr; otherwise: OpenUiExpr }

export interface OpenUiArg {
    name?: string
    value: OpenUiExpr
}

export interface OpenUiStatement {
    name: string
    expr: OpenUiExpr
    line: number
}

export interface OpenUiProgram {
    statements: Map<string, OpenUiStatement>
    issues: OpenUiIssue[]
}

class Parser {
    private index = 0
    private readonly tokens: Token[]
    readonly line: number

    constructor(tokens: Token[], line: number) {
        this.tokens = tokens
        this.line = line
    }

    private peek(offset = 0): Token {
        return this.tokens[Math.min(this.index + offset, this.tokens.length - 1)]!
    }

    private next(): Token {
        const token = this.peek()
        if (token.kind !== 'eof') this.index += 1
        return token
    }

    private accept(text: string): boolean {
        const token = this.peek()
        if (token.kind === 'punct' && token.text === text) { this.index += 1; return true }
        return false
    }

    private expect(text: string): void {
        if (!this.accept(text)) throw new OpenUiSyntaxError(`expected "${text}"`)
    }

    parseExpr(): OpenUiExpr {
        return this.parseTernary()
    }

    private parseTernary(): OpenUiExpr {
        const test = this.parseBinary(0)
        if (!this.accept('?')) return test
        const then = this.parseExpr()
        this.expect(':')
        const otherwise = this.parseExpr()
        return { kind: 'ternary', test, then, otherwise }
    }

    private static readonly LEVELS: string[][] = [
        ['||'],
        ['&&'],
        ['==', '!='],
        ['<', '<=', '>', '>='],
        ['+', '-'],
        ['*', '/', '%']
    ]

    private parseBinary(level: number): OpenUiExpr {
        if (level >= Parser.LEVELS.length) return this.parseUnary()
        let left = this.parseBinary(level + 1)
        for (;;) {
            const token = this.peek()
            if (token.kind !== 'punct' || !Parser.LEVELS[level]!.includes(token.text)) return left
            this.next()
            const right = this.parseBinary(level + 1)
            left = { kind: 'binary', op: token.text, left, right }
        }
    }

    private parseUnary(): OpenUiExpr {
        const token = this.peek()
        if (token.kind === 'punct' && (token.text === '!' || token.text === '-')) {
            this.next()
            return { kind: 'unary', op: token.text, operand: this.parseUnary() }
        }
        return this.parsePrimary()
    }

    private parsePrimary(): OpenUiExpr {
        const token = this.next()
        if (token.kind === 'string') return { kind: 'literal', value: token.text }
        if (token.kind === 'number') return { kind: 'literal', value: token.value }
        if (token.kind === 'punct') {
            if (token.text === '(') {
                const inner = this.parseExpr()
                this.expect(')')
                return inner
            }
            if (token.text === '[') {
                const items: OpenUiExpr[] = []
                if (!this.accept(']')) {
                    do {
                        items.push(this.parseExpr())
                    } while (this.accept(','))
                    this.expect(']')
                }
                return { kind: 'list', items }
            }
            throw new OpenUiSyntaxError(`unexpected "${token.text}"`)
        }
        if (token.kind === 'ident') {
            if (token.text === 'true') return { kind: 'literal', value: true }
            if (token.text === 'false') return { kind: 'literal', value: false }
            if (token.text === 'null') return { kind: 'literal', value: null }
            if (token.text.startsWith('$')) return { kind: 'var', name: token.text.slice(1) }
            if (token.text.startsWith('@')) {
                const name = token.text.slice(1)
                const args = this.accept('(') ? this.parseArgs() : []
                return { kind: 'action', name, args, line: this.line }
            }
            if (this.accept('(')) {
                const args = this.parseArgs()
                return { kind: 'call', name: token.text, args, line: this.line }
            }
            return { kind: 'ref', name: token.text }
        }
        throw new OpenUiSyntaxError('unexpected end of expression')
    }

    private parseArgs(): OpenUiArg[] {
        const args: OpenUiArg[] = []
        if (this.accept(')')) return args
        do {
            const token = this.peek()
            const after = this.peek(1)
            if (token.kind === 'ident' && after.kind === 'punct' && after.text === ':') {
                this.next()
                this.next()
                args.push({ name: token.text, value: this.parseExpr() })
            } else {
                args.push({ value: this.parseExpr() })
            }
        } while (this.accept(','))
        this.expect(')')
        return args
    }
}

/**
 * Some agents hand back the program with literal `\n` instead of real line
 * breaks. Restore them when the block has no real newline at all.
 */
export function normaliseOpenUiSource(source: string): string {
    if (source.includes('\n')) return source
    return source.replace(/\\r\\n|\\n|\\r/g, '\n').replace(/\\t/g, '\t')
}

/** Parse a whole program. Never throws; problems land in `issues`. */
export function parseOpenUi(source: string): OpenUiProgram {
    source = normaliseOpenUiSource(source)
    const statements = new Map<string, OpenUiStatement>()
    const issues: OpenUiIssue[] = []
    if (new TextEncoder().encode(source).byteLength > OPENUI_MAX_BYTES) {
        return { statements, issues: [{ code: 'parse-failed', line: 0, message: 'block exceeds size limit' }] }
    }
    const lines = source.split('\n')
    if (lines.length > OPENUI_MAX_LINES) {
        return { statements, issues: [{ code: 'parse-failed', line: 0, message: 'too many lines' }] }
    }
    lines.forEach((rawLine, index) => {
        const lineNumber = index + 1
        const line = rawLine.trim()
        if (!line) return
        const segments = splitStatements(line)
        if (segments.length === 0) {
            issues.push({ code: 'parse-failed', line: lineNumber, message: 'expected `name = expression`' })
            return
        }
        for (const segment of segments) {
            const match = /^([A-Za-z_$][A-Za-z0-9_$]*)\s*=([\s\S]*)$/.exec(segment.trim())
            if (!match) {
                issues.push({ code: 'parse-failed', line: lineNumber, message: 'expected `name = expression`' })
                continue
            }
            const name = match[1]!
            if (!/^\$?[A-Za-z_][A-Za-z0-9_]*$/.test(name)) {
                issues.push({ code: 'parse-failed', line: lineNumber, message: `bad statement name "${name}"` })
                continue
            }
            try {
                const parser = new Parser(tokenize(match[2]!), lineNumber)
                const expr = parser.parseExpr()
                statements.set(name, { name, expr, line: lineNumber })
            } catch (error) {
                const message = error instanceof Error ? error.message : 'parse failed'
                issues.push({ code: 'parse-failed', line: lineNumber, message })
            }
        }
    })
    return { statements, issues }
}

/**
 * Models often collapse a program onto one line. Split at every top-level
 * `name =` boundary so a joined program still parses; strings, brackets and
 * comparison operators are left alone.
 */
export function splitStatements(line: string): string[] {
    const starts: number[] = []
    let quote: string | null = null
    let depth = 0
    for (let index = 0; index < line.length; index += 1) {
        const char = line[index]!
        if (quote) {
            if (char === '\\') { index += 1; continue }
            if (char === quote) quote = null
            continue
        }
        if (char === '"' || char === "'") { quote = char; continue }
        if (char === '(' || char === '[') depth += 1
        else if (char === ')' || char === ']') depth -= 1
        else if (char === '=' && depth === 0) {
            const prev = line[index - 1]
            const next = line[index + 1]
            if (next === '=' || prev === '=' || prev === '!' || prev === '<' || prev === '>') continue
            let cursor = index - 1
            while (cursor >= 0 && line[cursor] === ' ') cursor -= 1
            const end = cursor + 1
            while (cursor >= 0 && /[A-Za-z0-9_$]/.test(line[cursor]!)) cursor -= 1
            const start = cursor + 1
            if (start < end) starts.push(start)
        }
    }
    if (starts.length === 0) return []
    const segments: string[] = []
    for (let index = 0; index < starts.length; index += 1) {
        const from = starts[index]!
        const to = index + 1 < starts.length ? starts[index + 1]! : line.length
        segments.push(line.slice(from, to).trim())
    }
    const head = line.slice(0, starts[0]!).trim()
    if (head) segments.unshift(head)
    return segments
}

// ---------------------------------------------------------------- evaluate

export type OpenUiState = Map<string, OpenUiLiteral | (string | number | boolean | null)[]>

export interface OpenUiEvaluation {
    root: OpenUiNode | null
    issues: OpenUiIssue[]
    state: OpenUiState
}

type Runtime = string | number | boolean | null | Runtime[] | OpenUiNode | OpenUiAction

const NODE_KINDS = new Set([
    'panel', 'section', 'row', 'text', 'badge', 'note', 'button',
    'compare', 'trend', 'rank', 'breakdown', 'kpi', 'table', 'timeline',
    'progress', 'unsupported'
])

function isNode(value: Runtime): value is OpenUiNode {
    return typeof value === 'object' && value !== null && !Array.isArray(value) &&
        NODE_KINDS.has((value as { kind?: string }).kind ?? '')
}

function isAction(value: Runtime | undefined): value is OpenUiAction {
    return typeof value === 'object' && value !== null && !Array.isArray(value) &&
        ['send', 'open', 'set', 'reset'].includes((value as { kind?: string }).kind ?? '')
}

/** 位置参数按值的形状认领 props：字符串先给 STRING/TONE/VIEW，数组再按深浅区分。 */
function propAccepts(type: PropType, value: Runtime): boolean {
    switch (type) {
        case 'string':
        case 'tone':
        case 'view':
            return typeof value === 'string'
        case 'number':
            return typeof value === 'number'
        case 'boolean':
            return typeof value === 'boolean'
        case 'action':
            return isAction(value)
        case 'nodes':
            return Array.isArray(value) && (value.length === 0 || value.every((item) => isNode(item) || (Array.isArray(item) && item.every(isNode))))
        case 'strings':
            return Array.isArray(value) && (value.length === 0 || value.every((item) => typeof item === 'string'))
        case 'rows':
            return Array.isArray(value) && (value.length === 0 || value.every((item) => Array.isArray(item)))
        default:
            return false
    }
}

class Evaluator {
    private readonly program: OpenUiProgram
    private readonly state: OpenUiState
    private readonly issues: OpenUiIssue[]
    private readonly cache = new Map<string, Runtime>()
    private readonly resolving = new Set<string>()
    private depth = 0

    constructor(program: OpenUiProgram, state: OpenUiState) {
        this.program = program
        this.state = state
        this.issues = [...program.issues]
    }

    run(): OpenUiEvaluation {
        const rootStatement = this.program.statements.get('root')
        let root: OpenUiNode | null = null
        if (rootStatement) {
            root = this.toRootNode(this.evalStatement(rootStatement), rootStatement.line)
        } else {
            const fallback = [...this.program.statements.values()].find((statement) =>
                statement.expr.kind === 'call' &&
                OPENUI_COMPONENTS.some((c) => c.name === (statement.expr as { name: string }).name)
            )
            if (fallback) {
                this.issues.push({ code: 'no-root', line: fallback.line, message: `using "${fallback.name}" as the entry` })
                root = this.toRootNode(this.evalStatement(fallback), fallback.line)
            } else {
                this.issues.push({ code: 'missing-root', line: 0, message: 'no `root = ...` statement' })
            }
        }
        return { root, issues: this.issues, state: this.state }
    }

    private toRootNode(value: Runtime, line: number): OpenUiNode | null {
        if (isNode(value)) return value
        if (Array.isArray(value)) {
            return { kind: 'panel', children: value.filter(isNode).slice(0, OPENUI_MAX_CHILDREN) }
        }
        this.issues.push({ code: 'type-mismatch', line, message: 'root must be a component' })
        return null
    }

    private evalStatement(statement: OpenUiStatement): Runtime {
        const cached = this.cache.get(statement.name)
        if (cached !== undefined) return cached
        if (this.resolving.has(statement.name)) {
            this.issues.push({ code: 'unknown-ref', line: statement.line, message: `cycle at "${statement.name}"` })
            return null
        }
        this.resolving.add(statement.name)
        const value = this.evalExpr(statement.expr)
        this.resolving.delete(statement.name)
        this.cache.set(statement.name, value)
        return value
    }

    private evalExpr(expr: OpenUiExpr): Runtime {
        if (this.depth > OPENUI_MAX_DEPTH) {
            this.issues.push({ code: 'depth-exceeded', line: 0, message: 'expression nested too deeply' })
            return null
        }
        this.depth += 1
        try {
            switch (expr.kind) {
                case 'literal':
                    return expr.value
                case 'var': {
                    const value = this.state.get(expr.name)
                    if (value === undefined) {
                        this.issues.push({ code: 'unknown-ref', line: 0, message: `undeclared $${expr.name}` })
                        return null
                    }
                    return value
                }
                case 'ref': {
                    const statement = this.program.statements.get(expr.name)
                    if (!statement) {
                        this.issues.push({ code: 'unknown-ref', line: 0, message: `unknown name "${expr.name}"` })
                        return null
                    }
                    return this.evalStatement(statement)
                }
                case 'list':
                    return expr.items.map((item) => this.evalExpr(item))
                case 'unary': {
                    const value = this.evalExpr(expr.operand)
                    if (expr.op === '!') return !truthy(value)
                    return typeof value === 'number' ? -value : null
                }
                case 'binary':
                    return applyBinary(expr.op, this.evalExpr(expr.left), this.evalExpr(expr.right))
                case 'ternary':
                    return truthy(this.evalExpr(expr.test)) ? this.evalExpr(expr.then) : this.evalExpr(expr.otherwise)
                case 'action':
                    return this.resolveAction(expr)
                case 'call':
                    return this.resolveCall(expr)
            }
        } finally {
            this.depth -= 1
        }
    }

    private resolveAction(expr: Extract<OpenUiExpr, { kind: 'action' }>): OpenUiAction | null {
        const name = expr.name
        const values = expr.args.map((arg) => this.evalExpr(arg.value))
        if (name === 'ToAssistant') {
            const message = asString(values[0])
            if (message === null) {
                this.issues.push({ code: 'missing-required', line: expr.line, message: '@ToAssistant needs a message' })
                return null
            }
            const context = asString(values[1])
            return context === null ? { kind: 'send', message } : { kind: 'send', message, context }
        }
        if (name === 'OpenUrl') {
            const url = asString(values[0])
            if (url === null || !isAllowedUrl(url)) {
                this.issues.push({ code: 'type-mismatch', line: expr.line, message: '@OpenUrl needs an http(s) or hapi url' })
                return null
            }
            return { kind: 'open', url }
        }
        if (name === 'Set') {
            const target = expr.args[0]
            if (!target || target.value.kind !== 'var') {
                this.issues.push({ code: 'type-mismatch', line: expr.line, message: '@Set needs a $variable first' })
                return null
            }
            const literal = asLiteral(values[1])
            if (literal === undefined) {
                this.issues.push({ code: 'type-mismatch', line: expr.line, message: '@Set needs a literal value' })
                return null
            }
            return { kind: 'set', name: target.value.name, value: literal }
        }
        if (name === 'Reset') {
            const names = expr.args
                .map((arg) => (arg.value.kind === 'var' ? arg.value.name : null))
                .filter((item): item is string => item !== null)
            return { kind: 'reset', names }
        }
        this.issues.push({ code: 'unknown-action', line: expr.line, message: `unknown action @${name}` })
        return null
    }

    private resolveCall(expr: Extract<OpenUiExpr, { kind: 'call' }>): Runtime {
        const spec = OPENUI_COMPONENTS.find((component) => component.name === expr.name)
        if (!spec) {
            this.issues.push({ code: 'unknown-component', line: expr.line, message: `unknown component "${expr.name}"` })
            return { kind: 'unsupported', name: expr.name, reason: 'unknown-component' }
        }
        const props = new Map<string, Runtime>()
        const positional = expr.args.filter((arg) => !arg.name)
        const named = expr.args.filter((arg) => arg.name)
        const values = positional.map((arg) => this.evalExpr(arg.value))
        const filled = new Set<string>()
        for (const value of values) {
            const hit = spec.props.find((prop) => !filled.has(prop.name) && propAccepts(prop.type, value))
            const target = hit ?? spec.props.find((prop) => !filled.has(prop.name))
            if (target) {
                props.set(target.name, value)
                filled.add(target.name)
            }
        }
        named.forEach((arg) => {
            const prop = spec.props.find((candidate) => candidate.name === arg.name)
            if (!prop) {
                this.issues.push({ code: 'excess-args', line: expr.line, message: `"${expr.name}" has no prop "${arg.name}"` })
                return
            }
            props.set(prop.name, this.evalExpr(arg.value))
        })
        if (positional.length > spec.props.length) {
            this.issues.push({ code: 'excess-args', line: expr.line, message: `"${expr.name}" takes ${spec.props.length} arguments` })
        }
        return this.buildNode(spec, props, expr.line)
    }

    private buildNode(spec: ComponentSpec, props: Map<string, Runtime>, line: number): OpenUiNode {
        const missing = spec.props.filter((prop) => prop.required && !props.has(prop.name))
        if (missing.length > 0) {
            this.issues.push({
                code: 'missing-required',
                line,
                message: `"${spec.name}" needs ${missing.map((prop) => prop.name).join(', ')}`
            })
            return { kind: 'unsupported', name: spec.name, reason: `missing-${missing[0]!.name}` }
        }
        const str = (name: string): string | undefined => {
            const value = props.get(name)
            return typeof value === 'string' ? value.slice(0, OPENUI_MAX_TEXT) : undefined
        }
        const num = (name: string, fallback: number): number => {
            const prop = spec.props.find((candidate) => candidate.name === name)
            const value = props.get(name)
            if (typeof value === 'number' && Number.isFinite(value)) return value
            return typeof prop?.fallback === 'number' ? prop.fallback : fallback
        }
        const children = (): OpenUiNode[] => {
            const value = props.get('children')
            if (!Array.isArray(value)) return []
            const nodes: OpenUiNode[] = []
            for (const item of value) {
                if (isNode(item)) nodes.push(item)
                else if (Array.isArray(item)) nodes.push(...item.filter(isNode))
                if (nodes.length >= OPENUI_MAX_CHILDREN) break
            }
            return nodes
        }
        const tone = (name: string, fallback?: OpenUiTone): OpenUiTone | undefined => {
            const value = props.get(name)
            if (typeof value === 'string' && (OPENUI_TONES as readonly string[]).includes(value)) return value as OpenUiTone
            return fallback
        }
        const strings = (name: string): string[] => {
            const value = props.get(name)
            if (!Array.isArray(value)) return []
            return value.filter((item): item is string => typeof item === 'string')
                .map((item) => item.slice(0, OPENUI_MAX_TEXT))
        }
        const cell = (value: Runtime | undefined): string => {
            if (value === null || value === undefined) return ''
            if (typeof value === 'string') return value.slice(0, OPENUI_MAX_TEXT)
            if (typeof value === 'number') return Number.isInteger(value) ? String(value) : String(Math.round(value * 100) / 100)
            if (typeof value === 'boolean') return value ? 'true' : 'false'
            return ''
        }
        const rows = (name: string): string[][] => {
            const value = props.get(name)
            if (!Array.isArray(value)) return []
            return value.map((row) => (Array.isArray(row) ? row.map(cell) : [cell(row)]))
        }
        const namedRows = (name: string): OpenUiRow[] => {
            const value = props.get(name)
            if (!Array.isArray(value)) return []
            return value.map((row) => {
                if (!Array.isArray(row)) return { label: cell(row), values: [] }
                return { label: cell(row[0]), values: row.slice(1).map(cell) }
            })
        }
        const view = (kind: string): OpenUiViewId => {
            const raw = str('view')
            const allowed = openUiViewsFor(kind)
            if (!raw || raw === 'auto') return 'auto'
            if ((allowed as readonly string[]).includes(raw)) return raw as OpenUiViewId
            this.issues.push({ code: 'unknown-view', line, message: `"${kind}" has no view "${raw}"` })
            return 'auto'
        }
        const title = str('title')
        switch (spec.name) {
            case 'Panel':
                return { kind: 'panel', title, children: children() }
            case 'Section':
                return { kind: 'section', title, children: children() }
            case 'Row':
                return { kind: 'row', gap: num('gap', 8), children: children() }
            case 'Text': {
                const style = str('style')
                const resolved: OpenUiTextStyle =
                    style === 'label' || style === 'mono' || style === 'lead' ? style : 'body'
                return { kind: 'text', text: str('text') ?? '', style: resolved, tone: tone('tone') }
            }
            case 'Badge':
                return { kind: 'badge', text: str('text') ?? '', tone: tone('tone') }
            case 'Note':
                return { kind: 'note', title: str('title'), body: str('body') ?? '', tone: tone('tone', 'info')! }
            case 'Button': {
                const action = props.get('action')
                const resolved = isAction(action) ? action : undefined
                if (action !== undefined && resolved === undefined) {
                    this.issues.push({ code: 'type-mismatch', line, message: 'Button action must be an @action' })
                }
                const style = str('style') === 'secondary' ? 'secondary' : 'primary'
                return { kind: 'button', label: str('label') ?? '', style, action: resolved }
            }
            case 'Compare':
                return { kind: 'compare', title, view: view('compare'), objects: strings('objects'), metrics: namedRows('metrics') }
            case 'Trend':
                return {
                    kind: 'trend',
                    title,
                    view: view('trend'),
                    series: strings('series'),
                    data: namedRows('data'),
                    unit: str('unit')
                }
            case 'Rank':
                return { kind: 'rank', title, view: view('rank'), items: namedRows('items'), unit: str('unit') }
            case 'Breakdown':
                return { kind: 'breakdown', title, view: view('breakdown'), items: namedRows('items'), unit: str('unit') }
            case 'Kpi':
                return { kind: 'kpi', title, view: view('kpi'), items: namedRows('items') }
            case 'Table':
                return {
                    kind: 'table',
                    title,
                    view: view('table'),
                    columns: strings('columns'),
                    rows: rows('rows'),
                    sortable: props.get('sortable') === true,
                    filterable: props.get('filterable') === true
                }
            case 'Timeline':
                return { kind: 'timeline', title, view: view('timeline'), items: namedRows('items') }
            case 'Progress': {
                const value = props.get('value')
                return {
                    kind: 'progress',
                    title,
                    view: view('progress'),
                    items: namedRows('items'),
                    value: typeof value === 'number' ? value : undefined
                }
            }
            default:
                return { kind: 'unsupported', name: spec.name, reason: 'unrendered' }
        }
    }
}

function truthy(value: Runtime): boolean {
    if (Array.isArray(value)) return value.length > 0
    return Boolean(value)
}

function asString(value: Runtime | undefined): string | null {
    return typeof value === 'string' ? value : null
}

function asLiteral(value: Runtime | undefined): OpenUiLiteral | undefined {
    if (typeof value === 'string' || typeof value === 'boolean') return value
    if (typeof value === 'number' && Number.isFinite(value)) return value
    if (value === null) return null
    return undefined
}

export function isAllowedUrl(url: string): boolean {
    if (url.length > OPENUI_MAX_URL) return false
    return /^https?:\/\//i.test(url) || /^hapi:\/\//i.test(url)
}

function applyBinary(op: string, left: Runtime, right: Runtime): Runtime {
    switch (op) {
        case '==': return JSON.stringify(left) === JSON.stringify(right)
        case '!=': return JSON.stringify(left) !== JSON.stringify(right)
        case '&&': return truthy(left) && truthy(right)
        case '||': return truthy(left) || truthy(right)
        default: break
    }
    if (typeof left !== 'number' || typeof right !== 'number') return null
    switch (op) {
        case '<': return left < right
        case '<=': return left <= right
        case '>': return left > right
        case '>=': return left >= right
        case '+': return left + right
        case '-': return left - right
        case '*': return left * right
        case '/': return right === 0 ? null : left / right
        case '%': return right === 0 ? null : left % right
        default: return null
    }
}

function asLiteralForVar(expr: OpenUiExpr): OpenUiLiteral | (string | number | boolean | null)[] {
    if (expr.kind === 'literal') return expr.value
    if (expr.kind === 'unary' && expr.op === '-' && expr.operand.kind === 'literal' && typeof expr.operand.value === 'number') {
        return -expr.operand.value
    }
    // `$list = ["a", "b"]` — 列表变量要能当参数用。
    if (expr.kind === 'list') {
        return expr.items.map((item) => {
            const value = asLiteralForVar(item)
            return Array.isArray(value) ? null : value
        })
    }
    return null
}

/** Parse + evaluate in one call. State defaults come from `$var = ...` lines. */
export function renderOpenUi(source: string, overrides?: OpenUiState): OpenUiEvaluation {
    const program = parseOpenUi(source)
    const state: OpenUiState = new Map()
    for (const [name, statement] of program.statements) {
        if (name.startsWith('$')) state.set(name.slice(1), asLiteralForVar(statement.expr))
    }
    overrides?.forEach((value, key) => state.set(key, value))
    return new Evaluator(program, state).run()
}

// ---------------------------------------------------------------- shape audit

/** A conclusion card that breaks the shape rules; `render_ui` rejects it. */
export interface OpenUiCardViolation {
    rule: 'lead-not-first' | 'lead-too-long' | 'path-in-card' | 'missing-need-line'
    detail: string
}

/** A file path or a URL inside card text: those belong in the Markdown above the card. */
const CARD_PATH_PATTERN = /(?:[A-Za-z]:\\|\/Users\/|\/home\/|https?:\/\/)/

function nodeChildren(node: OpenUiNode): OpenUiNode[] {
    const kids = (node as { children?: OpenUiNode[] }).children
    return Array.isArray(kids) ? kids : []
}

function nodeText(node: OpenUiNode): string | null {
    if (node.kind === 'text') return node.text
    if (node.kind === 'note') return node.body
    if (node.kind === 'badge') return node.text
    return null
}

function walkCard(node: OpenUiNode, out: OpenUiNode[]): void {
    out.push(node)
    for (const child of nodeChildren(node)) walkCard(child, out)
}

/**
 * Mechanical shape check for a conclusion card — a card whose content includes a
 * `lead` Text. Returns the violations; an empty array means the shape holds.
 * Cards without a lead line are ordinary openui cards and are not audited.
 *
 * This exists because a prompt line is advice: cards kept coming back as prose
 * with a frame around it. The tool refuses them instead of asking nicely.
 */
export function auditConclusionCard(root: OpenUiNode | undefined): OpenUiCardViolation[] {
    if (!root) return []
    const nodes: OpenUiNode[] = []
    walkCard(root, nodes)
    const lead = nodes.find(
        (node): node is Extract<OpenUiNode, { kind: 'text' }> => node.kind === 'text' && node.style === 'lead'
    )
    if (!lead) return []

    const violations: OpenUiCardViolation[] = []
    if (root.kind !== 'panel' || nodeChildren(root)[0] !== lead) {
        violations.push({
            rule: 'lead-not-first',
            detail: 'the lead Text must be the first child of the Panel'
        })
    }

    const sentences = lead.text.split(/[。！？!?]+/).filter((part) => part.trim().length > 0)
    if (sentences.length > 6 || lead.text.length > 220) {
        violations.push({
            rule: 'lead-too-long',
            detail: `lead is ${sentences.length} sentences / ${lead.text.length} chars; keep it to 6 sentences and 220 chars`
        })
    }

    const cardText = nodes.map(nodeText).filter((text): text is string => Boolean(text)).join('\n')
    if (CARD_PATH_PATTERN.test(cardText)) {
        violations.push({
            rule: 'path-in-card',
            detail: 'the card carries a file path or URL; those belong in the Markdown above the card'
        })
    }

    const hasNeedLine = nodes.some((node) => {
        const text = nodeText(node)
        return Boolean(text) && (text as string).trim().startsWith('需要你')
    })
    if (!hasNeedLine) {
        violations.push({
            rule: 'missing-need-line',
            detail: 'the card must carry one 需要你：… line (需要你：无 is fine)'
        })
    }

    return violations
}
