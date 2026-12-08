import { describe, expect, test } from 'bun:test'
import {
    auditConclusionCard,
    isAllowedUrl,
    openUiComponentNames,
    openUiViewsFor,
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
    test('reads statements and literals', () => {
        const program = parseOpenUi('a = "x"\nb = 42\nc = true')
        expect(program.issues).toEqual([])
        expect(program.statements.size).toBe(3)
        expect(program.statements.get('b')?.expr).toEqual({ kind: 'literal', value: 42 })
    })

    test('keeps the rest when one line is broken', () => {
        const program = parseOpenUi('junk line\nok = Text("hi")')
        expect(program.issues[0]?.code).toBe('parse-failed')
        expect(program.statements.has('ok')).toBe(true)
    })

    test('does not split on == inside an expression', () => {
        expect(parseOpenUi('x = 1 == 1').statements.get('x')?.expr.kind).toBe('binary')
    })

    test('a program joined onto one line still parses', () => {
        const single = 'head = Text("用量") cmp = Rank([["A", 3], ["B", 2]]) root = Panel([head, cmp], "本周")'
        const root = rootOf(single)
        expect(root.kind).toBe('panel')
        if (root.kind === 'panel') expect(root.children).toHaveLength(2)
    })
})

describe('openui statements', () => {
    test('compare keeps objects and metric rows', () => {
        const root = rootOf('root = Compare(["Claude", "Codex"], [["Token", "18.2M", "9.4M"], ["耗时", "6.5", "3.2"]])')
        expect(root.kind).toBe('compare')
        if (root.kind !== 'compare') return
        expect(root.objects).toEqual(['Claude', 'Codex'])
        expect(root.metrics[0]).toEqual({ label: 'Token', values: ['18.2M', '9.4M'] })
        expect(root.view).toBe('auto')
    })

    test('a list variable feeds a statement', () => {
        const source = '$agents = ["Claude", "Codex"]\nroot = Compare($agents, [["Token", "1", "2"]])'
        const root = rootOf(source)
        expect(root.kind).toBe('compare')
        if (root.kind === 'compare') expect(root.objects).toEqual(['Claude', 'Codex'])
    })

    test('trend keeps series and points', () => {
        const root = rootOf('root = Trend(["Token"], [["12-02", 3.1], ["12-03", 14.8]])')
        expect(root.kind).toBe('trend')
        if (root.kind !== 'trend') return
        expect(root.series).toEqual(['Token'])
        expect(root.data[1]).toEqual({ label: '12-03', values: ['14.8'] })
    })

    test('every statement accepts a view override', () => {
        const root = rootOf('root = Breakdown([["Claude", 68], ["Codex", 20]], "占比", null, "stackedBar")')
        expect(root.kind === 'breakdown' && root.view).toBe('stackedBar')
    })

    test('an unknown view falls back to auto and reports', () => {
        const result = renderOpenUi('root = Rank([["A", 1]], "排名", null, "pie")')
        expect(result.root?.kind === 'rank' && result.root.view).toBe('auto')
        expect(result.issues.some((issue) => issue.code === 'unknown-view')).toBe(true)
    })

    test('kpi, table, timeline and progress build', () => {
        expect(rootOf('root = Kpi([["总 Token", "41M", "+12%"]])').kind).toBe('kpi')
        const table = rootOf('root = Table(["会话", "Token"], [["开发", "18.2M"]], "明细", true, true)')
        expect(table.kind).toBe('table')
        if (table.kind === 'table') {
            expect(table.sortable).toBe(true)
            expect(table.rows).toEqual([['开发', '18.2M']])
        }
        const timeline = rootOf('root = Timeline([["09:02", "新建会话"], ["09:06", "定开关"]])')
        expect(timeline.kind).toBe('timeline')
        const progress = rootOf('root = Progress([["编译", "done"], ["测试", "active"]])')
        expect(progress.kind).toBe('progress')
        expect(rootOf('root = Progress([], null, 62)').kind).toBe('progress')
    })

    test('panel and section nest without extra surfaces', () => {
        const root = rootOf('root = Panel([Section([Text("a")], "分组"), Note("说明", "提示", "warning")], "标题")')
        expect(root.kind).toBe('panel')
        if (root.kind !== 'panel') return
        expect(root.title).toBe('标题')
        expect(root.children[0]?.kind).toBe('section')
        expect(root.children[1]?.kind).toBe('note')
    })
})

describe('openui runtime', () => {
    test('state and ternary drive the tree', () => {
        const source = '$compact = true\nroot = Text($compact ? "紧凑" : "完整")'
        const root = rootOf(source)
        expect(root.kind === 'text' && root.text).toBe('紧凑')
        const overridden = rootOf(source, new Map([['compact', false]]))
        expect(overridden.kind === 'text' && overridden.text).toBe('完整')
    })

    test('unknown component degrades without dropping siblings', () => {
        const result = renderOpenUi('root = Panel([Fancy("x"), Text("ok")])')
        const panel = result.root as Extract<OpenUiNode, { kind: 'panel' }>
        expect(panel.children[0]?.kind).toBe('unsupported')
        expect(panel.children[1]?.kind).toBe('text')
        expect(result.issues.some((issue) => issue.code === 'unknown-component')).toBe(true)
    })

    test('missing required props degrade to a placeholder', () => {
        const result = renderOpenUi('root = Text()')
        expect(result.root?.kind).toBe('unsupported')
        expect(result.issues.some((issue) => issue.code === 'missing-required')).toBe(true)
    })

    test('buttons carry actions and styles', () => {
        const root = rootOf('root = Button("看用量", @ToAssistant("打开用量统计"))')
        expect(root.kind).toBe('button')
        if (root.kind !== 'button') return
        expect(root.action).toEqual({ kind: 'send', message: '打开用量统计' })
        expect(root.style).toBe('primary')
        expect(rootOf('root = Button("b", @ToAssistant("x"), "secondary")').kind).toBe('button')
    })

    test('lead and label text styles survive parsing', () => {
        const lead = rootOf('root = Text("结论", style: "lead")')
        expect(lead.kind === 'text' && lead.style).toBe('lead')
        const label = rootOf('root = Text("小字", style: "label")')
        expect(label.kind === 'text' && label.style).toBe('label')
        const unknown = rootOf('root = Text("x", style: "fancy")')
        expect(unknown.kind === 'text' && unknown.style).toBe('body')
    })

    test('unsafe urls and unknown actions are dropped', () => {
        const unsafe = renderOpenUi('root = Button("x", @OpenUrl("javascript:alert(1)"))')
        expect((unsafe.root as { action?: unknown }).action).toBeUndefined()
        expect(unsafe.issues.some((issue) => issue.code === 'type-mismatch')).toBe(true)
        const unknown = renderOpenUi('root = Button("x", @Launch("y"))')
        expect(unknown.issues.some((issue) => issue.code === 'unknown-action')).toBe(true)
    })

    test('reference cycles are reported', () => {
        expect(renderOpenUi('root = a\na = b\nb = a').issues.some((issue) => issue.code === 'unknown-ref')).toBe(true)
    })

    test('falls back to the first component when root is missing', () => {
        const result = renderOpenUi('title = Text("hi")')
        expect(result.root?.kind).toBe('text')
        expect(result.issues.some((issue) => issue.code === 'no-root')).toBe(true)
    })
})

describe('openui catalogue', () => {
    test('component names are stable', () => {
        expect(openUiComponentNames()).toEqual([
            'Panel', 'Section', 'Row', 'Text', 'Badge', 'Note', 'Button',
            'Compare', 'Trend', 'Rank', 'Breakdown', 'Kpi', 'Table', 'Timeline', 'Progress'
        ])
    })

    test('each statement declares its own views', () => {
        expect(openUiViewsFor('compare')).toEqual(['table', 'groupedBar', 'delta'])
        expect(openUiViewsFor('trend')).toEqual(['line', 'area', 'bar'])
        expect(openUiViewsFor('breakdown')).toEqual(['donut', 'stackedBar', 'table'])
        expect(openUiViewsFor('panel')).toEqual([])
    })

    test('url whitelist', () => {
        expect(isAllowedUrl('https://example.com')).toBe(true)
        expect(isAllowedUrl('hapi://session/123')).toBe(true)
        expect(isAllowedUrl('javascript:alert(1)')).toBe(false)
        expect(isAllowedUrl('file:///etc/passwd')).toBe(false)
    })
})

describe('conclusion card shape audit', () => {
    const audit = (source: string) => auditConclusionCard(rootOf(source)).map((v) => v.rule)

    test('a well-formed card passes', () => {
        const source = `
head = Text("改动已经上线，手机装好了。", style: "lead")
kpi = Kpi([["测试", "637"]], "数字")
need = Text("需要你：无")
root = Panel([head, kpi, need], "结论")
`
        expect(audit(source)).toEqual([])
    })

    test('the lead has to open the panel', () => {
        const source = `
kpi = Kpi([["测试", "637"]], "数字")
head = Text("改动已经上线。", style: "lead")
need = Text("需要你：无")
root = Panel([kpi, head, need], "结论")
`
        expect(audit(source)).toEqual(['lead-not-first'])
    })

    test('a card without the need line is refused', () => {
        const source = `
head = Text("改动已经上线。", style: "lead")
root = Panel([head], "结论")
`
        expect(audit(source)).toContain('missing-need-line')
    })

    test('paths and URLs belong above the card', () => {
        const source = `
head = Text("文档整理好了。", style: "lead")
body = Text("唯一文档：/Users/someone/Desktop/note.md")
need = Text("需要你：无")
root = Panel([head, body, need], "结论")
`
        expect(audit(source)).toContain('path-in-card')
    })

    test('a lead past six sentences is refused', () => {
        const source = `
head = Text("第一句。第二句。第三句。第四句。第五句。第六句。第七句。", style: "lead")
need = Text("需要你：无")
root = Panel([head, need], "结论")
`
        expect(audit(source)).toEqual(['lead-too-long'])
    })

    test('a card without a lead is an ordinary card and is not audited', () => {
        const source = `
t = Table([["a", "b"], ["1", "2"]], "数据")
root = Panel([t], "数据")
`
        expect(audit(source)).toEqual([])
    })
})
