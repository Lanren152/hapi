/**
 * openui/v0.1 — a tiny line-oriented UI language for assistant messages.
 *
 * The wire contract mirrors OpenUI Lang 1.0 (https://www.openui.com): each line
 * is `name = expression`, components are called with positional or named args,
 * `$vars` hold local state, `@Actions` reach the host, and a bad node degrades
 * on its own instead of taking the whole block down.
 *
 * This file is the source of truth for the parser, the component registry and
 * the error codes. Android mirrors it in
 * `android/app/src/main/kotlin/app/hapi/companion/ui/markdown/OpenUi.kt`.
 *
 * Example:
 *   $mode = "bar"
 *   head = Heading("本周用量")
 *   body = Text("41M tokens，命中率 92.3%")
 *   root = Card([head, body])
 */

export const OPENUI_VERSION = 'openui/v0.1'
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

export type OpenUiTextStyle = 'body' | 'label' | 'mono'

export type OpenUiAction =
    | { kind: 'send'; message: string; context?: string }
    | { kind: 'open'; url: string }
    | { kind: 'set'; name: string; value: OpenUiLiteral }
    | { kind: 'reset'; names: string[] }

export type OpenUiNode =
    | { kind: 'stack'; gap: number; children: OpenUiNode[] }
    | { kind: 'row'; gap: number; children: OpenUiNode[] }
    | { kind: 'card'; title?: string; children: OpenUiNode[] }
    | { kind: 'text'; text: string; style: OpenUiTextStyle; tone?: OpenUiTone }
    | { kind: 'heading'; text: string }
    | { kind: 'badge'; text: string; tone?: OpenUiTone }
    | { kind: 'callout'; title?: string; body: string; tone: OpenUiTone }
    | {
        kind: 'button'
        label: string
        style: 'primary' | 'secondary'
        action?: OpenUiAction
    }
    | {
        kind: 'table'
        title?: string
        columns: string[]
        rows: string[][]
        sortable: boolean
        filterable: boolean
    }
    | {
        kind: 'chart'
        title?: string
        chartType: OpenUiChartType
        series: string[]
        data: string[][]
        unit?: string
    }
    | { kind: 'metric'; label?: string; value: string; delta?: string; tone?: OpenUiTone }
    | { kind: 'metrics'; title?: string; items: OpenUiMetricItem[] }
    | { kind: 'unsupported'; name: string; reason: string }

export type OpenUiChartType =
    | 'bar' | 'line' | 'pie' | 'donut' | 'area' | 'stackedBar' | 'scatter' | 'heatmap' | 'gauge'

export const OPENUI_CHART_TYPES: readonly OpenUiChartType[] = [
    'bar', 'line', 'pie', 'donut', 'area', 'stackedBar', 'scatter', 'heatmap', 'gauge'
]

export interface OpenUiMetricItem {
    label: string
    value: string
    delta?: string
    tone?: OpenUiTone
}

export type OpenUiLiteral = string | number | boolean | null

// ---------------------------------------------------------------- registry

type PropType = 'string' | 'number' | 'boolean' | 'tone' | 'nodes' | 'action' | 'strings' | 'rows' | 'metrics'

interface PropSpec {
    name: string
    type: PropType
    required?: boolean
    fallback?: OpenUiLiteral | OpenUiTextStyle
}

interface ComponentSpec {
    name: string
    props: PropSpec[]
}

const tones = (name: string): PropSpec => ({ name, type: 'tone' })

/**
 * The component catalogue. Ordering of `props` is the positional-order
 * contract: `Text("hi", "info")` maps to text, tone.
 */
export const OPENUI_COMPONENTS: readonly ComponentSpec[] = [
    {
        name: 'Stack',
        props: [
            { name: 'children', type: 'nodes', required: true },
            { name: 'gap', type: 'number', fallback: 12 }
        ]
    },
    {
        name: 'Row',
        props: [
            { name: 'children', type: 'nodes', required: true },
            { name: 'gap', type: 'number', fallback: 8 }
        ]
    },
    {
        name: 'Card',
        props: [
            { name: 'children', type: 'nodes', required: true },
            { name: 'title', type: 'string' }
        ]
    },
    { name: 'Text', props: [{ name: 'text', type: 'string', required: true }, tones('tone'), { name: 'style', type: 'string', fallback: 'body' }] },
    { name: 'Heading', props: [{ name: 'text', type: 'string', required: true }] },
    { name: 'Badge', props: [{ name: 'text', type: 'string', required: true }, tones('tone')] },
    { name: 'Callout', props: [ { name: 'body', type: 'string', required: true }, { name: 'title', type: 'string' }, tones('tone') ] },
    { name: 'Button', props: [{ name: 'label', type: 'string', required: true }, { name: 'action', type: 'action' }, { name: 'style', type: 'string', fallback: 'primary' }] },
    {
        name: 'Table',
        props: [
            { name: 'columns', type: 'strings', required: true },
            { name: 'rows', type: 'rows', required: true },
            { name: 'title', type: 'string' },
            { name: 'sortable', type: 'boolean', fallback: false },
            { name: 'filterable', type: 'boolean', fallback: false }
        ]
    },
    {
        name: 'Chart',
        props: [
            { name: 'chartType', type: 'string', required: true },
            { name: 'series', type: 'strings', required: true },
            { name: 'data', type: 'rows', required: true },
            { name: 'title', type: 'string' },
            { name: 'unit', type: 'string' }
        ]
    },
    {
        name: 'Metric',
        props: [
            { name: 'value', type: 'string', required: true },
            { name: 'label', type: 'string' },
            { name: 'delta', type: 'string' },
            tones('tone')
        ]
    },
    {
        name: 'Metrics',
        props: [
            { name: 'items', type: 'metrics', required: true },
            { name: 'title', type: 'string' }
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
            if (token.text.startsWith('$')) {
                return { kind: 'var', name: token.text.slice(1) }
            }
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
                // Last definition wins, matching the OpenUI spec.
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

export type OpenUiState = Map<string, OpenUiLiteral>

export interface OpenUiEvaluation {
    root: OpenUiNode | null
    issues: OpenUiIssue[]
    state: OpenUiState
}

type Runtime = string | number | boolean | null | OpenUiNode[] | OpenUiNode | OpenUiAction

function isNodeList(value: Runtime): value is OpenUiNode[] {
    return Array.isArray(value)
}

function isNode(value: Runtime): value is OpenUiNode {
    return typeof value === 'object' && value !== null && !Array.isArray(value) && 'kind' in value
}

function isAction(value: Runtime): value is OpenUiAction {
    return typeof value === 'object' && value !== null && !Array.isArray(value) && 'kind' in value &&
        ['send', 'open', 'set', 'reset'].includes((value as OpenUiAction).kind)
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
            const value = this.evalStatement(rootStatement)
            root = this.toRootNode(value, rootStatement.line)
        } else {
            const fallback = [...this.program.statements.values()].find((statement) =>
                statement.expr.kind === 'call' && OPENUI_COMPONENTS.some((c) => c.name === (statement.expr as { name: string }).name)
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
        if (isNodeList(value)) {
            return { kind: 'stack', gap: 12, children: value.slice(0, OPENUI_MAX_CHILDREN) }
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
                case 'binary': {
                    const left = this.evalExpr(expr.left)
                    const right = this.evalExpr(expr.right)
                    return applyBinary(expr.op, left, right)
                }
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
            const value = values[1]
            const literal = asLiteral(value)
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
        spec.props.forEach((prop, index) => {
            const arg = positional[index]
            if (arg) props.set(prop.name, this.evalExpr(arg.value))
        })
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
                else if (isNodeList(item)) nodes.push(...item)
                else if (typeof item === 'string') nodes.push({ kind: 'text', text: item, style: 'body' })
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
            return value
                .filter((item): item is string => typeof item === 'string')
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
        switch (spec.name) {
            case 'Stack':
                return { kind: 'stack', gap: num('gap', 12), children: children() }
            case 'Row':
                return { kind: 'row', gap: num('gap', 8), children: children() }
            case 'Card':
                return { kind: 'card', title: str('title'), children: children() }
            case 'Text': {
                const style = str('style')
                const resolved: OpenUiTextStyle = style === 'label' || style === 'mono' ? style : 'body'
                return { kind: 'text', text: str('text') ?? '', style: resolved, tone: tone('tone') }
            }
            case 'Heading':
                return { kind: 'heading', text: str('text') ?? '' }
            case 'Badge':
                return { kind: 'badge', text: str('text') ?? '', tone: tone('tone') }
            case 'Callout':
                return {
                    kind: 'callout',
                    body: str('body') ?? '',
                    title: str('title'),
                    tone: tone('tone', 'info')!
                }
            case 'Button': {
                const action = props.get('action')
                const resolved = isAction(action) ? action : undefined
                if (action !== undefined && resolved === undefined) {
                    this.issues.push({ code: 'type-mismatch', line, message: 'Button action must be an @action' })
                }
                const style = str('style') === 'secondary' ? 'secondary' : 'primary'
                return { kind: 'button', label: str('label') ?? '', style, action: resolved }
            }
            case 'Table':
                return {
                    kind: 'table',
                    title: str('title'),
                    columns: strings('columns'),
                    rows: rows('rows'),
                    sortable: props.get('sortable') === true,
                    filterable: props.get('filterable') === true
                }
            case 'Chart': {
                const chartType = str('chartType') ?? ''
                if (!(OPENUI_CHART_TYPES as readonly string[]).includes(chartType)) {
                    this.issues.push({ code: 'type-mismatch', line, message: `unknown chartType "${chartType}"` })
                    return { kind: 'unsupported', name: spec.name, reason: 'chartType' }
                }
                return {
                    kind: 'chart',
                    title: str('title'),
                    chartType: chartType as OpenUiChartType,
                    series: strings('series'),
                    data: rows('data'),
                    unit: str('unit')
                }
            }
            case 'Metric':
                return {
                    kind: 'metric',
                    label: str('label'),
                    value: str('value') ?? '',
                    delta: str('delta'),
                    tone: tone('tone')
                }
            case 'Metrics': {
                const items = rows('items').map((row) => {
                    const item: OpenUiMetricItem = { label: row[0] ?? '', value: row[1] ?? '' }
                    if (row[2]) item.delta = row[2]
                    const tickTone = row[3]
                    if (tickTone && (OPENUI_TONES as readonly string[]).includes(tickTone)) {
                        item.tone = tickTone as OpenUiTone
                    }
                    return item
                }).filter((item) => item.label.length > 0)
                return { kind: 'metrics', title: str('title'), items }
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
    if (/^https?:\/\//i.test(url)) return true
    if (/^hapi:\/\//i.test(url)) return true
    return false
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

function asLiteralForVar(expr: OpenUiExpr): OpenUiLiteral {
    if (expr.kind === 'literal') return expr.value
    if (expr.kind === 'unary' && expr.op === '-' && expr.operand.kind === 'literal' && typeof expr.operand.value === 'number') {
        return -expr.operand.value
    }
    return null
}
