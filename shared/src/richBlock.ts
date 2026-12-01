import { z } from 'zod'

/**
 * hapi-block/v1 — structured content inside an assistant message.
 *
 * The message stays Markdown. A fenced `hapi-block` code block is parsed at
 * render time; the raw text is never replaced. Unknown or invalid blocks fall
 * back to an ordinary code block on the client.
 */

export const RICH_BLOCK_VERSION = 1
export const RICH_BLOCK_MAX_BYTES = 16 * 1024
export const RICH_BLOCK_MAX_TEXT = 500
export const RICH_BLOCK_MAX_ROWS = 50
export const RICH_BLOCK_MAX_COLUMNS = 8
export const RICH_BLOCK_MAX_ACTIONS = 4
export const RICH_BLOCK_MAX_PATH = 1024
export const RICH_BLOCK_MAX_CHART_POINTS = 12
export const RICH_BLOCK_MAX_CHART_SERIES = 4

export const RichBlockArtifactKindSchema = z.enum(['markdown', 'text', 'html'])
export const RichBlockChartTypeSchema = z.enum(['bar', 'line'])
export const RichBlockChartToneSchema = z.enum(['primary', 'danger', 'neutral'])

export const RichBlockToneSchema = z.enum([
    'neutral',
    'positive',
    'negative',
    'info',
    'warning',
    'danger',
    'success'
])

const base = {
    v: z.literal(RICH_BLOCK_VERSION),
    title: z.string().trim().max(RICH_BLOCK_MAX_TEXT).optional()
}

const metricSchema = z.object({
    ...base,
    type: z.literal('metric'),
    value: z.string().trim().min(1).max(RICH_BLOCK_MAX_TEXT),
    delta: z.string().trim().max(RICH_BLOCK_MAX_TEXT).optional(),
    tone: RichBlockToneSchema.optional()
}).strict()

const tableColumnSchema = z.object({
    key: z.string().trim().min(1).max(80),
    label: z.string().trim().min(1).max(RICH_BLOCK_MAX_TEXT),
    align: z.enum(['left', 'center', 'right']).optional()
}).strict()

const tableSchema = z.object({
    ...base,
    type: z.literal('table'),
    columns: z.array(tableColumnSchema).min(1).max(RICH_BLOCK_MAX_COLUMNS),
    rows: z.array(
        z.record(
            z.string(),
            z.union([z.string(), z.number(), z.boolean(), z.null()])
        )
    ).max(RICH_BLOCK_MAX_ROWS)
}).strict().superRefine((value, ctx) => {
    const keys = new Set(value.columns.map((column) => column.key))
    for (let index = 0; index < value.rows.length; index += 1) {
        for (const key of Object.keys(value.rows[index]!)) {
            if (!keys.has(key)) {
                ctx.addIssue({
                    code: 'custom',
                    path: ['rows', index, key],
                    message: `row key "${key}" is not a declared column`
                })
            }
        }
    }
})

const calloutSchema = z.object({
    ...base,
    type: z.literal('callout'),
    tone: RichBlockToneSchema,
    body: z.string().trim().min(1).max(RICH_BLOCK_MAX_TEXT)
}).strict()

const actionSchema = z.object({
    id: z.string().trim().min(1).max(80),
    label: z.string().trim().min(1).max(80),
    message: z.string().trim().min(1).max(RICH_BLOCK_MAX_TEXT),
    style: z.enum(['default', 'primary', 'danger']).optional()
}).strict()

const actionsSchema = z.object({
    ...base,
    type: z.literal('actions'),
    actions: z.array(actionSchema).min(1).max(RICH_BLOCK_MAX_ACTIONS)
}).strict()

const chartSeriesSchema = z.object({
    key: z.string().trim().min(1).max(80),
    label: z.string().trim().min(1).max(RICH_BLOCK_MAX_TEXT),
    tone: RichBlockChartToneSchema.optional()
}).strict()

const chartSchema = z.object({
    ...base,
    type: z.literal('chart'),
    title: z.string().trim().min(1).max(RICH_BLOCK_MAX_TEXT),
    chartType: RichBlockChartTypeSchema,
    xKey: z.string().trim().min(1).max(80),
    series: z.array(chartSeriesSchema).min(1).max(RICH_BLOCK_MAX_CHART_SERIES),
    data: z.array(
        z.record(
            z.string(),
            z.union([z.string(), z.number(), z.null()])
        )
    ).min(1).max(RICH_BLOCK_MAX_CHART_POINTS),
    unit: z.string().trim().max(20).optional()
}).strict().superRefine((value, ctx) => {
    const seriesKeys = new Set(value.series.map((series) => series.key))
    if (seriesKeys.size !== value.series.length) {
        ctx.addIssue({ code: 'custom', path: ['series'], message: 'series keys must be unique' })
    }
    if (seriesKeys.has(value.xKey)) {
        ctx.addIssue({ code: 'custom', path: ['xKey'], message: 'xKey must not be a series key' })
    }
    const allowed = new Set([value.xKey, ...seriesKeys])
    for (let index = 0; index < value.data.length; index += 1) {
        const row = value.data[index]!
        for (const key of Object.keys(row)) {
            if (!allowed.has(key)) {
                ctx.addIssue({
                    code: 'custom',
                    path: ['data', index, key],
                    message: `row key "${key}" is not an xKey or declared series`
                })
            }
        }
        const x = row[value.xKey]
        if (typeof x !== 'string' && typeof x !== 'number') {
            ctx.addIssue({
                code: 'custom',
                path: ['data', index, value.xKey],
                message: `x value "${value.xKey}" must be a string or number`
            })
        }
        for (const series of value.series) {
            const point = row[series.key]
            if (point !== undefined && point !== null && typeof point !== 'number') {
                ctx.addIssue({
                    code: 'custom',
                    path: ['data', index, series.key],
                    message: `series "${series.key}" must be numeric or null`
                })
            }
        }
    }
})

const artifactSchema = z.object({
    ...base,
    type: z.literal('artifact'),
    title: z.string().trim().min(1).max(RICH_BLOCK_MAX_TEXT),
    kind: RichBlockArtifactKindSchema,
    summary: z.string().trim().max(RICH_BLOCK_MAX_TEXT).optional(),
    path: z.string().trim().min(1).max(RICH_BLOCK_MAX_PATH)
        .refine((value) => !value.includes('\0'), 'path contains a NUL byte')
}).strict()

export const RichBlockSchema = z.discriminatedUnion('type', [
    metricSchema,
    tableSchema,
    calloutSchema,
    actionsSchema,
    chartSchema,
    artifactSchema
])

export type RichBlock = z.infer<typeof RichBlockSchema>
export type RichBlockType = RichBlock['type']
export type RichBlockTone = z.infer<typeof RichBlockToneSchema>
export type RichBlockArtifactKind = z.infer<typeof RichBlockArtifactKindSchema>
export type RichBlockChartType = z.infer<typeof RichBlockChartTypeSchema>
export type RichBlockChartTone = z.infer<typeof RichBlockChartToneSchema>

export type RichBlockParseResult =
    | { ok: true; block: RichBlock; raw: string }
    | { ok: false; error: string; raw: string }

/** Parse one fenced block body. Errors are data, not exceptions. */
export function parseRichBlock(raw: string): RichBlockParseResult {
    const trimmed = raw.trim()
    if (!trimmed) return { ok: false, error: 'empty block', raw }
    if (new TextEncoder().encode(trimmed).byteLength > RICH_BLOCK_MAX_BYTES) {
        return { ok: false, error: 'block exceeds size limit', raw }
    }
    let value: unknown
    try {
        value = JSON.parse(trimmed)
    } catch {
        return { ok: false, error: 'invalid JSON', raw }
    }
    const parsed = RichBlockSchema.safeParse(value)
    if (!parsed.success) {
        return { ok: false, error: parsed.error.issues[0]?.message ?? 'invalid block', raw }
    }
    return { ok: true, block: parsed.data, raw }
}
