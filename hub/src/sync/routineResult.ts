import { extractAssistantPlainText } from '@hapi/protocol'
import {
    ROUTINE_RESULT_MAX_BYTES,
    RoutineResultSchema,
    type RoutineResult
} from '@hapi/protocol/routineResult'

const ROUTINE_RESULT_FENCE = /```routine-result[ \t]*\r?\n([\s\S]*?)(?:\r?\n)?```/

export type RoutineResultParseResult =
    | { status: 'absent' }
    | {
        status: 'invalid'
        error: string
        issues: string[]
        rawBytes: number
    }
    | {
        status: 'valid'
        result: RoutineResult
        raw: string
        rawBytes: number
    }

export type RoutineResultStripResult = {
    content: unknown
    parse: RoutineResultParseResult
    stripped: boolean
    shape: string | null
}

function rawByteLength(text: string): number {
    return new TextEncoder().encode(text).byteLength
}

function isObject(value: unknown): value is Record<string, unknown> {
    return value !== null && typeof value === 'object' && !Array.isArray(value)
}

export function extractRoutineResultFence(text: string): string | null {
    const match = ROUTINE_RESULT_FENCE.exec(text)
    return match?.[1] ?? null
}

export function parseRoutineResultFence(text: string): RoutineResultParseResult {
    const raw = extractRoutineResultFence(text)
    if (raw == null) return { status: 'absent' }
    return parseRoutineResultRaw(raw)
}

export function parseRoutineResultRaw(raw: string): RoutineResultParseResult {
    const rawBytes = rawByteLength(raw)
    if (rawBytes > ROUTINE_RESULT_MAX_BYTES) {
        return {
            status: 'invalid',
            error: `routine-result fence exceeds ${ROUTINE_RESULT_MAX_BYTES} bytes`,
            issues: [],
            rawBytes
        }
    }

    let parsed: unknown
    try {
        parsed = JSON.parse(raw)
    } catch {
        return {
            status: 'invalid',
            error: 'routine-result fence contains invalid JSON',
            issues: [],
            rawBytes
        }
    }

    const validated = RoutineResultSchema.safeParse(parsed)
    if (!validated.success) {
        return {
            status: 'invalid',
            error: 'routine-result fence failed schema validation',
            issues: validated.error.issues.map((issue) => {
                const path = issue.path.length > 0 ? issue.path.join('.') : '<root>'
                return `${path}: ${issue.message}`
            }),
            rawBytes
        }
    }

    return {
        status: 'valid',
        result: validated.data,
        raw,
        rawBytes
    }
}

function stripTextFence(text: string): string {
    if (!ROUTINE_RESULT_FENCE.test(text)) return text
    return text
        .replace(ROUTINE_RESULT_FENCE, '')
        .replace(/\n{3,}/g, '\n\n')
        .trim()
}

function textBlocksOf(value: unknown): Array<Record<string, unknown>> | null {
    if (!Array.isArray(value)) return null
    const blocks = value.filter((block): block is Record<string, unknown> =>
        isObject(block) && block.type === 'text' && typeof block.text === 'string'
    )
    return blocks.length > 0 ? blocks : null
}

/**
 * Strip a valid routine-result fence from the assistant message content before
 * it is stored or broadcast. Unknown content shapes are returned unchanged.
 */
export function stripRoutineResultFromAssistantContent(content: unknown): RoutineResultStripResult {
    const outer = isObject(content) &&
        (content.role === 'agent' || content.role === 'assistant') &&
        'content' in content
        ? content
        : null
    const payload = outer ? outer.content : content
    const wrap = (next: unknown): unknown => outer ? { ...outer, content: next } : next
    const text = extractAssistantPlainText(payload)
    if (text == null) {
        return { content, parse: { status: 'absent' }, stripped: false, shape: null }
    }
    const parse = parseRoutineResultFence(text)
    if (parse.status !== 'valid') {
        return { content, parse, stripped: false, shape: null }
    }

    if (!isObject(payload)) {
        return { content, parse, stripped: false, shape: null }
    }

    if (payload.type === 'codex' && isObject(payload.data) && typeof payload.data.message === 'string') {
        const cleaned = stripTextFence(payload.data.message)
        return {
            content: wrap({ ...payload, data: { ...payload.data, message: cleaned } }),
            parse,
            stripped: cleaned !== payload.data.message,
            shape: 'codex.message'
        }
    }

    if (payload.type === 'output' && isObject(payload.data)) {
        const data = payload.data
        if (data.type === 'agy_message' && typeof data.content === 'string') {
            const cleaned = stripTextFence(data.content)
            return {
                content: wrap({ ...payload, data: { ...data, content: cleaned } }),
                parse,
                stripped: cleaned !== data.content,
                shape: 'output.agy_message'
            }
        }
        if (data.type !== 'assistant') {
            return { content, parse, stripped: false, shape: null }
        }
        if (typeof data.message === 'string') {
            const cleaned = stripTextFence(data.message)
            return {
                content: wrap({ ...payload, data: { ...data, message: cleaned } }),
                parse,
                stripped: cleaned !== data.message,
                shape: 'output.assistant.message-string'
            }
        }
        if (!isObject(data.message)) {
            return { content, parse, stripped: false, shape: null }
        }
        const message = data.message
        if (typeof message.content === 'string') {
            const cleaned = stripTextFence(message.content)
            return {
                content: wrap({ ...payload, data: { ...data, message: { ...message, content: cleaned } } }),
                parse,
                stripped: cleaned !== message.content,
                shape: 'output.assistant.content-string'
            }
        }
        const blocks = textBlocksOf(message.content)
        if (!blocks) {
            return { content, parse, stripped: false, shape: null }
        }
        let changed = false
        const nextBlocks = (message.content as unknown[]).map((block) => {
            if (!isObject(block) || block.type !== 'text' || typeof block.text !== 'string') return block
            const cleaned = stripTextFence(block.text)
            if (cleaned !== block.text) changed = true
            return { ...block, text: cleaned }
        })
        return {
            content: wrap({ ...payload, data: { ...data, message: { ...message, content: nextBlocks } } }),
            parse,
            stripped: changed,
            shape: 'output.assistant.blocks'
        }
    }

    return { content, parse, stripped: false, shape: null }
}
