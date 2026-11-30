/**
 * MCP surface for schedules/routines (hub-wide, not session-attached).
 * Use this from agent conversations instead of editing hub SQLite directly.
 */

import { z } from 'zod'
import { SessionJobError, type HubClientOptions } from '@/modules/sessionJob/sessionJob'
import {
    createSchedule,
    createScheduleCommand,
    deleteSchedule,
    listSchedules,
    resolveSchedule,
    restoreSchedule,
    runSchedule,
    updateSchedule,
    type Schedule,
    type ScheduleWriteInput
} from './schedule'

export const SCHEDULE_TOOL_NAME = 'schedule'

export const SCHEDULE_TOOL_DESCRIPTION = [
    'List or change the user\'s HAPI schedules/routines (daily/weekly/monthly/interval reminders or agent routines).',
    'Use this when the user asks to add, edit, pause, delete, inspect, or run a schedule.',
    'Do NOT edit the hub database or schedule files directly.',
    'Call action=list first to confirm the schedule id; repeat a delete or pause back to the user before doing it.',
    'Windows rows are read-only mirrors: enable/disable/run queue a command for the PC collector.',
    'Use ignore/unignore to park or restore a row in the list; restore undoes a manual soft delete.',
    'Use retime with atTime (and weekdays/monthDay for weekly/monthly) to change when a routine runs; Windows rows queue a command.',
    'To change the human-facing display name, use alias — do NOT change title. title is the technical/original task name.',
    'Agent routines (runMode=agent) need prompt and targetSessionId; reminders only need timing fields.',
    'Times are local wall-clock HH:MM; timezone defaults to the CLI/hub local IANA zone.'
].join(' ')

export const scheduleInputSchema = z.object({
    action: z.enum(['list', 'create', 'update', 'delete', 'run', 'enable', 'disable', 'ignore', 'unignore', 'restore', 'retime']).describe(
        'list=show schedules; create/update/delete/run/enable/disable/ignore/unignore/restore/retime change one schedule'
    ),
    id: z.string().trim().min(1).optional().describe('Schedule id (or alias for run/enable/disable/ignore/unignore); required for update/delete/run/enable/disable/ignore/unignore/restore/retime'),
    title: z.string().trim().min(1).max(200).optional().describe('Technical/original task name; prefer alias for display names'),
    alias: z.string().trim().min(1).max(60).optional().describe('Human-facing display name; use this instead of changing title'),
    kind: z.enum(['daily', 'weekly', 'monthly', 'interval']).optional(),
    atTime: z.string().trim().optional().describe('HH:MM local wall-clock'),
    weekdays: z.string().trim().optional().describe('ISO weekdays, e.g. 1,3,5 (1=Mon)'),
    monthDay: z.number().int().min(1).max(31).optional(),
    intervalMs: z.number().int().positive().optional(),
    runMode: z.enum(['reminder', 'agent']).optional(),
    prompt: z.string().trim().min(1).max(4000).optional(),
    targetSessionId: z.string().trim().min(1).max(200).optional(),
    description: z.string().max(500).optional(),
    outputPath: z.string().max(1000).optional().describe('Absolute output directory for agent routines'),
    enabled: z.boolean().optional(),
    timezone: z.string().trim().min(1).optional().describe('IANA zone; defaults to CLI local zone')
})

export type ScheduleToolArgs = z.infer<typeof scheduleInputSchema>

function writeInput(args: ScheduleToolArgs): ScheduleWriteInput {
    return {
        ...(args.title !== undefined ? { title: args.title } : {}),
        ...(args.alias !== undefined ? { alias: args.alias } : {}),
        ...(args.kind !== undefined ? { kind: args.kind } : {}),
        ...(args.atTime !== undefined ? { atTime: args.atTime } : {}),
        ...(args.weekdays !== undefined ? { weekdays: args.weekdays } : {}),
        ...(args.monthDay !== undefined ? { monthDay: args.monthDay } : {}),
        ...(args.intervalMs !== undefined ? { intervalMs: args.intervalMs } : {}),
        ...(args.runMode !== undefined ? { runMode: args.runMode } : {}),
        ...(args.prompt !== undefined ? { prompt: args.prompt } : {}),
        ...(args.targetSessionId !== undefined ? { targetSessionId: args.targetSessionId } : {}),
        ...(args.description !== undefined ? { description: args.description } : {}),
        ...(args.outputPath !== undefined ? { outputPath: args.outputPath } : {}),
        ...(args.enabled !== undefined ? { enabled: args.enabled } : {}),
        ...(args.timezone !== undefined ? { timezone: args.timezone } : {})
    }
}

function parseRetimeWeekdays(value: string | undefined): number[] | undefined {
    if (value === undefined) return undefined
    const days = value.split(',').map((part) => Number(part.trim()))
    if (days.length === 0 || days.some((day) => !Number.isInteger(day) || day < 1 || day > 7)) {
        throw new Error('weekdays must be ISO days 1..7, e.g. 1,3,5')
    }
    return [...new Set(days)].sort((a, b) => a - b)
}

function formatSchedule(schedule: Schedule): string {
    const next = schedule.nextAt != null ? new Date(schedule.nextAt).toISOString() : '—'
    const name = schedule.alias ? `${schedule.alias} (${schedule.title})` : schedule.title
    return `${schedule.id} | ${name} | ${schedule.kind}/${schedule.runMode} | ${schedule.enabled ? 'on' : 'off'} | next ${next}`
}

export async function handleScheduleTool(
    args: ScheduleToolArgs,
    options: HubClientOptions = {}
): Promise<{ text: string; isError: boolean }> {
    try {
        if (args.action === 'list') {
            const result = await listSchedules(options)
            // Parked rows stay out of the default list; the App shows them in
            // its own "已收纳" scope.
            const visible = result.schedules.filter((schedule) => !schedule.ignored)
            if (visible.length === 0) return { text: 'no schedules', isError: false }
            return { text: visible.map(formatSchedule).join('\n'), isError: false }
        }

        if (args.action === 'create') {
            if (!args.title) return { text: 'create requires title', isError: true }
            if (!args.kind) return { text: 'create requires kind', isError: true }
            const schedule = await createSchedule(options, {
                ...writeInput(args),
                title: args.title,
                kind: args.kind
            })
            return { text: `created ${formatSchedule(schedule)}`, isError: false }
        }

        if (!args.id) {
            return { text: `${args.action} requires id; call action=list first`, isError: true }
        }

        if (args.action === 'update') {
            const schedule = await updateSchedule(options, args.id, writeInput(args))
            return { text: `updated ${formatSchedule(schedule)}`, isError: false }
        }

        if (args.action === 'delete') {
            await deleteSchedule(options, args.id)
            return { text: `deleted ${args.id}`, isError: false }
        }

        if (args.action === 'restore') {
            // Deleted rows are absent from the list, so fall back to the raw
            // argument as an id when alias resolution finds nothing.
            let targetId = args.id
            try {
                targetId = (await resolveSchedule(options, targetId)).id
            } catch (error) {
                if (!(error instanceof SessionJobError) || error.code !== 'not_found') throw error
            }
            const restored = await restoreSchedule(options, targetId)
            return { text: `restored ${formatSchedule(restored)}`, isError: false }
        }

        const schedule = await resolveSchedule(options, args.id)

        if (args.action === 'retime') {
            if (!args.atTime) return { text: 'retime requires atTime (HH:MM)', isError: true }
            const weekdays = parseRetimeWeekdays(args.weekdays)
            if (schedule.source === 'windows') {
                const { command } = await createScheduleCommand(options, schedule.id, 'retime', {
                    atTime: args.atTime,
                    ...(weekdays !== undefined ? { weekdays } : {}),
                    ...(args.monthDay !== undefined ? { monthDay: args.monthDay } : {})
                })
                return {
                    text: `queued retime ${command.id} ${command.status}`,
                    isError: false
                }
            }
            const updated = await updateSchedule(options, schedule.id, {
                atTime: args.atTime,
                ...(args.weekdays !== undefined ? { weekdays: args.weekdays } : {}),
                ...(args.monthDay !== undefined ? { monthDay: args.monthDay } : {})
            })
            return { text: `retimed ${formatSchedule(updated)}`, isError: false }
        }

        if (args.action === 'ignore' || args.action === 'unignore') {
            const updated = await updateSchedule(options, schedule.id, {
                ignored: args.action === 'ignore'
            })
            return {
                text: `${args.action === 'ignore' ? 'ignored' : 'unignored'} ${formatSchedule(updated)}`,
                isError: false
            }
        }

        if (args.action === 'enable' || args.action === 'disable') {
            if (schedule.source === 'windows') {
                const { command } = await createScheduleCommand(options, schedule.id, args.action)
                return {
                    text: `queued ${command.action} ${command.id} ${command.status}`,
                    isError: false
                }
            }
            const updated = await updateSchedule(options, schedule.id, {
                enabled: args.action === 'enable'
            })
            return {
                text: `${args.action === 'enable' ? 'enabled' : 'disabled'} ${formatSchedule(updated)}`,
                isError: false
            }
        }

        if (schedule.source === 'windows') {
            const { command } = await createScheduleCommand(options, schedule.id, 'run')
            return {
                text: `queued run ${command.id} ${command.status}`,
                isError: false
            }
        }
        const run = await runSchedule(options, schedule.id)
        return { text: `run ${run.id} ${run.status}`, isError: false }
    } catch (error) {
        return {
            text: error instanceof Error ? error.message : String(error),
            isError: true
        }
    }
}
