import { describe, expect, it, vi } from 'vitest'
import {
    COMPOSER_INSERT_EVENT,
    appendComposerText,
    dispatchComposerInsert,
    type ComposerInsertDetail
} from './composer-insert'

describe('appendComposerText', () => {
    it('puts an empty draft straight in with a trailing newline', () => {
        expect(appendComposerText('', '> quoted')).toBe('> quoted\n')
        expect(appendComposerText('   \n ', '> quoted')).toBe('> quoted\n')
    })

    it('separates the quote from an existing draft with a blank line', () => {
        expect(appendComposerText('existing draft', '> quoted')).toBe('existing draft\n\n> quoted\n')
        expect(appendComposerText('existing draft\n', '> quoted')).toBe('existing draft\n\n> quoted\n')
    })
})

describe('dispatchComposerInsert', () => {
    it('broadcasts the insert event with the text', () => {
        const received: ComposerInsertDetail[] = []
        const listener = (event: Event) => {
            received.push((event as CustomEvent<ComposerInsertDetail>).detail)
        }
        window.addEventListener(COMPOSER_INSERT_EVENT, listener)

        dispatchComposerInsert('> quoted')
        dispatchComposerInsert('')

        window.removeEventListener(COMPOSER_INSERT_EVENT, listener)
        expect(received).toEqual([{ text: '> quoted' }])
    })

    it('does nothing outside the browser', () => {
        const spy = vi.spyOn(window, 'dispatchEvent')
        dispatchComposerInsert('')
        expect(spy).not.toHaveBeenCalled()
        spy.mockRestore()
    })
})
