import chalk from 'chalk'
import { initializeToken } from '@/ui/tokenInit'
import {
    SessionJobError,
    exitCodeForSessionJobError
} from '@/modules/sessionJob/sessionJob'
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
    type ScheduleKind,
    type ScheduleWriteInput
} from '@/modules/schedule/schedule'
import type { CommandDefinition } from './types'

export type ParsedScheduleArgs = {
    help: boolean
    json: boolean
    action?: 'list' | 'create' | 'update' | 'delete' | 'run' | 'enable' | 'disable' | 'ignore' | 'unignore' | 'restore' | 'retime'
    id?: string
    title?: string
    alias?: string
    kind?: ScheduleKind
    at?: string
    weekdays?: string
    monthDay?: number
    intervalMs?: number
    runMode?: 'reminder' | 'agent'
    prompt?: string
    session?: string
    description?: string
    output?: string
    enabled?: boolean
}

function showHelp(): void {
    console.log(`
${chalk.bold('hapi schedule')} - Manage HAPI schedules/routines

${chalk.bold('Usage:')}
  hapi schedule list [--json]
  hapi schedule create --title <t> --kind daily|weekly|monthly|interval --at HH:MM [options]
  hapi schedule update <id> [options]
  hapi schedule delete <id>
  hapi schedule run <id|alias>
  hapi schedule enable <id|alias>
  hapi schedule disable <id|alias>
  hapi schedule ignore <id|alias>
  hapi schedule unignore <id|alias>
  hapi schedule restore <id|alias>
  hapi schedule retime <id|alias> --at HH:MM [--weekdays 1,3,5] [--month-day N]

${chalk.bold('Options:')}
  --alias <text>          human-facing display name (max 60 chars; keep title as the technical/original name)
  --at HH:MM              local wall-clock time
  --weekdays 1,3,5        ISO weekdays (1=Mon..7=Sun)
  --month-day N           1..31 (short months use the last day)
  --interval-ms N         interval schedules
  --run-mode reminder|agent
  --prompt <text>         agent routine instruction
  --session <id>          agent routine target session (existing, same namespace)
  --description <text>
  --output <path>         absolute output directory for agent routines
  --enabled true|false
  --json                  print the raw hub response

${chalk.bold('Notes:')}
  Windows rows are read-only mirrors; run/enable/disable/retime queue a command for the PC collector.
  ignore/unignore parks a row out of the list and silences its reminders.
  restore undoes a manual soft delete by id (deleted aliases cannot be resolved).
  Uses HAPI_API_URL + CLI_API_TOKEN or ~/.hapi/settings.json (same login as hapi job).
  Times are wall-clock in the hub's local IANA timezone by default.
`)
}

function parseBool(flag: string, value: string | undefined): boolean {
    if (value === 'true' || value === '1' || value === 'yes') return true
    if (value === 'false' || value === '0' || value === 'no') return false
    throw new SessionJobError('bad_args', `${flag} must be true|false`)
}

function parseIntValue(flag: string, value: string | undefined): number {
    if (value === undefined) throw new SessionJobError('bad_args', `${flag} requires a value`)
    const parsed = Number(value)
    if (!Number.isFinite(parsed) || !Number.isInteger(parsed)) {
        throw new SessionJobError('bad_args', `${flag} must be an integer`)
    }
    return parsed
}

function parseRetimeWeekdays(value: string | undefined): number[] | undefined {
    if (value === undefined) return undefined
    const days = value.split(',').map((part) => Number(part.trim()))
    if (days.length === 0 || days.some((day) => !Number.isInteger(day) || day < 1 || day > 7)) {
        throw new SessionJobError('bad_args', '--weekdays must be ISO days 1..7, e.g. 1,3,5')
    }
    return [...new Set(days)].sort((a, b) => a - b)
}

function takeValue(args: string[], index: number, flag: string): [string, number] {
    const value = args[index]
    if (value === undefined || value.startsWith('--')) {
        throw new SessionJobError('bad_args', `${flag} requires a value`)
    }
    return [value, index + 1]
}

export function parseScheduleArgs(args: string[]): ParsedScheduleArgs {
    const result: ParsedScheduleArgs = { help: false, json: false }
    const positional: string[] = []

    for (let i = 0; i < args.length;) {
        const arg = args[i]!
        if (arg === '--help' || arg === '-h') {
            result.help = true
            i += 1
            continue
        }
        if (arg === '--json') {
            result.json = true
            i += 1
            continue
        }
        if (!arg.startsWith('--')) {
            positional.push(arg)
            i += 1
            continue
        }

        const equals = arg.indexOf('=')
        const flag = equals >= 0 ? arg.slice(0, equals) : arg
        let value = equals >= 0 ? arg.slice(equals + 1) : undefined
        let next = i + 1
        if (value === undefined && flag !== '--json') {
            [value, next] = takeValue(args, i + 1, flag)
        }

        switch (flag) {
            case '--title':
                result.title = value
                break
            case '--alias':
                result.alias = value
                break
            case '--kind': {
                if (value !== 'daily' && value !== 'weekly' && value !== 'monthly' && value !== 'interval') {
                    throw new SessionJobError('bad_args', '--kind must be daily|weekly|monthly|interval')
                }
                result.kind = value
                break
            }
            case '--at':
                result.at = value
                break
            case '--weekdays':
                result.weekdays = value
                break
            case '--month-day':
                result.monthDay = parseIntValue(flag, value)
                break
            case '--interval-ms':
                result.intervalMs = parseIntValue(flag, value)
                break
            case '--run-mode':
                if (value !== 'reminder' && value !== 'agent') {
                    throw new SessionJobError('bad_args', '--run-mode must be reminder|agent')
                }
                result.runMode = value
                break
            case '--prompt':
                result.prompt = value
                break
            case '--session':
                result.session = value
                break
            case '--description':
                result.description = value
                break
            case '--output':
                result.output = value
                break
            case '--enabled':
                result.enabled = parseBool(flag, value)
                break
            default:
                throw new SessionJobError('bad_args', `unknown flag ${flag}`)
        }
        i = next
    }

    const action = positional[0]
    if (action !== undefined) {
        if (action !== 'list' && action !== 'create' && action !== 'update' && action !== 'delete'
            && action !== 'run' && action !== 'enable' && action !== 'disable'
            && action !== 'ignore' && action !== 'unignore' && action !== 'restore'
            && action !== 'retime') {
            throw new SessionJobError('bad_args', `unknown action ${action}; usage: hapi schedule list|create|update|delete|run|enable|disable|ignore|unignore|restore|retime`)
        }
        result.action = action
    }
    result.id = positional[1]

    if (positional.length > 2) {
        throw new SessionJobError('bad_args', 'too many positional arguments')
    }
    if (result.action === 'list' && result.id) {
        throw new SessionJobError('bad_args', 'list does not take an id')
    }
    if ((result.action === 'update' || result.action === 'delete' || result.action === 'run'
        || result.action === 'enable' || result.action === 'disable'
        || result.action === 'ignore' || result.action === 'unignore' || result.action === 'restore'
        || result.action === 'retime') && !result.id) {
        throw new SessionJobError('bad_args', `${result.action} requires an id or alias`)
    }
    if (result.action === 'retime' && !result.at) {
        throw new SessionJobError('bad_args', 'retime requires --at HH:MM')
    }
    if (result.action === 'create') {
        if (!result.title) throw new SessionJobError('bad_args', 'create requires --title')
        if (!result.kind) throw new SessionJobError('bad_args', 'create requires --kind')
    }
    return result
}

function writeInput(parsed: ParsedScheduleArgs): ScheduleWriteInput {
    return {
        ...(parsed.title !== undefined ? { title: parsed.title } : {}),
        ...(parsed.alias !== undefined ? { alias: parsed.alias } : {}),
        ...(parsed.kind !== undefined ? { kind: parsed.kind } : {}),
        ...(parsed.at !== undefined ? { atTime: parsed.at } : {}),
        ...(parsed.weekdays !== undefined ? { weekdays: parsed.weekdays } : {}),
        ...(parsed.monthDay !== undefined ? { monthDay: parsed.monthDay } : {}),
        ...(parsed.intervalMs !== undefined ? { intervalMs: parsed.intervalMs } : {}),
        ...(parsed.runMode !== undefined ? { runMode: parsed.runMode } : {}),
        ...(parsed.prompt !== undefined ? { prompt: parsed.prompt } : {}),
        ...(parsed.session !== undefined ? { targetSessionId: parsed.session } : {}),
        ...(parsed.description !== undefined ? { description: parsed.description } : {}),
        ...(parsed.output !== undefined ? { outputPath: parsed.output } : {}),
        ...(parsed.enabled !== undefined ? { enabled: parsed.enabled } : {})
    }
}

function formatScheduleLine(schedule: Schedule): string {
    const next = schedule.nextAt != null ? new Date(schedule.nextAt).toLocaleString() : '—'
    return `${schedule.id}  ${schedule.title}  ${schedule.kind}/${schedule.runMode}  ${schedule.enabled ? 'on' : 'off'}  next=${next}`
}

export async function handleScheduleCommand(args: string[]): Promise<void> {
    const parsed = parseScheduleArgs(args)
    if (parsed.help || !parsed.action) {
        showHelp()
        if (!parsed.action && !parsed.help) {
            throw new SessionJobError('bad_args', 'missing action; usage: hapi schedule list|create|update|delete|run|enable|disable|ignore|unignore|restore')
        }
        return
    }

    await initializeToken()

    if (parsed.action === 'list') {
        const result = await listSchedules()
        // Parked rows stay out of the default CLI list; App has its own scope.
        const visible = result.schedules.filter((schedule) => !schedule.ignored)
        if (parsed.json) {
            console.log(JSON.stringify({ ...result, schedules: visible }, null, 2))
            return
        }
        if (visible.length === 0) {
            console.log('(no schedules)')
            return
        }
        for (const schedule of visible) {
            console.log(formatScheduleLine(schedule))
        }
        return
    }

    if (parsed.action === 'create') {
        const schedule = await createSchedule({}, {
            ...writeInput(parsed),
            title: parsed.title!,
            kind: parsed.kind!
        })
        if (parsed.json) {
            console.log(JSON.stringify({ schedule }, null, 2))
            return
        }
        console.log(`created ${schedule.id} ${schedule.title}`)
        return
    }

    if (parsed.action === 'update') {
        const schedule = await updateSchedule({}, parsed.id!, writeInput(parsed))
        if (parsed.json) {
            console.log(JSON.stringify({ schedule }, null, 2))
            return
        }
        console.log(`updated ${schedule.id} ${schedule.title}`)
        return
    }

    if (parsed.action === 'delete') {
        await deleteSchedule({}, parsed.id!)
        if (parsed.json) {
            console.log(JSON.stringify({ ok: true }, null, 2))
            return
        }
        console.log(`deleted ${parsed.id}`)
        return
    }

    if (parsed.action === 'ignore' || parsed.action === 'unignore') {
        const schedule = await resolveSchedule({}, parsed.id!)
        const updated = await updateSchedule({}, schedule.id, {
            ignored: parsed.action === 'ignore'
        })
        if (parsed.json) {
            console.log(JSON.stringify({ schedule: updated }, null, 2))
            return
        }
        console.log(`${parsed.action}d ${updated.id} ${updated.title}`)
        return
    }

    if (parsed.action === 'restore') {
        // Deleted rows are absent from the list, so an alias cannot resolve
        // after deletion; fall back to treating the argument as an id.
        let targetId = parsed.id!
        try {
            targetId = (await resolveSchedule({}, targetId)).id
        } catch (error) {
            if (!(error instanceof SessionJobError) || error.code !== 'not_found') throw error
        }
        const restored = await restoreSchedule({}, targetId)
        if (parsed.json) {
            console.log(JSON.stringify({ schedule: restored }, null, 2))
            return
        }
        console.log(`restored ${restored.id} ${restored.title}`)
        return
    }

    if (parsed.action === 'retime') {
        const schedule = await resolveSchedule({}, parsed.id!)
        const weekdays = parseRetimeWeekdays(parsed.weekdays)
        if (schedule.source === 'windows') {
            const { command } = await createScheduleCommand({}, schedule.id, 'retime', {
                atTime: parsed.at!,
                ...(weekdays !== undefined ? { weekdays } : {}),
                ...(parsed.monthDay !== undefined ? { monthDay: parsed.monthDay } : {})
            })
            if (parsed.json) {
                console.log(JSON.stringify({ command }, null, 2))
                return
            }
            console.log(`queued retime ${command.id} ${command.status}`)
            return
        }
        const updated = await updateSchedule({}, schedule.id, {
            atTime: parsed.at!,
            ...(parsed.weekdays !== undefined ? { weekdays: parsed.weekdays } : {}),
            ...(parsed.monthDay !== undefined ? { monthDay: parsed.monthDay } : {})
        })
        if (parsed.json) {
            console.log(JSON.stringify({ schedule: updated }, null, 2))
            return
        }
        console.log(`retimed ${updated.id} ${updated.title}`)
        return
    }

    if (parsed.action === 'enable' || parsed.action === 'disable') {
        const schedule = await resolveSchedule({}, parsed.id!)
        if (schedule.source === 'windows') {
            const { command } = await createScheduleCommand({}, schedule.id, parsed.action)
            if (parsed.json) {
                console.log(JSON.stringify({ command }, null, 2))
                return
            }
            console.log(`queued ${command.action} ${command.id} ${command.status}`)
            return
        }
        const updated = await updateSchedule({}, schedule.id, {
            enabled: parsed.action === 'enable'
        })
        if (parsed.json) {
            console.log(JSON.stringify({ schedule: updated }, null, 2))
            return
        }
        console.log(`${parsed.action}d ${updated.id} ${updated.title}`)
        return
    }

    const schedule = await resolveSchedule({}, parsed.id!)
    if (schedule.source === 'windows') {
        const { command } = await createScheduleCommand({}, schedule.id, 'run')
        if (parsed.json) {
            console.log(JSON.stringify({ command }, null, 2))
            return
        }
        console.log(`queued run ${command.id} ${command.status}`)
        return
    }
    const run = await runSchedule({}, schedule.id)
    if (parsed.json) {
        console.log(JSON.stringify({ run }, null, 2))
        return
    }
    console.log(`run ${run.id} ${run.status}`)
}

export const scheduleCommand: CommandDefinition = {
    name: 'schedule',
    requiresRuntimeAssets: false,
    run: async ({ commandArgs }) => {
        try {
            await handleScheduleCommand(commandArgs)
        } catch (error) {
            if (error instanceof SessionJobError) {
                console.error(chalk.red('hapi schedule:'), error.message)
                process.exit(exitCodeForSessionJobError(error))
            }
            console.error(
                chalk.red('hapi schedule:'),
                error instanceof Error ? error.message : 'Unknown error'
            )
            if (process.env.DEBUG) {
                console.error(error)
            }
            process.exit(1)
        }
    }
}
