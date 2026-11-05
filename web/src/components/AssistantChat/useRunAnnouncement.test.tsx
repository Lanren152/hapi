import { cleanup, renderHook } from '@testing-library/react'
import type { ReactNode } from 'react'
import { afterEach, describe, expect, it } from 'vitest'
import { I18nProvider } from '@/lib/i18n-context'
import { useRunAnnouncement } from './useRunAnnouncement'

function wrapper({ children }: { children: ReactNode }) {
    return <I18nProvider>{children}</I18nProvider>
}

afterEach(() => {
    cleanup()
    localStorage.clear()
})

describe('useRunAnnouncement', () => {
    it('announces run start and finish around a thinking transition', () => {
        const { result, rerender } = renderHook(
            ({ thinking }: { thinking: boolean }) => useRunAnnouncement(thinking, 'claude'),
            { wrapper, initialProps: { thinking: false } }
        )

        expect(result.current).toBe('')

        rerender({ thinking: true })
        expect(result.current).toBe('Claude started working')

        rerender({ thinking: false })
        expect(result.current).toBe('Claude finished responding')
    })

    it('stays silent on mount when the run was already in progress', () => {
        const { result } = renderHook(
            ({ thinking }: { thinking: boolean }) => useRunAnnouncement(thinking, 'claude'),
            { wrapper, initialProps: { thinking: true } }
        )

        expect(result.current).toBe('')
    })

    it('falls back to a generic agent name when the flavor is missing', () => {
        const { result, rerender } = renderHook(
            ({ thinking }: { thinking: boolean }) => useRunAnnouncement(thinking, null),
            { wrapper, initialProps: { thinking: false } }
        )

        rerender({ thinking: true })
        expect(result.current).toBe('Agent started working')
    })
})
