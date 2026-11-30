/**
 * Agent steer for schedule/routine changes. The MCP `schedule` tool is the
 * only supported edit path; direct SQLite/hub-file edits bypass validation.
 */

export const SCHEDULE_INSTRUCTION = [
    'Schedules and routines:',
    'When the user asks to add, change, pause, delete, inspect, or run a schedule/routine,',
    'use the HAPI `schedule` MCP tool. Do NOT edit the hub database or schedule files directly.',
    'Call action=list first to confirm the schedule id; repeat a delete or pause back to the user before doing it.',
    'Agent routines (runMode=agent) need prompt and targetSessionId; reminders only need timing fields.'
].join(' ')

export function withScheduleInstruction(base: string): string {
    const trimmed = base.trimEnd()
    return trimmed.length > 0
        ? `${trimmed}\n\n${SCHEDULE_INSTRUCTION}`
        : SCHEDULE_INSTRUCTION
}
