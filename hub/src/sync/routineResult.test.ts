import { describe, expect, it } from 'bun:test'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import {
    extractRoutineResultFence,
    parseRoutineResultFence,
    stripRoutineResultFromAssistantContent
} from './routineResult'

const fixture = readFileSync(
    join(import.meta.dir, '..', '..', '..', 'shared', 'src', 'fixtures', 'routine-result.example.json'),
    'utf8'
)
const fenced = `Report text before.\n\n\`\`\`routine-result\n${fixture}\n\`\`\`\n\nAfter text.`

describe('routine-result fence parsing', () => {
    it('extracts and validates the fenced fixture', () => {
        const raw = extractRoutineResultFence(fenced)
        expect(raw).toContain('"kind": "daily-report"')
        const parsed = parseRoutineResultFence(fenced)
        expect(parsed.status).toBe('valid')
        if (parsed.status !== 'valid') return
        expect(parsed.result.title).toBe('美气看板 · 晚间')
        expect(parsed.rawBytes).toBeGreaterThan(0)
    })

    it('reports absent and invalid fences without echoing content', () => {
        expect(parseRoutineResultFence('plain answer')).toEqual({ status: 'absent' })

        const invalidJson = parseRoutineResultFence('```routine-result\n{"v":1,\n```')
        expect(invalidJson.status).toBe('invalid')
        if (invalidJson.status !== 'invalid') return
        expect(invalidJson.error).toContain('invalid JSON')
        expect(JSON.stringify(invalidJson)).not.toContain('{&quot;')

        const invalidSchema = parseRoutineResultFence('```routine-result\n{"v":2}\n```')
        expect(invalidSchema.status).toBe('invalid')
        if (invalidSchema.status !== 'invalid') return
        expect(invalidSchema.issues.length).toBeGreaterThan(0)
    })

    it('rejects a fence larger than 4KB before schema parsing', () => {
        const oversized = `{"v":1,"title":"${'x'.repeat(5000)}"}`
        const parsed = parseRoutineResultFence(`\`\`\`routine-result\n${oversized}\n\`\`\``)
        expect(parsed.status).toBe('invalid')
        if (parsed.status !== 'invalid') return
        expect(parsed.error).toContain('4096')
    })
})

describe('stripRoutineResultFromAssistantContent', () => {
    it('strips the fence from codex text and returns the parsed result', () => {
        const content = {
            type: 'codex',
            data: { type: 'message', message: fenced }
        }
        const stripped = stripRoutineResultFromAssistantContent(content)
        expect(stripped.stripped).toBe(true)
        expect(stripped.parse.status).toBe('valid')
        expect((stripped.content as any).data.message).toBe('Report text before.\n\nAfter text.')
    })

    it('strips the fence from Claude assistant text blocks', () => {
        const content = {
            type: 'output',
            data: {
                type: 'assistant',
                message: {
                    content: [
                        { type: 'text', text: 'Before' },
                        { type: 'text', text: `\`\`\`routine-result\n${fixture}\n\`\`\`` },
                        { type: 'text', text: 'After' }
                    ]
                }
            }
        }
        const stripped = stripRoutineResultFromAssistantContent(content)
        expect(stripped.stripped).toBe(true)
        const blocks = (stripped.content as any).data.message.content
        expect(blocks[0].text).toBe('Before')
        expect(blocks[1].text).toBe('')
        expect(blocks[2].text).toBe('After')
    })

    it('leaves invalid fences and unknown content shapes untouched', () => {
        const invalid = {
            type: 'codex',
            data: { type: 'message', message: '```routine-result\n{"v":2}\n```' }
        }
        const invalidResult = stripRoutineResultFromAssistantContent(invalid)
        expect(invalidResult.stripped).toBe(false)
        expect(invalidResult.content).toEqual(invalid)
        expect(invalidResult.parse.status).toBe('invalid')

        const unknown = { type: 'future-shape', data: { text: fenced } }
        const unknownResult = stripRoutineResultFromAssistantContent(unknown)
        expect(unknownResult.stripped).toBe(false)
        expect(unknownResult.content).toEqual(unknown)
        expect(unknownResult.parse.status).toBe('absent')
    })
})
