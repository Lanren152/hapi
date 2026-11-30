import { z } from 'zod'
import { MANUAL_SCHEDULE_KINDS, SCHEDULE_KINDS, isValidTimeZone } from './scheduleTime'

export const ScheduleKindSchema = z.enum(SCHEDULE_KINDS)
export const ManualScheduleKindSchema = z.enum(MANUAL_SCHEDULE_KINDS)
export const ScheduleSourceSchema = z.enum(['manual', 'windows'])

const atTimeSchema = z.string().regex(/^([01]\d|2[0-3]):[0-5]\d$/, 'atTime must be HH:MM')
const weekdaysSchema = z.string().regex(/^[1-7](,[1-7])*$/, 'weekdays must be ISO days 1..7')
const timezoneSchema = z.string().trim().min(1).refine(isValidTimeZone, 'timezone must be a valid IANA zone')
const outputPathSchema = z.string().max(1000).refine(
    (value) => /^(?:[A-Za-z]:[\\/]|\\\\|\/)/.test(value),
    'outputPath must be absolute'
).nullable().optional()

const recentOutputSchema = z.object({
    name: z.string().trim().min(1).max(300),
    modifiedAt: z.number().int().nonnegative(),
    size: z.number().int().nonnegative()
}).strict()

const followUpSchema = z.object({
    reviewBatches: z.number().int().nonnegative().optional(),
    reviewItems: z.number().int().nonnegative().optional(),
    reviewLatestAt: z.number().int().nonnegative().nullable().optional(),
    fillPending: z.number().int().nonnegative().optional(),
    fillLatestAt: z.number().int().nonnegative().nullable().optional(),
    recentOutputs: z.array(recentOutputSchema).max(5).optional()
}).strict()

const scheduleFields = {
    title: z.string().trim().min(1).max(200),
    alias: z.string().trim().min(1).max(60).nullable().optional(),
    note: z.string().max(2000).nullable().optional(),
    kind: ManualScheduleKindSchema,
    atTime: atTimeSchema.nullable().optional(),
    weekdays: weekdaysSchema.nullable().optional(),
    monthDay: z.number().int().min(1).max(31).nullable().optional(),
    intervalMs: z.number().int().positive().nullable().optional(),
    timezone: timezoneSchema,
    enabled: z.boolean().optional(),
    remindBeforeMin: z.number().int().min(0).max(1440).optional(),
    runMode: z.enum(['reminder', 'agent']).optional(),
    notifyMode: z.enum(['silent', 'failure', 'always', 'digest']).optional(),
    triggerType: z.enum(['time', 'after']).optional(),
    afterScheduleId: z.string().trim().min(1).max(200).nullable().optional(),
    prompt: z.string().trim().min(1).max(4000).nullable().optional(),
    targetSessionId: z.string().trim().min(1).max(200).nullable().optional(),
    workspace: z.string().max(1000).nullable().optional(),
    description: z.string().max(500).nullable().optional(),
    outputPath: outputPathSchema,
    validUntil: z.number().int().nullable().optional()
}

export const ScheduleCreateSchema = z.object(scheduleFields).strict()
export const SchedulePatchSchema = z.object({
    ...scheduleFields,
    // HAPI-owned parking metadata; Windows rows may also PATCH this.
    ignored: z.boolean().optional()
}).partial().strict()

const windowsFields = {
    title: z.string().trim().min(1).max(200),
    // Accepted for forward compatibility, but the collector does not own alias;
    // the store always preserves the existing user alias.
    alias: z.string().trim().min(1).max(60).nullable().optional(),
    note: z.string().max(2000).nullable().optional(),
    kind: ScheduleKindSchema,
    atTime: atTimeSchema.nullable().optional(),
    weekdays: weekdaysSchema.nullable().optional(),
    monthDay: z.number().int().min(1).max(31).nullable().optional(),
    intervalMs: z.number().int().positive().nullable().optional(),
    logonDelayMs: z.number().int().min(0).max(86_400_000).optional(),
    timezone: timezoneSchema,
    enabled: z.boolean().optional(),
    remindBeforeMin: z.number().int().min(0).max(1440).optional(),
    description: z.string().max(500).nullable().optional(),
    action: z.string().max(4000).nullable().optional(),
    taskPath: z.string().max(1000).nullable().optional(),
    taskName: z.string().max(500).nullable().optional(),
    runAllowed: z.boolean().nullable().optional(),
    followUp: followUpSchema.nullable().optional(),
    outputPath: outputPathSchema,
    lastOutputAt: z.number().int().nullable().optional(),
    lastOutputCount: z.number().int().nonnegative().nullable().optional(),
    externalId: z.string().trim().min(1).max(500),
    nextAt: z.number().int().nullable(),
    lastRunAt: z.number().int().nullable().optional(),
    lastResult: z.number().int().nullable().optional()
}

export const WindowsScheduleItemSchema = z.object(windowsFields).strict()
export const WindowsScheduleSnapshotSchema = z.object({
    items: z.array(WindowsScheduleItemSchema).max(2000)
}).strict()

export type ScheduleCreateBody = z.infer<typeof ScheduleCreateSchema>
export type SchedulePatchBody = z.infer<typeof SchedulePatchSchema>
export type WindowsScheduleItemBody = z.infer<typeof WindowsScheduleItemSchema>
