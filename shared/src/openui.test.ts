import { describe, expect, test } from 'bun:test'
import {
    isAllowedUrl,
    openUiComponentNames,
    parseOpenUi,
    renderOpenUi,
    type OpenUiNode
} from './openui'

function rootOf(source: string, overrides?: Map<string, string | number | boolean | null>): OpenUiNode {
    const result = renderOpenUi(source, overrides)
    if (!result.root) throw new Error(`no root: ${JSON.stringify(result.issues)}`)
    return result.root
}

describe('openui parser', () => {
    test('reads statements, literals and comments-free lines', () => {
        const program = parseOpenUi('a = "x"\nb = 42\nc = true\n')
        expect(program.issues).toEqual([])
        expect(program.statements.size).toBe(3)
        expect(program.statements.get('b')?.expr).toEqual({ kind: 'literal', value: 42 })
    })

    test('rejects lines without an assignment and keeps the rest', () => {
        const program = parseOpenUi('junk line\nok = Text("hi")')
        expect(program.issues[0]?.code).toBe('parse-failed')
        expect(program.statements.has('ok')).toBe(true)
    })

    test('does not split on == inside an expression', () => {
        const program = parseOpenUi('x = 1 == 1')
        expect(program.statements.get('x')?.expr.kind).toBe('binary')
    })
})

describe('openui render', () => {
    test('renders a card with nested stack and text', () => {
        const root = rootOf([
            'head = Heading("本周用量")',
            'body = Text("41M tokens，命中率 92.3%", "info")',
            'root = Card([head, body], "用量")'
        ].join('\n'))
        expect(root.kind).toBe('card')
        if (root.kind !== 'card') return
        expect(root.title).toBe('用量')
        expect(root.children.map((child) => child.kind)).toEqual(['heading', 'text'])
        const text = root.children[1] as Extract<OpenUiNode, { kind: 'text' }>
        expect(text.tone).toBe('info')
    })

    test('supports named arguments and defaults', () => {
        const root = rootOf('root = Stack([Text("a")], gap: 4)')
        expect(root.kind).toBe('stack')
        if (root.kind === 'stack') expect(root.gap).toBe(4)
    })

    test('degrades an unknown component to a placeholder without dropping siblings', () => {
        const result = renderOpenUi('root = Stack([Fancy("x"), Text("ok")])')
        expect(result.root?.kind).toBe('stack')
        if (result.root?.kind !== 'stack') return
        expect(result.root.children[0]?.kind).toBe('unsupported')
        expect(result.root.children[1]?.kind).toBe('text')
        expect(result.issues.some((issue) => issue.code === 'unknown-component')).toBe(true)
    })

    test('reports missing required props instead of throwing', () => {
        const result = renderOpenUi('root = Text()')
        expect(result.root?.kind).toBe('unsupported')
        expect(result.issues.some((issue) => issue.code === 'missing-required')).toBe(true)
    })

    test('resolves $state and lets overrides win', () => {
        const source = [
            '$label = "默认"',
            'root = Badge($label)'
        ].join('\n')
        const base = rootOf(source)
        expect(base.kind === 'badge' && base.text).toBe('默认')
        const overridden = rootOf(source, new Map([['label', '已切换']]))
        expect(overridden.kind === 'badge' && overridden.text).toBe('已切换')
    })

    test('evaluates ternary from state', () => {
        const source = ['$compact = true', 'root = Text($compact ? "紧凑" : "完整")'].join('\n')
        expect(rootOf(source).kind === 'text' && (rootOf(source) as { text: string }).text).toBe('紧凑')
    })

    test('builds actions for buttons', () => {
        const root = rootOf('root = Button("看用量", @ToAssistant("打开用量统计"))')
        expect(root.kind).toBe('button')
        if (root.kind !== 'button') return
        expect(root.action).toEqual({ kind: 'send', message: '打开用量统计' })
    })

    test('drops unsafe urls and unknown actions', () => {
        const unsafe = renderOpenUi('root = Button("x", @OpenUrl("javascript:alert(1)"))')
        expect(unsafe.root?.kind).toBe('button')
        expect(unsafe.issues.some((issue) => issue.code === 'type-mismatch')).toBe(true)
        const unknown = renderOpenUi('root = Button("x", @Launch("y"))')
        expect(unknown.issues.some((issue) => issue.code === 'unknown-action')).toBe(true)
    })

    test('a program joined onto one line still parses', () => {
        const single = '$mode = "本周" head = Heading("用量总览") ' +
            'tip = Text("说明", "info") root = Card([head, tip], "本周用量")'
        const root = renderOpenUi(single).root
        expect(root?.kind).toBe('card')
        if (root?.kind !== 'card') return
        expect(root.title).toBe('本周用量')
        expect(root.children).toHaveLength(2)
    })

    test('comparison operators are not statement boundaries', () => {
        const root = renderOpenUi('a = 1 == 1 root = Badge("ok")').root
        expect(root?.kind).toBe('badge')
    })

    test('falls back to the first component when root is missing', () => {
        const result = renderOpenUi('title = Heading("hi")')
        expect(result.root?.kind).toBe('heading')
        expect(result.issues.some((issue) => issue.code === 'no-root')).toBe(true)
    })

    test('detects reference cycles', () => {
        const result = renderOpenUi('root = a\na = b\nb = a')
        expect(result.issues.some((issue) => issue.code === 'unknown-ref')).toBe(true)
    })
})

describe('openui helpers', () => {
    test('builds a table with rows and flags', () => {
        const root = rootOf(
            'root = Table(["会话", "Token"], [["开发", "18.2M"], ["压测", 1.5]], "本周", true, true)'
        )
        expect(root.kind).toBe('table')
        if (root.kind !== 'table') return
        expect(root.columns).toEqual(['会话', 'Token'])
        expect(root.rows).toEqual([['开发', '18.2M'], ['压测', '1.5']])
        expect(root.sortable).toBe(true)
        expect(root.title).toBe('本周')
    })

    test('builds a chart and rejects an unknown chart type', () => {
        const chart = rootOf('root = Chart("bar", ["Token"], [["12-02", 3.1], ["12-03", 14.8]])')
        expect(chart.kind).toBe('chart')
        if (chart.kind === 'chart') {
            expect(chart.data).toHaveLength(2)
            expect(chart.series).toEqual(['Token'])
        }
        const bad = renderOpenUi('root = Chart("donut3d", ["a"], [["x", 1]])')
        expect(bad.root?.kind).toBe('unsupported')
        expect(bad.issues.some((issue) => issue.code === 'type-mismatch')).toBe(true)
    })

    test('builds metrics from rows', () => {
        const root = rootOf('root = Metrics([["总 Token", "41M", "+12%", "neutral"], ["花费", "$4.96"]], "本周")')
        expect(root.kind).toBe('metrics')
        if (root.kind !== 'metrics') return
        expect(root.items[0]).toEqual({ label: '总 Token', value: '41M', delta: '+12%', tone: 'neutral' })
        expect(root.items[1]?.label).toBe('花费')
    })

    test('button style defaults to primary', () => {
        expect((rootOf('root = Button("a")') as { style: string }).style).toBe('primary')
        const secondary = rootOf('root = Button("b", @ToAssistant("x"), "secondary")')
        expect(secondary.kind === 'button' && secondary.style).toBe('secondary')
    })

    test('url whitelist', () => {
        expect(isAllowedUrl('https://example.com')).toBe(true)
        expect(isAllowedUrl('hapi://session/123')).toBe(true)
        expect(isAllowedUrl('javascript:alert(1)')).toBe(false)
        expect(isAllowedUrl('file:///etc/passwd')).toBe(false)
    })

    test('component catalogue is stable', () => {
        expect(openUiComponentNames()).toEqual([
            'Stack', 'Row', 'Card', 'Text', 'Heading', 'Badge', 'Callout', 'Button',
            'Table', 'Chart', 'Metric', 'Metrics'
        ])
    })
})
