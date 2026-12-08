import { describe, expect, test } from 'bun:test'
import { openUiComponentNames, openUiViewsFor, renderOpenUi } from './openui'
import { OPENUI_INSTRUCTION } from './openuiPrompt'

function documentedComponents(): string[] {
    return [...OPENUI_INSTRUCTION.matchAll(/^- ([A-Z][A-Za-z]+)\(/gm)].map((match) => match[1] as string)
}

function exampleProgram(): string {
    const match = OPENUI_INSTRUCTION.match(/```openui\n([\s\S]*?)```/)
    if (!match) throw new Error('no example fence')
    return match[1] as string
}

describe('openui prompt', () => {
    test('documents every component in registry order', () => {
        expect(documentedComponents()).toEqual(openUiComponentNames())
    })

    test('the example program parses and renders a panel', () => {
        const evaluation = renderOpenUi(exampleProgram())
        expect(evaluation.issues).toEqual([])
        expect(evaluation.root?.kind).toBe('panel')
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
