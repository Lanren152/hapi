# Generative UI (`openui`)

Agents can answer with a small line-oriented program inside an ```` ```openui ````
fence. The agent declares the data and the intent, the client picks the shape
from the data, and the user can switch the shape on the card without another
model turn. The components render inline in the reply where the numbers were;
a `Panel` frame is optional and reserved for a whole deliverable.

```openui
$agents = ["Claude", "Codex"]
cmp = Compare($agents, [["Token", "41M", "12M"], ["耗时(h)", "6.5", "3.2"]], "本周用量")
trend = Trend(["Token(M)"], [["12-02", 3.1], ["12-03", 14.8], ["12-04", 4.2]], "每日 Token")
note = Note("Claude 单位时间产出更高，Codex 更省 token。", "结论")
root = Panel([cmp, trend, note], "Agent 对比")
```

Source of truth: [`shared/src/openui.ts`](../../shared/src/openui.ts) for the
contract, `android/.../ui/markdown/OpenUi.kt` for the Android node model and
`web/src/components/assistant-ui/openui-block.tsx` for the web renderer;
`shared/src/openuiPrompt.ts` holds the text agents are given.
Design rules: `android/DESIGN.md` §11.6.

## When to use it

Use `openui` for an answer that is mostly numbers: a comparison, a trend, a
ranking, a split, a few key figures, a detail table, a list of steps, or a
progress state.

Keep `hapi-block` for everything else: `choice`, `confirm`, `actions`, `qr`,
`file`, `artifact`, `citations`, `details`, and the chart types openui does not
carry (heatmap, scatter, gauge). See [Rich structured output](./rich-blocks.md).

## Syntax

- One statement per line: `name = Component(args)`. A program squeezed onto one
  line is re-split at top-level `name =` boundaries.
- A statement may also span several lines: keep brackets balanced until the
  statement ends (clients fold continuation lines). Trailing commas before `]`
  or `)` are accepted.
- Positional arguments follow the order in the table below. Named arguments
  (`title: "…"`) also work.
- Strings are double-quoted, arrays `[..]`, numbers and `true`/`false` literal.
  `$name = …` assigns a variable you can reference later.
- The last statement must be `root = …`. Without a root the client renders the
  first component.
- Values are written the way they should read (`"41M"`, `"6.5"`, `"12%"`); the
  client parses them when it draws a chart.

## Components

Three containers, four atoms, eight statements. Positional order is the order
listed.

| Component | Arguments | Purpose |
|---|---|---|
| `Panel` | `children, title?` | optional frame for a whole deliverable; at most one per reply |
| `Section` | `children, title?` | divider + small heading inside a card |
| `Row` | `children, gap?` | side by side; use it for a pair of buttons |
| `Text` | `text, tone?, style?` | one line of body copy; `lead` is the card's conclusion |
| `Badge` | `text, tone?` | short status word |
| `Note` | `body, title?, tone?` | takeaway or caveat with a coloured left bar |
| `Button` | `label, action?, style?` | `primary` / `secondary`, `@ToAssistant` / `@OpenUrl` |
| `Compare` | `objects, metrics, title?, view?` | N objects × M metrics; a metric row is `[label, value per object…]` |
| `Trend` | `series, data, title?, unit?, view?` | points over time; a data row is `[x label, value per series…]` |
| `Rank` | `items, title?, unit?, view?` | ranked items; a row is `[name, value]` |
| `Breakdown` | `items, title?, unit?, view?` | parts of a whole; a row is `[name, value]` |
| `Kpi` | `items, title?, view?` | a few figures; a row is `[label, value, delta?, tone?]` |
| `Table` | `columns, rows, title?, sortable?, filterable?` | detail rows, `rows` is `string[][]` |
| `Timeline` | `items, title?, view?` | events in order; a row is `[when, what]` |
| `Progress` | `items, title?, view?, value?` | steps as `[name, status]`, or `value` 0-100 for a ring |

Any other name renders as a placeholder; the rest of the card still renders.

## Components inline, panels on purpose

openui is not decor for prose. Insert a component where a sentence would
otherwise list related numbers, and let the surrounding Markdown explain what
happened and why.

| The reply contains | How it renders |
|---|---|
| Only prose — a conclusion, an explanation, instructions | Ordinary Markdown. No openui block at all. |
| One relation — before/after, trend, split, ranking, progress, a few rows | That component as the fence root. It draws bare, with no card frame. |
| The whole reply is one deliverable to keep, export or forward | One `Panel` with a short title and an optional one-sentence lead. |

- Pick the component by the relation, not by the count of numbers:
  before/after → `Compare` with `view: "delta"`; progress or remaining →
  `Progress`; over time → `Trend`; share of a total → `Breakdown`; ranked items
  → `Rank`; multi-row detail → `Table`; figures with no relation → `Kpi`, the
  last resort.
- Never restate a number the component already shows. The prose says what
  changed and why, not how many.
- A `Panel` explains nothing: optional one-sentence lead (≤40 characters),
  the components, and `需要你：…` only when the user must act.
- A `Panel` with a lead is audited: `render_ui` rejects one whose lead is not
  the first row, runs past six sentences or 220 characters, carries a file path
  or URL, or has no `需要你：…` line. The check lives in
  `auditConclusionCard` (`shared/src/openui.ts`) and is covered by tests.
- Images are evidence, not component content: keep them in the Markdown above
  and point at them in one sentence. openui has no image node.
- After a component renders, do not write prose that repeats it.

## Shapes

Each statement has a set of shapes it can honestly take. Pass `view` to force
one, or leave it out and the client decides from the data.

| Statement | Views | Client default |
|---|---|---|
| `Compare` | `table`, `groupedBar`, `delta` | table when ≤4 metrics and ≤3 objects, else grouped bars |
| `Trend` | `line`, `area`, `bar` | line up to 12 points, else bars |
| `Rank` | `bars`, `bar`, `table` | rank bars; table on narrow screens |
| `Breakdown` | `donut`, `stackedBar`, `table` | donut up to 6 items, else stacked bar |
| `Kpi` | `inline` | inline figures |
| `Table` | `table`, `compact` | table |
| `Timeline` | `timeline`, `steps` | timeline |
| `Progress` | `steps`, `ring` | ring when there is a single value |

Switching happens on the device: the card's view menu re-renders locally and
never re-asks the model. Compare's three shapes each stand on their own — the
grouped bars normalise per row, because a token count and an hour count share no
axis, and the delta view reports percent against the first column.

## Actions

- `@ToAssistant("message")` sends the message as the next user turn.
- `@OpenUrl("https://…")` opens http(s) or `hapi://` links; other schemes are
  dropped.
- `@Set(name, value)` / `@Reset(name)` change local card state and re-render
  without a model turn.
- Inside a `Row`, the last button is primary and the buttons before it render
  secondary — put the cancel/less-committal action first and the deciding
  action last, matching the native sheet rule.

## Reading a point

Tap a column or a line point and the chart marks it: a guide line, a ring on
each visible series, and one line of exact numbers under the axis. Tapping the
same column again clears it. The number line is an `aria-live` region, so a
screen reader announces the values instead of staying silent.

## Card actions

The Panel header is the only action row: `⋯` holds copy text, save image and
share image (the image is the card as drawn, exported at device resolution and
named after the panel title); the view menu sits next to it. Exports hide the
action row itself, so the saved image carries no buttons.

## Streaming

While the fence is still arriving the program is half-written — brackets or
quotes unbalanced, or a line ending on `=`/`(`/`[`/`,` — so the client renders a
quiet "卡片生成中…" line instead of flashing the source. A program that is
complete but invalid keeps the ordinary code block.

## Failure states

- A fence that does not parse stays a code block, so the source is readable.
- A single bad statement (unknown component, type mismatch, missing required
  argument, reference cycle) becomes a placeholder on that node; siblings render.
- Unknown `view` falls back to the client's default and reports `unknown-view`.

## Rendering surfaces

- Android: `feature/chat/blocks/OpenUiView.kt`. The chat path is the piecewise
  Markdown renderer (`ui/markdown/Markdown.kt`, `FencedCodeBlock` + the injected
  `LocalOpenUiRenderer`); `RichBlockMarkdown` covers whole-message rendering. A
  fence only appears when both paths handle `openui`.
- Web: `web/src/components/assistant-ui/openui-block.tsx`.
