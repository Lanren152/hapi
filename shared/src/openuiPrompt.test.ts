import { describe, expect, test } from 'bun:test'
import { openUiComponentNames, openUiViewsFor, renderOpenUi } from './openui'
import { OPENUI_INSTRUCTION } from './openuiPrompt'

function documentedComponents(): string[] {
    return [...OPENUI_INSTRUCTION.matchAll(/^- ([A-Z][A-Za-z]+)\(/gm)].map((match) => match[1] as string)
}

function examplePrograms(): string[] {
    return [...OPENUI_INSTRUCTION.matchAll(/```openui\n([\s\S]*?)```/g)].map((match) => match[1] as string)
}

describe('openui prompt', () => {
    test('documents every component in registry order', () => {
        expect(documentedComponents()).toEqual(openUiComponentNames())
    })

    test('every example program parses and renders', () => {
        const examples = examplePrograms()
        expect(examples.length).toBeGreaterThanOrEqual(2)
        const kinds: string[] = []
        for (const source of examples) {
            const evaluation = renderOpenUi(source)
            expect(evaluation.issues).toEqual([])
            expect(evaluation.root?.kind).toBeDefined()
            kinds.push(evaluation.root?.kind ?? '')
        }
        // 组件内联是默认，交付物才用 Panel：两种示例都要在。
        expect(kinds).toContain('panel')
        expect(kinds.some((kind) => kind !== 'panel')).toBe(true)
    })

    test('asks for inline structure first and a panel only for deliverables', () => {
        expect(OPENUI_INSTRUCTION).toContain('Reply shape — structure inline, prose around it')
        expect(OPENUI_INSTRUCTION).toContain('No relation and no data: no openui block at all')
        expect(OPENUI_INSTRUCTION).toContain('style: "lead"')
        expect(OPENUI_INSTRUCTION).toContain('需要你')
        expect(OPENUI_INSTRUCTION).toContain('Kpi, the last resort')
        expect(OPENUI_INSTRUCTION).toContain('Compare with view: "delta"')
    })

    test('keeps images out of the card and points at them instead', () => {
        expect(OPENUI_INSTRUCTION).toContain('An image is evidence, not component content')
        expect(OPENUI_INSTRUCTION).toContain('Keep images in the Markdown')
    })

    test('lists the views each statement accepts', () => {
        for (const kind of ['compare', 'trend', 'rank', 'breakdown', 'kpi', 'table', 'timeline', 'progress']) {
            const views = openUiViewsFor(kind)
            expect(OPENUI_INSTRUCTION).toContain(`- ${kind} → ${views.join(' | ')}`)
        }
    })

    test('names the components so unknown-name fallbacks can be avoided', () => {
        const last = OPENUI_INSTRUCTION.trimEnd().split('\n').at(-1) ?? ''
        for (const name of openUiComponentNames()) expect(last).toContain(name)
    })
})
