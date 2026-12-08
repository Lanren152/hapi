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

    test('every example program parses and renders a panel', () => {
        const examples = examplePrograms()
        expect(examples.length).toBeGreaterThanOrEqual(2)
        for (const source of examples) {
            const evaluation = renderOpenUi(source)
            expect(evaluation.issues).toEqual([])
            expect(evaluation.root?.kind).toBe('panel')
        }
    })

    test('asks for a conclusion card with a lead line and a "needs you" line', () => {
        expect(OPENUI_INSTRUCTION).toContain('Reply shape — a conclusion card closes the turn')
        expect(OPENUI_INSTRUCTION).toContain('style: "lead"')
        expect(OPENUI_INSTRUCTION).toContain('需要你')
        expect(OPENUI_INSTRUCTION).toContain('8 at most')
    })

    test('keeps images out of the card and points at them instead', () => {
        expect(OPENUI_INSTRUCTION).toContain('An image is evidence, not card content')
        expect(OPENUI_INSTRUCTION).toContain('Put the image above the card')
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
