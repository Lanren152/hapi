import { trimIdent } from '@/utils/trimIdent'

/**
 * Shared hapi-block authoring policy for agents whose replies are rendered by
 * HAPI clients. Keep this conservative: structured blocks are an affordance,
 * not a requirement. Invalid blocks fall back to ordinary code blocks.
 */
export const RICH_BLOCK_INSTRUCTION = trimIdent(`
    HAPI clients can render structured hapi-block/v1 fenced JSON. Use it only when it materially improves scanning; default to normal Markdown.
    Common types: metric/metrics, table, chart, callout, actions, citations, source, footnotes, qr, link, tags, details, comparison, artifact, progress, timeline, ranking.
    One block per point. Keep prose outside the block. Do not put HTML or executable code inside a block.
    Never use a block to fake a tool event. Diffs, commands, plans, approvals, file changes, and terminal output must come from real tools.
    table may add "sortable": true or "filterable": true. chart data must be numeric arrays; chartType is bar, line, pie, donut, area, stackedBar, scatter, heatmap, or gauge. metrics items may include "spark" numeric arrays.
    artifact must reference a file that really exists in the session workspace; kind is markdown, text, or html. Write the file first, then emit the block.
    Math uses a \`\`\`math or \`\`\`latex fence. Diagrams use a \`\`\`mermaid fence.
    If a render_block tool is available, call it with one block object instead of writing the raw hapi-block fence. After it succeeds, do not repeat the same JSON in your final prose.
    If unsure about fields or limits, use ordinary Markdown instead of guessing.
`)

export function withRichBlockInstruction(prompt: string, env: NodeJS.ProcessEnv = process.env): string {
    if (env.HAPI_RICH_BLOCKS === '0') return prompt
    return `${prompt}\n\n${RICH_BLOCK_INSTRUCTION}`
}
