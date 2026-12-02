# Rich structured output

This fork renders structured agent output natively on Android. Upstream chat is
mostly Markdown; here the agent can emit `hapi-block/v1` fences that become real
cards, charts, tables and controls instead of code blocks.

## Block types

| Type | Use |
|---|---|
| `metric` | one key figure |
| `metrics` | several figures side by side |
| `progress` | percentage or step state |
| `timeline` | ordered stages |
| `ranking` | ranked values |
| `table` | two or more columns of rows |
| `comparison` | two or three option columns |
| `chart` | line, bar, pie, donut, area, stacked bar, scatter, heatmap, gauge |
| `callout` | one takeaway or warning |
| `actions` | up to four next-step buttons |
| `citations` / `source` / `footnotes` | references |
| `qr` | pairing or link QR |
| `link` | one link card |
| `gallery` | two to six images |
| `tags` | labels |
| `details` | long collapsible appendix |
| `artifact` | a produced file |

## Rendering details

- **Tables** size columns from their content. When the natural width fits the
  screen, columns scale up to fill it; when it does not, the table scrolls
  horizontally instead of squeezing text into many lines. A full-screen preview
  is always available from the table header.
- **Charts** have a Y axis and a luminance-stepped series palette (first series
  darkest, later ones lighter; reversed in dark mode). Line and bar series can
  be toggled from the legend. Each data point is a separate TalkBack focus that
  reads the category and value.
- **Cards** share one surface language: a content surface plus border in normal
  mode; transparent with a thin border in reading mode. Pending approval cards
  use a distinct warm border.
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
