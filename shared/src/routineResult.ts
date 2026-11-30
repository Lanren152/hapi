import { z } from 'zod'

export const ROUTINE_RESULT_VERSION = 1
export const ROUTINE_RESULT_MAX_BYTES = 4096
export const ROUTINE_RESULT_MAX_TEXT = 60
export const ROUTINE_RESULT_MAX_DETAIL = 80

const httpUrl = z.string().url().refine(
    (value) => /^https?:\/\//i.test(value),
    'links must use http or https'
)

const RoutineReasonSchema = z.object({
    title: z.string().trim().min(1),
    detail: z.string().trim().min(1).max(ROUTINE_RESULT_MAX_DETAIL),
    tier: z.enum(['official', 'model', 'media', 'unknown'])
}).strict()

const RoutineChangeSchema = z.object({
    changed: z.boolean(),
    from: z.string().optional(),
    to: z.string().optional(),
    unit: z.string().optional(),
    summary: z.string().trim().min(1).max(ROUTINE_RESULT_MAX_TEXT)
}).strict()

const RoutineLinksSchema = z.object({
    report: httpUrl.optional(),
    board: httpUrl.optional(),
    source: httpUrl.optional()
}).strict()

const routineResultObject = z.object({
    v: z.literal(ROUTINE_RESULT_VERSION),
    kind: z.string().trim().min(1),
    title: z.string().trim().min(1),
    status: z.enum(['changed', 'unchanged', 'failed']),
    generatedAt: z.string().datetime({ offset: true }),
    conclusion: z.string().trim().min(1).max(ROUTINE_RESULT_MAX_TEXT),
    change: RoutineChangeSchema,
    reasons: z.array(RoutineReasonSchema).max(3),
    next: z.array(z.string().trim().min(1).max(ROUTINE_RESULT_MAX_TEXT)).max(3),
    links: RoutineLinksSchema,
    outcome: z.enum(['hit', 'miss', 'open']).optional()
}).strict()

function jsonByteLength(value: unknown): number {
    const encoded = JSON.stringify(value)
    if (encoded === undefined) return Number.MAX_SAFE_INTEGER
    return new TextEncoder().encode(encoded).byteLength
}

export const RoutineResultSchema = routineResultObject.refine(
    (value) => jsonByteLength(value) <= ROUTINE_RESULT_MAX_BYTES,
    { message: `routine result must be ${ROUTINE_RESULT_MAX_BYTES} bytes or smaller` }
)

export type RoutineResult = z.infer<typeof RoutineResultSchema>
export type RoutineResultReason = RoutineResult['reasons'][number]
export type RoutineResultTier = RoutineResultReason['tier']
export type RoutineResultStatus = RoutineResult['status']
