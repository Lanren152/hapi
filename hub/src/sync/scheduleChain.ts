import type { StoredSchedule, StoredScheduleRun } from '../store/types'
import { hubTimeZone, localDateTime } from './scheduleTime'

const UNKNOWN = '无'

function formatTime(epochMs: number | null, timeZone: string): string {
    if (epochMs == null) return UNKNOWN
    try {
        return localDateTime(epochMs, timeZone)
    } catch {
        // Legacy rows can carry a timezone the runtime no longer recognizes.
        try {
            return localDateTime(epochMs, hubTimeZone())
        } catch {
            return new Date(epochMs).toISOString()
        }
    }
}

/**
 * Render the downstream agent prompt for a finished upstream run. Unknown
 * placeholders are left untouched so a typo is visible instead of vanishing.
 */
export function renderChainPrompt(
    template: string,
    upstream: StoredSchedule,
    run: StoredScheduleRun
): string {
    const values: Record<string, string> = {
        'upstream.title': upstream.title,
        'upstream.alias': upstream.alias ?? upstream.title,
        'upstream.status': run.status,
        'upstream.outputCount': String(run.outputCount ?? upstream.lastOutputCount ?? 0),
        'upstream.outputLatestAt': formatTime(
            run.outputLatestAt ?? upstream.lastOutputAt,
            upstream.timezone
        ),
        'upstream.lastRunAt': formatTime(upstream.lastRunAt, upstream.timezone)
    }
    return template.replace(
        /\{\{upstream\.(title|alias|status|outputCount|outputLatestAt|lastRunAt)\}\}/g,
        (_match, key: string) => values[`upstream.${key}`] ?? _match
    )
}
