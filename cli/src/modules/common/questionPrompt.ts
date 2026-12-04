import { trimIdent } from '@/utils/trimIdent'

/**
 * Behavior contract for asking with options instead of prose.
 *
 * The clients already render the question tool as a card with selectable
 * options; what was missing is any guidance telling the model to reach for it.
 * Antigravity brings its own habit (`ask_question`), so it is not injected
 * there — only where the tool exists but goes unused.
 */
export function withQuestionGuidance(prompt: string, toolName: string): string {
    return `${prompt}\n\n${trimIdent(`
## Asking with options

When the request is ambiguous, or when two or more reasonable paths lead to materially different work, call ${toolName} with 2-4 concrete options instead of asking in prose. Each option is one line: what you would do, and what it costs.

- Options must differ in execution ("rewrite the parser, keep the old one behind a flag"), not in politeness ("continue or not" is not an option).
- Ask at most 4 questions in one call; split a larger decision into the parts that can be decided now.
- Never ask what the user already answered; do that work and report the result.
- One recommended next step at the end is welcome; do not turn it into a checklist.
`)}`
}
