import { openUiComponentNames, openUiViewsFor } from './openui'

/**
 * Model-facing contract for the ```openui fence.
 *
 * The table below is checked against the component registry in the tests, so a
 * component added to `openui.ts` cannot silently go undocumented here.
 */
interface ComponentDoc {
    name: string
    args: string
    note: string
}

const COMPONENT_DOCS: readonly ComponentDoc[] = [
    { name: 'Panel', args: 'children: node[], title?', note: 'the card itself: frame, title, action bar; one per reply' },
    { name: 'Section', args: 'children: node[], title?', note: 'divider + small heading inside a card' },
    { name: 'Row', args: 'children: node[], gap?', note: 'side by side; use it for a pair of buttons' },
    { name: 'Text', args: 'text, tone?, style?', note: 'one line of body copy; style "lead" is the card\'s conclusion' },
    { name: 'Badge', args: 'text, tone?', note: 'short status word, 2-6 chars' },
    { name: 'Note', args: 'body, title?, tone?', note: 'a takeaway or caveat with a coloured left bar' },
    { name: 'Button', args: 'label, action?, style?', note: 'primary or secondary; action is @ToAssistant or @OpenUrl' },
    { name: 'Compare', args: 'objects: string[], metrics: row[], title?, view?', note: 'N objects × M metrics; a metric row is [label, value per object…]' },
    { name: 'Trend', args: 'series: string[], data: row[], title?, unit?, view?', note: 'points over time; a data row is [x label, value per series…]' },
    { name: 'Rank', args: 'items: row[], title?, unit?, view?', note: 'ranked items; a row is [name, value]' },
    { name: 'Breakdown', args: 'items: row[], title?, unit?, view?', note: 'parts of a whole; a row is [name, value]' },
    { name: 'Kpi', args: 'items: row[], title?, view?', note: 'a few single figures; a row is [label, value, delta?, tone?]' },
    { name: 'Table', args: 'columns: string[], rows: string[][], title?, sortable?, filterable?', note: 'detail rows when columns do not fit Compare' },
    { name: 'Timeline', args: 'items: row[], title?, view?', note: 'events in order; a row is [when, what]' },
    { name: 'Progress', args: 'items: row[], title?, view?, value?', note: 'steps as [name, status], or value 0-100 for a ring' }
]

const VIEW_SUMMARY = ['compare', 'trend', 'rank', 'breakdown', 'kpi', 'table', 'timeline', 'progress']
    .map((kind) => `- ${kind} → ${openUiViewsFor(kind).join(' | ')}`)
    .join('\n')

const COMPONENT_TABLE = COMPONENT_DOCS
    .map((doc) => `- ${doc.name}(${doc.args}) — ${doc.note}`)
    .join('\n')

export const OPENUI_INSTRUCTION = [
    'HAPI clients also render ```openui fenced programs: a small line-oriented language for data cards.',
    'When a reply is mostly numbers, a comparison, a trend, a ranking, a split or a list of steps, prefer openui over hapi-block.',
    'For those answers openui replaces the hapi-block chart, metrics, table, comparison, timeline and progress types; use those only when openui cannot express the shape (heatmap, scatter, gauge, citations, details).',
    'The client chooses the shape from the data, and the user can switch shape on the card without asking again.',
    '',
    'Example:',
    '```openui',
    '$agents = ["Claude", "Codex"]',
    'cmp = Compare($agents, [["Token", "41M", "12M"], ["耗时(h)", "6.5", "3.2"]], "本周用量")',
    'trend = Trend(["Token(M)"], [["12-02", 3.1], ["12-03", 14.8], ["12-04", 4.2]], "每日 Token")',
    'note = Note("Claude 单位时间产出更高，Codex 更省 token。", "结论")',
    'root = Panel([cmp, trend, note], "Agent 对比")',
    '```',
    '',
    'Syntax:',
    '- one statement per line, `name = Component(args)`. Positional arguments follow the order listed below; `title: "…"` named arguments also work.',
    '- strings are double-quoted, arrays are [..], numbers and true/false are literal. `$name = …` assigns a variable you can reference later.',
    '- the last statement must be `root = …`. Without a root the client renders the first component.',
    '- write values the way they should read ("41M", "6.5", "12%"). The client parses them when it draws a chart.',
    '',
    'Layout:',
    '- Panel is the card. Exactly one per reply, with a short title. It owns the frame and the action bar.',
    '- Everything inside a Panel renders bare: headings, dividers and spacing do the grouping. Never nest a Panel in a Panel, and do not wrap single values in cards.',
    '',
    'Reply shape — a conclusion card closes the turn:',
    '- Any reply that reports work, a finding or numbers ends with one openui card; a one-line answer, a clarifying question or a refusal needs none.',
    '- The card is the answer, and it comes last. Markdown above it carries only what a card cannot: commands to copy, file paths, error text, a table someone reads row by row. Never restate the conclusion or the numbers in prose — if the card says it, the prose does not. A turn that only reports work needs no prose at all; anything else stays under three short lines. Order inside the card:',
    '  1. one plain-language conclusion sentence: Text("…", style: "lead");',
    '  2. the numbers that back it — Kpi, or at most one chart;',
    '  3. one line on how to read the chart, only when a chart is present;',
    '  4. Note("需要你：…") when the user must decide or do something, otherwise Text("需要你：无").',
    '- Write 4-6 complete sentences, 8 at most, each saying one thing. Plain words, no telegraph style like "3 files · 637 tests". Always cover three facts: what changed or was found, what was verified, and what the user must do.',
    '- A chart earns its place only when its shape carries the information (trend, split, gap, distribution). One or two numbers, mixed units or three points read better as a Kpi row or a sentence.',
    '- The chart title states the conclusion it proves ("Claude 用量是 Codex 的四倍"), not the topic ("Token 对比"). One main chart per card; a second chart belongs in the Markdown.',
    '- Numbers must agree across the conclusion, the chart data and the prose.',
    '- An image is evidence, not card content: openui has no image node, so never put an image URL or markdown inside the card. Put the image above the card and point at it in one plain sentence ("上面是改完的界面截图"). When the image is the deliverable, the lead line still states the conclusion and the image stays in the Markdown so its own save/share actions keep working.',
    '- A card with a lead line is audited, and render_ui refuses one whose lead is not the first row, runs past six sentences, carries a file path or URL, or has no 需要你 line. Fix it and call again; the client would otherwise draw the same broken shape.',
    '',
    'Conclusion card example:',
    '```openui',
    'head = Text("审批通知漏条的问题修好了，手机已经装上。", style: "lead")',
    'facts = Text("改了 3 个文件，跑了 637 条测试，没有新增失败。")',
    'need = Text("需要你：无")',
    'root = Panel([head, facts, need], "结论")',
    '```',
    '',
    'Components (positional order):',
    COMPONENT_TABLE,
    '',
    'Data components also take `view` to force a shape. Leave it out and the client decides from the data:',
    VIEW_SUMMARY,
    '',
    'Buttons: `Button("label", @ToAssistant("message to send"))` sends a user turn; `@OpenUrl("https://…")` opens http(s) or hapi links. Inside Row the last button is primary and the ones before it become secondary automatically — put the cancel/less-committal action first and the deciding action last.',
    '',
    'If a `render_ui` tool is available, pass the program (no fence) through it instead of writing the fence yourself: the server parses it first and returns the issues when it cannot draw, so a typo costs one retry instead of a code block on the phone.',
    '',
    'Keep it simple: an unparsable program is shown as a code block. Do not put code, commands, logs or diffs in openui — those stay in Markdown. For a decision widget (choice/confirm), a QR payload, a file card, citations or an artifact, keep using hapi-block.',
    '',
    `Component names are exactly: ${openUiComponentNames().join(', ')}. Any other name renders as a placeholder.`
].join('\n')
