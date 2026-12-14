import { z } from 'zod'

/**
 * hapi-block/v1 — structured content inside an assistant message.
 *
 * The message stays Markdown. A fenced `hapi-block` code block is parsed at
 * render time; the raw text is never replaced. Unknown or invalid blocks fall
 * back to an ordinary code block on the client.
 */

export const RICH_BLOCK_VERSION = 1
export const RICH_BLOCK_MAX_BYTES = 32 * 1024
export const RICH_BLOCK_MAX_TEXT = 500
export const RICH_BLOCK_MAX_ROWS = 50
export const RICH_BLOCK_MAX_COLUMNS = 8
export const RICH_BLOCK_MAX_ACTIONS = 4
export const RICH_BLOCK_MAX_PATH = 1024
export const RICH_BLOCK_MAX_CHART_POINTS = 12
export const RICH_BLOCK_MAX_CHART_SERIES = 4
export const RICH_BLOCK_MAX_METRIC_ITEMS = 6
export const RICH_BLOCK_MAX_TIMELINE_ITEMS = 12
export const RICH_BLOCK_MAX_RANKING_ITEMS = 10
export const RICH_BLOCK_MAX_CITATIONS = 8
export const RICH_BLOCK_MAX_GALLERY_ITEMS = 6
export const RICH_BLOCK_MAX_TAGS = 12
export const RICH_BLOCK_MAX_COMPARISON_ROWS = 8
export const RICH_BLOCK_MAX_FOOTNOTES = 8
export const RICH_BLOCK_MAX_CHOICE_OPTIONS = 6

export const RichBlockArtifactKindSchema = z.enum(['markdown', 'text', 'html'])

/**
 * Artifact cards are text reports. A binary file labeled `kind: "text"` used
 * to pass the schema and render as a document card; reject obvious binary
 * extensions here so hand-written fences and the web client fail closed too.
 * Content sniffing in the CLI tool catches binaries with a misleading name.
 */
const ARTIFACT_BINARY_EXTENSIONS = new Set([
    // images
    'png', 'jpg', 'jpeg', 'gif', 'webp', 'avif', 'bmp', 'ico', 'heic', 'heif',
    'tif', 'tiff', 'svg',
    // documents, archives, packages
    'pdf', 'zip', 'apk', 'aab', '7z', 'rar', 'tar', 'gz', 'tgz', 'bz2', 'xz',
    'jar', 'doc', 'docx', 'xls', 'xlsx', 'ppt', 'pptx', 'odt', 'ods', 'odp',
    'epub', 'mobi', 'azw3',
    // audio and video
    'mp4', 'm4v', 'mov', 'webm', 'mkv', 'avi', 'flv', 'wmv', 'mpg', 'mpeg',
    'mp3', 'wav', 'm4a', 'aac', 'flac', 'ogg', 'opus', 'wma',
    // executables and disk images
    'exe', 'dll', 'so', 'dylib', 'bin', 'iso', 'dmg', 'pkg', 'deb', 'rpm', 'msi'
])

export function artifactPathLooksBinary(value: string): boolean {
    const name = value.replace(/\\/g, '/').split('/').pop() ?? ''
    const dot = name.lastIndexOf('.')
    if (dot < 0 || dot === name.length - 1) return false
    return ARTIFACT_BINARY_EXTENSIONS.has(name.slice(dot + 1).toLowerCase())
}

export const ARTIFACT_BINARY_HINT =
    'artifact is only for markdown/text/html reports; use display_image or gallery for images, ' +
    'display_video/display_media for media, file for download URLs, and send_file for local files'

export const RichBlockChartTypeSchema = z.enum([
    'bar', 'line', 'pie', 'donut', 'area', 'stackedBar', 'scatter', 'heatmap', 'gauge'
])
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

const metricItemSchema = z.object({
    label: z.string().trim().min(1).max(120),
    value: z.string().trim().min(1).max(RICH_BLOCK_MAX_TEXT),
    delta: z.string().trim().max(RICH_BLOCK_MAX_TEXT).optional(),
    tone: RichBlockToneSchema.optional(),
    spark: z.array(z.number()).min(2).max(12).optional()
}).strict()

const metricsSchema = z.object({
    ...base,
    type: z.literal('metrics'),
    items: z.array(metricItemSchema).min(1).max(RICH_BLOCK_MAX_METRIC_ITEMS)
}).strict()

const progressStepSchema = z.object({
    label: z.string().trim().min(1).max(200),
    status: z.enum(['pending', 'active', 'done', 'error'])
}).strict()

const progressSchema = z.object({
    ...base,
    type: z.literal('progress'),
    percent: z.number().min(0).max(100).optional(),
    label: z.string().trim().max(RICH_BLOCK_MAX_TEXT).optional(),
    detail: z.string().trim().max(RICH_BLOCK_MAX_TEXT).optional(),
    steps: z.array(progressStepSchema).max(8).optional()
}).strict().superRefine((value, ctx) => {
    if (value.percent === undefined && (!value.steps || value.steps.length === 0)) {
        ctx.addIssue({ code: 'custom', path: ['percent'], message: 'progress needs percent or steps' })
    }
})

const timelineItemSchema = z.object({
    time: z.string().trim().max(80).optional(),
    title: z.string().trim().min(1).max(200),
    body: z.string().trim().max(RICH_BLOCK_MAX_TEXT).optional(),
    tone: RichBlockToneSchema.optional()
}).strict()

const timelineSchema = z.object({
    ...base,
    type: z.literal('timeline'),
    items: z.array(timelineItemSchema).min(1).max(RICH_BLOCK_MAX_TIMELINE_ITEMS)
}).strict()

const rankingItemSchema = z.object({
    label: z.string().trim().min(1).max(200),
    value: z.string().trim().min(1).max(RICH_BLOCK_MAX_TEXT),
    delta: z.string().trim().max(RICH_BLOCK_MAX_TEXT).optional(),
    tone: RichBlockToneSchema.optional()
}).strict()

const rankingSchema = z.object({
    ...base,
    type: z.literal('ranking'),
    items: z.array(rankingItemSchema).min(1).max(RICH_BLOCK_MAX_RANKING_ITEMS),
    unit: z.string().trim().max(20).optional()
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
    ).max(RICH_BLOCK_MAX_ROWS),
    sortable: z.boolean().optional(),
    filterable: z.boolean().optional()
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

const choiceOptionSchema = z.object({
    id: z.string().trim().min(1).max(80),
    label: z.string().trim().min(1).max(80),
    /** 点选后发出去的话；缺省等于 label。 */
    message: z.string().trim().min(1).max(RICH_BLOCK_MAX_TEXT).optional(),
    description: z.string().trim().max(200).optional(),
    style: z.enum(['default', 'primary']).optional()
}).strict()

const choiceSchema = z.object({
    ...base,
    type: z.literal('choice'),
    question: z.string().trim().min(1).max(RICH_BLOCK_MAX_TEXT),
    options: z.array(choiceOptionSchema).min(2).max(RICH_BLOCK_MAX_CHOICE_OPTIONS),
    /** 显示自由输入框：用户想说的不在选项里。 */
    freeText: z.boolean().optional(),
    freeTextLabel: z.string().trim().max(80).optional()
}).strict().superRefine((value, ctx) => {
    const ids = new Set<string>()
    value.options.forEach((option, index) => {
        if (ids.has(option.id)) {
            ctx.addIssue({ code: 'custom', path: ['options', index, 'id'], message: 'duplicate option id' })
        }
        ids.add(option.id)
    })
})

const confirmSchema = z.object({
    ...base,
    type: z.literal('confirm'),
    question: z.string().trim().min(1).max(RICH_BLOCK_MAX_TEXT),
    detail: z.string().trim().max(RICH_BLOCK_MAX_TEXT).optional(),
    confirmLabel: z.string().trim().min(1).max(80),
    confirmMessage: z.string().trim().min(1).max(RICH_BLOCK_MAX_TEXT),
    cancelLabel: z.string().trim().max(80).optional(),
    cancelMessage: z.string().trim().max(RICH_BLOCK_MAX_TEXT).optional(),
    /** 默认 true：确认键用危险色，取消键先落焦点。 */
    danger: z.boolean().optional()
}).strict()

const citationItemSchema = z.object({
    title: z.string().trim().min(1).max(200),
    url: z.string().trim().max(2048)
        .refine((value) => value === '' || value.startsWith('https://'), 'citation url must be https')
        .optional(),
    snippet: z.string().trim().max(RICH_BLOCK_MAX_TEXT).optional()
}).strict()

const citationsSchema = z.object({
    ...base,
    type: z.literal('citations'),
    items: z.array(citationItemSchema).min(1).max(RICH_BLOCK_MAX_CITATIONS)
}).strict()

const qrSchema = z.object({
    ...base,
    type: z.literal('qr'),
    text: z.string().trim().min(1).max(2000),
    label: z.string().trim().max(200).optional()
}).strict()

// Download cards point at the hub over Loopback/LAN/Tailscale, which are
// http. Public links must still be https so a block cannot smuggle a
// cleartext external URL past the client.
const PRIVATE_HTTP_HOSTS =
    /^(localhost|127(?:\.\d{1,3}){3}|\[::1\]|10(?:\.\d{1,3}){3}|192\.168(?:\.\d{1,3}){2}|172\.(?:1[6-9]|2\d|3[01])(?:\.\d{1,3}){2}|100\.(?:6[4-9]|[7-9]\d|1[01]\d|12[0-7])(?:\.\d{1,3}){2})$/i

export function isAllowedLinkUrl(value: string): boolean {
    if (value.startsWith('https://')) return true
    if (!value.startsWith('http://')) return false
    try {
        return PRIVATE_HTTP_HOSTS.test(new URL(value).hostname)
    } catch {
        return false
    }
}

const linkSchema = z.object({
    ...base,
    type: z.literal('link'),
    url: z.string().trim().min(1).max(2048)
        .refine(isAllowedLinkUrl, 'link url must be https or a private http address'),
    title: z.string().trim().min(1).max(200),
    description: z.string().trim().max(RICH_BLOCK_MAX_TEXT).optional(),
    site: z.string().trim().max(80).optional()
}).strict()

/**
 * A file the agent handed over for download. The URL is a hub capability link
 * (7-day, Range-capable): clients download it themselves instead of opening a
 * browser, then offer save/share from the native download card.
 */
const fileSchema = z.object({
    ...base,
    type: z.literal('file'),
    url: z.string().trim().min(1).max(2048)
        .refine(isAllowedLinkUrl, 'file url must be https or a private http address'),
    fileName: z.string().trim().min(1).max(200),
    /** Byte size; clients show it in the card meta line. */
    size: z.number().int().nonnegative().optional(),
    description: z.string().trim().max(RICH_BLOCK_MAX_TEXT).optional()
}).strict()

const sourceSchema = z.object({    ...base,
    type: z.literal('source'),
    text: z.string().trim().min(1).max(RICH_BLOCK_MAX_TEXT),
    url: z.string().trim().max(2048)
        .refine((value) => value === '' || value.startsWith('https://'), 'source url must be https')
        .optional()
}).strict()

const footnoteItemSchema = z.object({
    text: z.string().trim().min(1).max(RICH_BLOCK_MAX_TEXT),
    url: z.string().trim().max(2048)
        .refine((value) => value === '' || value.startsWith('https://'), 'footnote url must be https')
        .optional()
}).strict()

const footnotesSchema = z.object({
    ...base,
    type: z.literal('footnotes'),
    items: z.array(footnoteItemSchema).min(1).max(RICH_BLOCK_MAX_FOOTNOTES)
}).strict()

const galleryItemSchema = z.object({
    url: z.string().trim().min(1).max(2048)
        .refine(
            (value) => value.startsWith('https://') || /^data:image\/(png|jpe?g|gif|webp|avif);base64,/i.test(value),
            'gallery image must be https or a bitmap data URL'
        ),
    alt: z.string().trim().max(200).optional(),
    caption: z.string().trim().max(RICH_BLOCK_MAX_TEXT).optional()
}).strict()

const gallerySchema = z.object({
    ...base,
    type: z.literal('gallery'),
    items: z.array(galleryItemSchema).min(1).max(RICH_BLOCK_MAX_GALLERY_ITEMS)
}).strict()

const tagItemSchema = z.object({
    label: z.string().trim().min(1).max(40),
    tone: RichBlockToneSchema.optional()
}).strict()

const tagsSchema = z.object({
    ...base,
    type: z.literal('tags'),
    items: z.array(tagItemSchema).min(1).max(RICH_BLOCK_MAX_TAGS)
}).strict()

const detailsSchema = z.object({
    ...base,
    type: z.literal('details'),
    title: z.string().trim().min(1).max(200),
    body: z.string().trim().min(1).max(2000)
}).strict()

const comparisonRowSchema = z.object({
    label: z.string().trim().min(1).max(200),
    values: z.array(z.string().trim().max(RICH_BLOCK_MAX_TEXT)).min(2).max(3)
}).strict()

const comparisonSchema = z.object({
    ...base,
    type: z.literal('comparison'),
    columns: z.array(z.string().trim().min(1).max(80)).min(2).max(3),
    rows: z.array(comparisonRowSchema).min(1).max(RICH_BLOCK_MAX_COMPARISON_ROWS)
}).strict().superRefine((value, ctx) => {
    for (let index = 0; index < value.rows.length; index += 1) {
        if (value.rows[index]!.values.length !== value.columns.length) {
            ctx.addIssue({
                code: 'custom',
                path: ['rows', index, 'values'],
                message: 'row values must match column count'
            })
        }
    }
})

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
    unit: z.string().trim().max(20).optional(),
    compact: z.boolean().optional(),
    min: z.number().optional(),
    max: z.number().optional(),
    annotations: z.array(z.object({
        x: z.string().trim().min(1).max(80),
        label: z.string().trim().min(1).max(120)
    }).strict()).max(6).optional()
}).strict().superRefine((value, ctx) => {
    const seriesKeys = new Set(value.series.map((series) => series.key))
    if (seriesKeys.size !== value.series.length) {
        ctx.addIssue({ code: 'custom', path: ['series'], message: 'series keys must be unique' })
    }
    if (seriesKeys.has(value.xKey)) {
        ctx.addIssue({ code: 'custom', path: ['xKey'], message: 'xKey must not be a series key' })
    }
    if ((value.chartType === 'pie' || value.chartType === 'donut') && value.series.length !== 1) {
        ctx.addIssue({ code: 'custom', path: ['series'], message: 'pie and donut need exactly one series' })
    }
    const needsNonNegative = value.chartType === 'pie'
        || value.chartType === 'donut'
        || value.chartType === 'stackedBar'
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
        if (value.chartType === 'scatter' && typeof x !== 'number') {
            ctx.addIssue({
                code: 'custom',
                path: ['data', index, value.xKey],
                message: 'scatter x values must be numeric'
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
            if (needsNonNegative && typeof point === 'number' && point < 0) {
                ctx.addIssue({
                    code: 'custom',
                    path: ['data', index, series.key],
                    message: `${value.chartType} chart values must be non-negative`
                })
            }
        }
    }
})

const artifactSchema = z.object({
    ...base,
    type: z.literal('artifact'),
    title: z.string().trim().min(1).max(RICH_BLOCK_MAX_TEXT),
    kind: RichBlockArtifactKindSchema.describe('Text report kind: markdown, text or html.'),
    summary: z.string().trim().max(RICH_BLOCK_MAX_TEXT).optional(),
    path: z.string().trim().min(1).max(RICH_BLOCK_MAX_PATH)
        .refine((value) => !value.includes('\0'), 'path contains a NUL byte')
        .refine((value) => !artifactPathLooksBinary(value), ARTIFACT_BINARY_HINT)
        .describe('Existing markdown/text/html report path; images, media and binaries are rejected.')
}).strict()

export const RichBlockSchema = z.discriminatedUnion('type', [
    metricSchema,
    metricsSchema,
    progressSchema,
    timelineSchema,
    rankingSchema,
    tableSchema,
    calloutSchema,
    actionsSchema,
    choiceSchema,
    confirmSchema,
    citationsSchema,
    qrSchema,
    linkSchema,
    fileSchema,
    sourceSchema,
    footnotesSchema,
    gallerySchema,
    tagsSchema,
    detailsSchema,
    comparisonSchema,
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

/**
 * Accept the two legacy mistakes agents keep making (2026-12-05): a table
 * written with "headers" + array rows, and an actions block written with
 * "items" + "prompt". Both are normalised into the contract shape before
 * validation, so old messages still render. Anything else stays strict.
 */
const LEGACY_TONES: Record<string, RichBlockTone> = {
    primary: 'info',
    accent: 'info',
    default: 'neutral'
}

function normaliseLegacyRichBlock(value: unknown): unknown {
    if (value === null || typeof value !== 'object' || Array.isArray(value)) return value
    const block = { ...(value as Record<string, unknown>) }
    if (typeof block.tone === 'string' && LEGACY_TONES[block.tone]) {
        block.tone = LEGACY_TONES[block.tone]
    }
    if (block.type === 'actions') {
        const raw = block.actions ?? block.items
        if (Array.isArray(raw)) {
            block.actions = raw.map((item, index) => {
                if (item === null || typeof item !== 'object' || Array.isArray(item)) return item
                const next = { ...(item as Record<string, unknown>) }
                if (next.message === undefined && typeof next.prompt === 'string') next.message = next.prompt
                delete next.prompt
                if (next.id === undefined) next.id = `action-${index + 1}`
                return next
            })
            delete block.items
        }
    }
    if (block.type === 'table') {
        if (!Array.isArray(block.columns) && Array.isArray(block.headers)) {
            block.columns = block.headers.map((header, index) => ({
                key: `c${index}`,
                label: typeof header === 'string' ? header : String(header ?? '')
            }))
            delete block.headers
        }
        if (Array.isArray(block.rows) && Array.isArray(block.columns)) {
            const keys = block.columns.map((column) =>
                column !== null && typeof column === 'object'
                    ? String((column as Record<string, unknown>).key ?? '')
                    : ''
            )
            block.rows = block.rows.map((row) => {
                if (!Array.isArray(row)) return row
                const cells: Record<string, unknown> = {}
                keys.forEach((key, index) => {
                    cells[key] = row[index] ?? ''
                })
                return cells
            })
        }
    }
    return block
}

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
    const parsed = RichBlockSchema.safeParse(normaliseLegacyRichBlock(value))
    if (!parsed.success) {
        const issue = parsed.error.issues[0]
        const issuePath = issue?.path?.length ? `${issue.path.join('.')}: ` : ''
        return { ok: false, error: issue ? `${issuePath}${issue.message}` : 'invalid block', raw }
    }
    return { ok: true, block: parsed.data, raw }
}
