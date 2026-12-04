import { describe, expect, it } from 'vitest'
import { withQuestionGuidance } from './questionPrompt'

describe('withQuestionGuidance', () => {
    it('appends the option-first contract under the given tool name', () => {
        const out = withQuestionGuidance('BASE', 'AskUserQuestion')
        expect(out.startsWith('BASE\n\n')).toBe(true)
        expect(out).toContain('AskUserQuestion')
        expect(out).toContain('2-4 concrete options')
    })

    it('names the flavor tool only — no leaked Claude tool name for Codex', () => {
        const codex = withQuestionGuidance('BASE', 'request_user_input')
        expect(codex).toContain('request_user_input')
        expect(codex).not.toContain('AskUserQuestion')
    })
})
