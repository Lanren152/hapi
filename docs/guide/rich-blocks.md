# Rich structured output

This fork renders 22 structured `hapi-block/v1` types natively on Android.
Upstream chat is mostly Markdown; here the agent can emit `hapi-block/v1`
fences that become real cards, charts, tables and controls instead of code
blocks.

> For data answers — comparisons, trends, rankings, splits, figures, steps —
> prefer the [`openui`](./openui.md) channel: the client picks and switches the
> shape for the agent. Keep this card contract for decisions, files, artifacts
> and the chart types openui does not carry.

## Card triage

| Content | Use |
|---|---|
| Web page / article / repo | `link` |
| Direct-download file (APK/ZIP/PDF/image) | `file` |
| Local file | `send_file` (emits a `file` block) |
| Report inside the session workspace | `artifact` |
| Image / video / audio | `display_image` / `display_video` / `display_media` |
| 2–6 images together | `gallery` |
| QR payload | `qr` |

A bare URL or absolute path is not a card. When the link or file is the point of
the reply, give it a card; do not repeat the URL in prose.

## Block types

| Type | Use |
|---|---|
| `metric` | one key figure |
| `metrics` | several figures side by side |
| `progress` | percentage or step state |
| `timeline` | ordered stages |
| `ranking` | ranked values |
| `table` | one or more columns of rows |
| `comparison` | two or three option columns |
| `chart` | line, bar, pie, donut, area, stacked bar, scatter, heatmap, gauge |
| `callout` | one takeaway or warning |
| `actions` | up to four next-step buttons |
| `choice` | a question with 2–6 one-tap answers |
| `confirm` | destructive-action confirmation |
| `citations` / `source` / `footnotes` | references |
| `qr` | pairing or link QR |
| `link` | one link card |
| `file` | a downloadable file card (native save/share) |
| `gallery` | one to six images |
| `tags` | labels |
| `details` | long collapsible appendix |
| `artifact` | a produced file |

Any other type is invalid and the block renders as a code block. In particular
`list` does not exist: emit one `callout` per bullet, or a `table` when the rows
share fields.

## Contract (v1)

Every block MUST include `"v": 1` (exact key `v`, never `version`). All block
schemas are `.strict()`: unknown root or item fields, wrong types, or missing
required fields make the whole block invalid; clients keep raw fences as ordinary
code blocks and `render_block` rejects with a field path error.

- Calling `render_block` MCP tool: pass **one raw JSON object string** (do NOT
  wrap in ```` ```hapi-block ```` fences).
- Without `render_block`: emit a ```` ```hapi-block ```` Markdown fence
  containing valid JSON.
- Legacy compatibility note: `parseRichBlock` temporarily normalizes legacy
  `table` (`headers` + array rows), legacy `actions` (`items` + `prompt` +
  missing `id`), and legacy top-level tones (`primary` / `accent` / `default`)
  so older transcripts still render; new outputs must follow the v1 shapes below.

### Core block shapes (minimal valid JSON)

- `metric`: `{"v":1,"type":"metric","value":"12.8 亿","title":"营业收入","delta":"+18.6%","tone":"positive"}` (`value` required; `title` / `delta` / `tone` optional)
- `metrics`: `{"v":1,"type":"metrics","items":[{"label":"延迟","value":"0.65s","delta":"-55%","tone":"positive","spark":[1.4,0.9,0.65]}]}` (`items` 1–6; `label` ≤120; optional `spark` 2–12 numbers)
- `table`: `{"v":1,"type":"table","columns":[{"key":"id","label":"Name","align":"left"}],"rows":[{"id":"value"}],"sortable":true,"filterable":false}`
  - `columns` 1–8 (`key` ≤80, `label` ≤500, optional `align`: `left` | `center` | `right`).
  - `rows` 0–50 objects keyed ONLY by declared `columns[].key` (any undeclared row key fails the block); cell values must be `string | number | boolean | null`. Never use `headers` or array rows.
- `comparison`: `{"v":1,"type":"comparison","columns":["A","B"],"rows":[{"label":"延迟","values":["1.4s","0.6s"]}]}`
  - `columns` is 2–3 plain strings (≤80), unlike `table.columns`; `rows` 1–8 (`label` ≤200, `values.length === columns.length`).
- `callout`: `{"v":1,"type":"callout","tone":"info","title":"...","body":"..."}` (`tone` and `body` required; `title` optional)
- `actions`: `{"v":1,"type":"actions","actions":[{"id":"a1","label":"...","message":"...","style":"primary"}]}`
  - Root field is `actions` (1–4 items), never `items`; each item requires `id` (≤80), `label` (≤80), and `message` (≤500, never `prompt`); optional `style`: `default` | `primary` | `danger` (never `tone`).
- `choice`: `{"v":1,"type":"choice","question":"...","options":[{"id":"a","label":"...","message":"..."}],"freeText":false}`
  - `question` required (≤500); `options` 2–6, each requires `id` (≤80, unique) and `label` (≤80); `message` optional (defaults to `label`); optional `description` (≤200) and `style`: `default` | `primary`.
  - Tapping an option sends its `message` as the next user turn; the block then locks and shows "sent". Optional `freeText: true` adds an input plus send button labelled by `freeTextLabel` (≤80). At most one `choice` per reply. On Android, the locked state is derived from transcript history (the next real user message after the reply that carried the card), so scrolling the card out of view, switching sessions or reopening the chat does not make an answered card clickable again; `confirm` follows the same rule.
- `confirm`: `{"v":1,"type":"confirm","question":"...","detail":"...","confirmLabel":"...","confirmMessage":"...","cancelLabel":"...","cancelMessage":"...","danger":true}`
  - `question`, `confirmLabel` (≤80) and `confirmMessage` required; optional `detail` (≤500), `cancelLabel`, `cancelMessage`, `danger` (default `true`).
  - Use for delete, force-push, or anything sent outside. `detail` must state the irreversible consequence. Cancel renders first and takes first focus.
- `chart`: `{"v":1,"type":"chart","title":"...","chartType":"bar","xKey":"name","series":[{"key":"value","label":"Value","tone":"primary"}],"data":[{"name":"A","value":1}],"unit":"ms"}`
  - `title` required; `chartType`: `bar` | `line` | `pie` | `donut` | `area` | `stackedBar` | `scatter` | `heatmap` | `gauge`.
  - `series` 1–4 with unique `key`s (`!== xKey`); `data` 1–12 row objects allowing only `xKey` + declared `series[].key`.
  - `series` values must be `number | null`; `pie` / `donut` require exactly 1 series; `pie` / `donut` / `stackedBar` forbid negative numbers; `scatter` requires numeric `xKey`. Optional `unit` (≤20), `compact`, `min`, `max`, `annotations` (≤6 `{x, label}`).

### Remaining 13 block shapes (single-line contracts)

- `progress`: `{"v":1,"type":"progress","percent":60,"steps":[{"label":"Step 1","status":"done"}]}` — requires `percent` (0–100) or non-empty `steps` (≤8, `status`: `pending` | `active` | `done` | `error`); optional `label`, `detail`.
- `timeline`: `{"v":1,"type":"timeline","items":[{"time":"10:00","title":"...","body":"...","tone":"info"}]}` — 1–12 items; `title` ≤200 required, optional `time` ≤80, `body`, `tone`.
- `ranking`: `{"v":1,"type":"ranking","items":[{"label":"...","value":"98","delta":"+4","tone":"positive"}],"unit":"分"}` — 1–10 items; `value` is a string; `label` ≤200; optional `unit` ≤20.
- `tags`: `{"v":1,"type":"tags","items":[{"label":"Tag","tone":"info"}]}` — 1–12 objects (`label` ≤40), never a string array.
- `details`: `{"v":1,"type":"details","title":"...","body":"..."}` — both `title` (≤200) and `body` (≤2000) required.
- `artifact`: `{"v":1,"type":"artifact","title":"...","kind":"markdown","path":"reports/a.md","summary":"..."}` — `title`, `kind` (`markdown` | `text` | `html`), and `path` (≤1024, an existing file) required; optional `summary`. Artifacts are only for markdown/text/html reports: images, video, audio, PDF, APK and archives are rejected; use `display_*`, `gallery`, `file` or `send_file` instead. `render_block` snapshots a file outside the session workspace into `.hapi/artifacts/` and rewrites the card; an inline fenced block cannot, so inline artifact paths must stay inside the workspace. HTML renders as a full WebView page: JavaScript, network assets, iframes and external styles work; use absolute URLs or inline data, since relative local assets are not available on the phone.
- `qr`: `{"v":1,"type":"qr","text":"...","label":"..."}` — `text` (≤2000) required; optional `label` (≤200).
- `link`: `{"v":1,"type":"link","url":"https://...","title":"...","description":"...","site":"..."}` — `url` (`https://`, or `http://` on loopback/LAN/Tailscale/private addresses such as `100.64.0.0/10`, ≤2048) and `title` (≤200) required; optional `description`, `site` (≤80). The private-http exception exists so hub download cards work.
- `file`: `{"v":1,"type":"file","fileName":"name.ext","url":"https://...","size":1258291,"description":"..."}` — `fileName` (≤200) and `url` (same rules as `link`) required; optional `size` in bytes and `description`. Clients download the URL themselves and offer save/share, so use it for APK/archive/direct-download media instead of a `link`; local images/video/audio under the inline cap use `display_*`; use `artifact` for reports already inside the session workspace. `send_file` emits this block.
- `citations`: `{"v":1,"type":"citations","items":[{"title":"...","url":"https://...","snippet":"..."}]}` — 1–8 items; `title` (≤200) required; optional `url` (`https://` or `""`).
- `source`: `{"v":1,"type":"source","text":"...","url":"https://..."}` — `text` required; optional `url` (`https://` or `""`).
- `footnotes`: `{"v":1,"type":"footnotes","items":[{"text":"...","url":"https://..."}]}` — 1–8 items; optional `url` (`https://` or `""`).
- `gallery`: `{"v":1,"type":"gallery","items":[{"url":"https://...","alt":"...","caption":"..."}]}` — 1–6 items; `url` must be `https://` or bitmap `data:image/(png|jpe?g|gif|webp|avif);base64,` (SVG rejected); optional `alt` (≤200), `caption`.

### Tones & Limits

- Block / item `tone`: `neutral`, `positive`, `negative`, `info`, `warning`, `danger`, `success`.
- Chart `series[].tone`: `primary`, `danger`, `neutral`. Action `style`: `default`, `primary`, `danger`.
- Limits: **32 KB** max per block; general text **500** chars; short fields (`unit` **20**, `tags[].label` **40**, keys/`id`/`actions[].label`/`time`/`site`/`comparison.columns[]` **80**, `metrics[].label`/`annotations[].label` **120**, card `title` / item labels **200**); long fields (`artifact.path` **1024**, `details.body`/`qr.text` **2000**, `url` **2048**); `table` max **50 rows × 8 columns**. Split long tables. JSON must parse cleanly (no comments or trailing commas).

`shared/src/richBlock.ts` is the source of truth if this document disagrees.

## Rendering details

- **Tables** size columns from their content. When the natural width fits the
  screen, columns scale up to fill it; when it does not, the table scrolls
  horizontally instead of squeezing text into many lines. A full-screen preview
  is always available from the table header.
- **Charts** have a Y axis and a luminance-stepped series palette (first series
  darkest, later ones lighter; reversed in dark mode). Line and bar series can
  be toggled from the legend. Each data point is a separate TalkBack focus that
  reads the category and value.
- **Cards** share one surface language: a content surface with a thin border;
  tables stay transparent with the same thin border. Pending approval cards
  use a distinct warm border.
- **Action buttons** follow their count: one action takes the full width, two
  sit side by side (secondary left, primary/danger right), three or more stack
  full width. Labels longer than about six Chinese characters (or twelve other
  characters) fall back to the stacked layout instead of clipping.
- **Copy text** keeps prose, text summaries of data cards, inline code and
  fenced code. It drops Markdown images (`![...]`, reference and linked
  images), HTML `<img>` tags and `gallery` cards, collapses blank-line runs
  left by removed images, and leaves code fences unchanged. Android
  (`richBlockCopyText`) and web share the same rules.
- **Fallback** is deliberate: unknown, oversized or malformed blocks stay in the
  original Markdown stream and render as ordinary code blocks. Raw messages are
  never rewritten, so copy, quote and fork keep working.

## How the agent is guided

The CLI system prompt tells agents to pick the block shape before writing a data
answer: numbers become `metrics`, rows become `table`, series become `chart`,
stages become `timeline`, and a verdict becomes `callout`. A `render_block` MCP
tool validates the payload before sending it; invalid payloads are rejected and
the agent falls back to Markdown.

## Scope

The schema lives in `shared/src/richBlock.ts`. Android rendering is in
`android/app/src/main/kotlin/app/hapi/companion/` under `ui/markdown` and
`feature/chat/blocks`. Web rendering shares the same fixture set.
