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
    { name: 'Panel', args: 'children: node[], title?', note: 'optional frame for a whole deliverable; at most one per reply' },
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
    '- Components can stand alone in the message: a fence whose root is Compare, Trend, Table and so on draws bare, with no card frame around it. That is the default.',
    '- Panel is optional. Use it only when the whole reply is one deliverable to keep, export or forward (a report, an audit sheet, a comparison someone will come back to). Then it gets a short title and owns the frame and the action bar. Never nest a Panel in a Panel, and do not wrap a single value in one.',
    '- Nothing explains inside a Panel: its text is one conclusion line plus the components. Explanation, causes and process belong in the Markdown around the components.',
    '',
    'Reply shape — structure inline, prose around it:',
    '- Default: write ordinary Markdown. Where a sentence would list related numbers, replace that sentence with the matching component and keep the prose that explains what happened and why. Do not write the numbers in prose as well.',
    '- Pick the component by the relation between the numbers, not by their count:',
    '  - before/after, change, drop or gain → Compare with view: "delta"',
    '  - progress or remaining → Progress',
    '  - over time → Trend',
    '  - share of a total → Breakdown',
    '  - ranked items → Rank',
    '  - multi-row detail → Table',
    '  - figures with no relation between them → Kpi, the last resort',
    '- No relation and no data: no openui block at all. Plain Markdown is the correct answer; never dress prose up as a card.',
    '- A chart earns its place only when its shape carries the information (trend, split, gap, distribution). One or two numbers read better as a sentence.',
    '- The chart title states the conclusion it proves ("Claude 用量是 Codex 的四倍"), not the topic ("Token 对比"). Numbers must agree between the components and the prose.',
    '- An image is evidence, not component content: openui has no image node. Keep images in the Markdown and point at them in one sentence.',
    '',
    'When you do draw a Panel:',
    '- Optional first row: Text("…", style: "lead"), one sentence, at most 40 characters. It is a headline, not a summary; no paragraphs.',
    '- Then the components that carry the numbers, then Note("需要你：…") only when the user must decide or do something.',
    '- A Panel with a lead line is audited, and render_ui refuses one whose lead is not the first row, runs past six sentences, carries a file path or URL, or has no 需要你 line. Fix it and call again.',
    '- After rendering a card, do not write prose that restates it. Remaining prose carries only commands to copy, file paths, error text or a table someone reads row by row.',
    '',
    'Inline example (no Panel — the component replaces the numbers in the sentence):',
    '```openui',
    'root = Compare(["改前", "改后"], [["我的页空名焦点", 14, 2], ["主页空名焦点", 21, 10]], "焦点数量", "delta")',
    '```',
    '',
    'Deliverable example (the whole reply is one report; one short lead):',
    '```openui',
    'head = Text("审批通知漏条的问题修好了，手机已经装上。", style: "lead")',
    'cmp = Compare(["改前", "改后"], [["失败次数", 3, 0]], "每日通知失败", "delta")',
    'need = Text("需要你：无")',
    'root = Panel([head, cmp, need], "结论")',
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
    'Keep it simple: an unparsable program is shown as a code block. Do not put code, commands, logs or diffs in openui — those stay in Markdown. For a decision widget (choice/confirm), a QR payload, a link card, a file card, citations or an artifact, keep using hapi-block.',
    '',
    `Component names are exactly: ${openUiComponentNames().join(', ')}. Any other name renders as a placeholder.`
].join('\n')
