import { OPENUI_INSTRUCTION } from '@hapi/protocol/openuiPrompt'
import { trimIdent } from '@/utils/trimIdent'

/**
 * Shared hapi-block authoring policy for agents whose replies are rendered by
 * HAPI clients. Keep this conservative: structured blocks are an affordance,
 * not a requirement. Invalid blocks fall back to ordinary code blocks.
 */
export const RICH_BLOCK_INSTRUCTION = trimIdent(`
    HAPI clients render two structured channels: \`\`\`openui programs and hapi-block/v1 fenced JSON. A reply that lists related numbers only as a run-on sentence is wrong — give the relation an openui component rendered inline (the openui instruction below says which one). Keep hapi-block for the shapes openui cannot express: a decision (choice/confirm), a QR payload, a clickable link, a file to download, an artifact report, citations, gallery, tags, details, heatmap/scatter/gauge charts, or a long appendix.

    A bare URL in prose is a missed card. If the URL is the point of the message, give it a card: a web page/article/repo uses link; a direct-download file (APK/ZIP/PDF/image) uses file; a local file uses send_file. Never leave a bare URL or absolute path as the only content when a card can carry it.

    Keep prose, explanation and real code in Markdown. A rough chart with a stated source beats no chart.

    Use a hapi-block for these shapes (everything else with structure belongs in openui):
    - a decision the turn needs: choice or confirm
    - sources, quotes, references: citations, source, footnotes
    - a QR payload: qr
    - a clickable web page/article/repo: link
    - a direct-download file (APK/ZIP/PDF/image): file; a local file: send_file
    - a produced markdown/text/html report: artifact
    - 2-6 images shown together: gallery
    - keywords or categories: tags
    - a long appendix: details
    - heatmap, scatter or gauge charts

    Never wrap prose lists, module breakdowns, or comparison tables in a \`\`\`text fence. Never draw tables or diagrams with ASCII characters. Never put real code, commands, logs, or diffs inside a structured block. Never use a block to fake a tool event.

    Card triage: web page/article/repo -> link; direct-download file URL (APK/ZIP/PDF/image) -> file; local file -> send_file; workspace report -> artifact; images/video/audio -> display_*; 2-6 images -> gallery; QR -> qr. Bare URL or bare absolute path is not a card.

    Types: metric, metrics, progress, timeline, ranking, table, callout, actions, choice, confirm, citations, qr, link, file, source, footnotes, gallery, tags, details, comparison, chart, artifact.
    Any other type is invalid and renders as raw JSON. \`list\` does not exist — a plain bullet list is one \`callout\` per item, or a \`table\` when the rows share fields.
    Every block MUST include "v":1 (never "version").
    Tones: callout, metric, metrics, timeline and ranking items accept "tone": neutral, positive, negative, info, warning, danger or success. Chart series accept "tone": primary, danger or neutral. Action items accept "style": default, primary or danger. Any other tone, and any unknown field, makes the whole block invalid and it falls back to a code block.
    Field names are part of the contract. Minimal shapes:
    - table: {"v":1,"type":"table","columns":[{"key":"id","label":"Name"}],"rows":[{"id":"value"}]} — rows are objects keyed ONLY by column key (never arrays, no "headers", cell values string|number|boolean|null).
    - comparison: {"v":1,"type":"comparison","columns":["A","B"],"rows":[{"label":"Latency","values":["1s","0.5s"]}]} — columns is 2-3 strings, not objects.
    - metrics: {"v":1,"type":"metrics","items":[{"label":"...","value":"...","delta":"...","tone":"positive"}]} — 1-6 items (optional "spark": 2-12 numbers).
    - callout: {"v":1,"type":"callout","tone":"info","title":"...","body":"..."}
    - actions: {"v":1,"type":"actions","actions":[{"id":"a1","label":"...","message":"text sent when tapped"}]} — root key is "actions" (1-4), not "items"; each button carries "id" and "message", not "prompt".
    - choice: {"v":1,"type":"choice","question":"what you need decided","options":[{"id":"a","label":"short label","message":"what to send when picked"}]} — 2-6 options, ids unique, message optional (defaults to label); add "freeText": true when the user may want to type something else.
    - confirm: {"v":1,"type":"confirm","question":"what is about to happen","detail":"irreversible consequence","confirmLabel":"...","confirmMessage":"what to send","cancelLabel":"取消","cancelMessage":"cancel, do nothing"} — use for destructive or external actions; the cancel button gets first focus, so never make confirm the only sane option.

    Use choice only when the turn genuinely needs a decision and the options are short (label <= 80 chars). One choice block per reply at most. Use confirm for delete, force-push, send-to-outside or any irreversible step, and say the consequence in detail. Do not use choice for small talk or to repeat options already in prose. When a choice or confirm is tapped the client sends its message as the next user turn; do not ask again for the same decision.
    - chart: {"v":1,"type":"chart","title":"...","chartType":"bar","xKey":"name","series":[{"key":"value","label":"Value"}],"data":[{"name":"A","value":1}]}
    - metric: {"v":1,"type":"metric","title":"...","value":"..."}
    Limits: whole block <=32 KB; general text <=500 chars (short IDs/keys/action labels <=80, tags <=40, unit <=20; details.body/qr.text <=2000); table <=50 rows and <=8 columns. Split long tables into several blocks. The JSON must parse: escape inner double quotes, use no trailing commas and no comments.
    One block per point. Keep prose outside the block. Do not put HTML or executable code inside a block.
    table may add "sortable": true or "filterable": true. chart data is 1-12 row objects with numeric series values (pie/donut: 1 non-negative series; scatter: numeric xKey); chartType is bar, line, pie, donut, area, stackedBar, scatter, heatmap, or gauge. metrics items may include "spark" numeric arrays (2-12).
    artifact is ONLY for markdown/text/html reports. Never use artifact for images, video, audio, PDF, APK or archives; images use display_image or gallery, media use display_video/display_media, download URLs use file, and local files use send_file. It must reference an existing file; render_block snapshots a file outside the session workspace into .hapi/artifacts/ and rewrites the card, while an inline fence cannot, so keep inline artifact paths inside the workspace. kind is markdown, text, or html. HTML artifacts render as a full WebView page: JavaScript, network assets, iframes and external styles work, so use absolute URLs or inline data; relative local assets are not available on the phone. Write the file first, then emit the block.
    file: {"v":1,"type":"file","fileName":"name.ext","url":"https://...","size":1258291,"description":"..."} — use for any direct-download URL (APK/ZIP/PDF/image), not only hub links; fileName required, size optional. For a local file use send_file; for a web page use link.
    link: {"v":1,"type":"link","url":"https://...","title":"...","description":"...","site":"..."} — use for a web page/article/repo; title and url required.
    Math uses a \`\`\`math or \`\`\`latex fence. Diagrams use a \`\`\`mermaid fence.
    If a render_block tool is available, call it with the raw JSON object string and no fence (the "no markdown fence" rule applies to the tool argument only). When you write the block into the reply yourself, wrap it in a \`\`\`hapi-block fence — a bare JSON object in the message is shown to the user as plain text, never as a card. Full field contract: C:/hapi-pub/docs/guide/rich-blocks.md. After render_block succeeds, do not repeat the same JSON in your final prose.
    If unsure about fields or limits, use ordinary Markdown instead of guessing.
`)

export function withRichBlockInstruction(prompt: string, env: NodeJS.ProcessEnv = process.env): string {
    if (env.HAPI_RICH_BLOCKS === '0') return prompt
    return `${prompt}\n\n${RICH_BLOCK_INSTRUCTION}\n\n${OPENUI_INSTRUCTION}`
}
