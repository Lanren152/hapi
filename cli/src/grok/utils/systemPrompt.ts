import { SKILL_LOOKUP_INSTRUCTION } from '@/modules/common/skillLookupInstruction'
import { withSessionJobInstruction } from '@/modules/common/sessionJobInstruction'
import { withScheduleInstruction } from '@/modules/common/scheduleInstruction'
import { withSessionSummaryInstruction } from '@/modules/common/sessionSummaryInstruction'
import { withRichBlockInstruction } from '@/modules/common/richBlockInstruction'
import { buildOrchestrationSteerInstruction } from '@hapi/protocol'

export const GROK_TITLE_INSTRUCTION =
    `Use the tool "hapi_change_title" once after the initial request is clear to set a concise session title. Do not rename for routine progress or substeps.\n${SKILL_LOOKUP_INSTRUCTION}`

export function getGrokTitleInstruction(env: NodeJS.ProcessEnv = process.env): string {
    const orchestration = buildOrchestrationSteerInstruction(env)
    const prompt = orchestration ? `${GROK_TITLE_INSTRUCTION}\n\n${orchestration}` : GROK_TITLE_INSTRUCTION
    return withRichBlockInstruction(withSessionSummaryInstruction(withSessionJobInstruction(withScheduleInstruction(prompt)), env))
}
