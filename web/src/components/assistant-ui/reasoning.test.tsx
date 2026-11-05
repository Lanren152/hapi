import { describe, expect, it, vi, beforeEach } from 'vitest'
import { render, fireEvent, act, cleanup, screen } from '@testing-library/react'
import React from 'react'

// ReasoningGroup consumes assistant-ui message state. Mock it so the message
// status and per-part status can be controlled per test.
const { mockMessage } = vi.hoisted(() => ({
    mockMessage: {
        status: null as { type: string } | null,
        content: [] as { type: string }[],
        parts: [] as { type: string; status: { type: string } }[],
    },
}))

vi.mock('@assistant-ui/react', () => ({
    useMessage: () => mockMessage,
    useAuiState: (selector: (state: { message: typeof mockMessage }) => unknown) =>
        selector({ message: mockMessage }),
}))

vi.mock('@assistant-ui/react-markdown', () => ({
    MarkdownTextPrimitive: ({ smooth }: { smooth?: boolean }) => (
        <div data-testid="reasoning-markdown" data-smooth={String(smooth)}>
            reasoning text
        </div>
    )
}))

vi.mock('@/components/assistant-ui/markdown-text', () => ({
    MARKDOWN_CLASSNAME: '',
    MARKDOWN_COMPONENTS_BY_LANGUAGE: {},
    MARKDOWN_PLUGINS: [],
    MARKDOWN_REHYPE_PLUGINS: [],
    defaultComponents: {},
    denyOnlyTransform: vi.fn(),
    UriConfirmProvider: ({ children }: React.PropsWithChildren) => <>{children}</>
}))

import { Reasoning, ReasoningGroup } from './reasoning'

const STORAGE_KEY = 'hapi-reasoning-collapsed'

function renderGroup() {
    return render(
        <ReasoningGroup>
            <div data-testid="reasoning-content">thinking text</div>
        </ReasoningGroup>
    )
}

// The collapsible region is the direct div child of .aui-reasoning-group
// (the header is a button). Collapsed state is signalled by the grid-rows
// 0fr class (2026-10-10: the old max-height/overflow scroll box was removed
// so the content expands to full height with no nested scroll area).
function isCollapsed(container: HTMLElement): boolean {
    const region = container.querySelector('.aui-reasoning-group > div') as HTMLElement
    return region.className.includes('grid-rows-[0fr]')
}

function setStreaming() {
    mockMessage.status = { type: 'running' }
    mockMessage.content = [{ type: 'reasoning' }]
    mockMessage.parts = [{ type: 'reasoning', status: { type: 'running' } }]
}

function setHydratedReasoning() {
    mockMessage.status = { type: 'running' }
    mockMessage.content = [{ type: 'reasoning' }]
    mockMessage.parts = [{ type: 'reasoning', status: { type: 'complete' } }]
}

function renderReasoning(text: string, statusType: 'complete' | 'running' = 'complete') {
    return render(<Reasoning type="reasoning" text={text} status={{ type: statusType }} />)
}

describe('ReasoningGroup', () => {
    beforeEach(() => {
        window.localStorage.clear()
        cleanup()
        mockMessage.status = null
        mockMessage.content = []
        mockMessage.parts = []
    })

    it('is collapsed by default', () => {
        const { container } = renderGroup()
        expect(isCollapsed(container)).toBe(true)
    })

    it('expands on click and exposes aria-expanded', () => {
        const { container } = renderGroup()
        const button = container.querySelector('button')!
        expect(button.getAttribute('aria-expanded')).toBe('false')

        fireEvent.click(button)

        expect(isCollapsed(container)).toBe(false)
        expect(button.getAttribute('aria-expanded')).toBe('true')
    })

    it('auto-expands while streaming', () => {
        const { container, rerender } = renderGroup()
        setStreaming()
        rerender(
            <ReasoningGroup>
                <div data-testid="reasoning-content">thinking text</div>
            </ReasoningGroup>
        )
        expect(isCollapsed(container)).toBe(false)
    })

    it('stays collapsed while streaming when the preference is enabled', () => {
        window.localStorage.setItem(STORAGE_KEY, 'true')
        const { container, rerender } = renderGroup()
        setStreaming()
        rerender(
            <ReasoningGroup>
                <div data-testid="reasoning-content">thinking text</div>
            </ReasoningGroup>
        )
        expect(isCollapsed(container)).toBe(true)
    })

    it('collapses an auto-expanded streaming block when the preference is enabled from another tab', () => {
        const { container, rerender } = renderGroup()
        setStreaming()
        rerender(
            <ReasoningGroup>
                <div data-testid="reasoning-content">thinking text</div>
            </ReasoningGroup>
        )
        expect(isCollapsed(container)).toBe(false)

        act(() => {
            window.localStorage.setItem(STORAGE_KEY, 'true')
            window.dispatchEvent(new StorageEvent('storage', { key: STORAGE_KEY }))
        })

        expect(isCollapsed(container)).toBe(true)
    })

    it('renders expanded content without an inner scroll area', () => {
        // 2026-10-10 a11y 改造回归守卫：展开后内容全高铺开，不再有 60vh 的
        // 嵌套滚动区（读屏浏览不再被「滚动区域」卡住，内容也不会被 5000px
        // 上限静默裁掉）。
        const { container } = renderGroup()
        fireEvent.click(container.querySelector('button')!)

        const content = container.querySelector('.aui-reasoning-scroll') as HTMLElement
        expect(content).toBeInTheDocument()
        expect(content.className).not.toContain('overflow-y-auto')
        expect(content.className).not.toContain('max-h-')
        expect(content.className).not.toContain('max-h-[60vh]')
        // The grid-rows wrapper animates open and the inner box only hides
        // overflow during the transition.
        const wrapper = container.querySelector('.aui-reasoning-group > div') as HTMLElement
        expect(wrapper.className).toContain('grid-rows-[1fr]')
    })

    it('does not show a running indicator when only the message status is running', () => {
        setHydratedReasoning()
        const { container } = renderGroup()

        expect(container.querySelector('.animate-pulse')).toBeNull()
        expect(isCollapsed(container)).toBe(true)
    })

    it('uses the reasoning part status for the running indicator', () => {
        setHydratedReasoning()
        const { container, rerender } = renderGroup()
        expect(container.querySelector('.animate-pulse')).toBeNull()

        setStreaming()
        rerender(
            <ReasoningGroup>
                <div data-testid="reasoning-content">thinking text</div>
            </ReasoningGroup>
        )
        expect(container.querySelector('.animate-pulse')).toBeInTheDocument()
        expect(isCollapsed(container)).toBe(false)
    })
})

describe('Reasoning', () => {
    it('keeps the typewriter for a newly mounted running reasoning part', () => {
        const view = renderReasoning('Already thought.', 'running')

        expect(screen.getByTestId('reasoning-markdown')).toHaveAttribute('data-smooth', 'true')

        view.rerender(<Reasoning type="reasoning" text="Already thought with more." status={{ type: 'running' }} />)

        expect(screen.getByTestId('reasoning-markdown')).toHaveAttribute('data-smooth', 'true')
    })

    it('does not enable smoothing when completed reasoning is briefly marked running', () => {
        const view = renderReasoning('Already thought.')

        view.rerender(<Reasoning type="reasoning" text="Already thought." status={{ type: 'running' }} />)
        view.rerender(<Reasoning type="reasoning" text="Already thought." status={{ type: 'running' }} />)

        expect(screen.getByTestId('reasoning-markdown')).toHaveAttribute('data-smooth', 'false')
    })

    it('smooths new reasoning when completed reasoning becomes running', () => {
        const view = renderReasoning('Already thought.')

        view.rerender(<Reasoning type="reasoning" text="Already thought with new output." status={{ type: 'running' }} />)

        expect(screen.getByTestId('reasoning-markdown')).toHaveAttribute('data-smooth', 'true')
    })

    it('does not reuse an earlier reasoning stream after the part completes', () => {
        const view = renderReasoning('Already thought.', 'running')

        view.rerender(<Reasoning type="reasoning" text="Already thought with new output." status={{ type: 'running' }} />)
        expect(screen.getByTestId('reasoning-markdown')).toHaveAttribute('data-smooth', 'true')

        view.rerender(<Reasoning type="reasoning" text="Already thought with new output." status={{ type: 'complete' }} />)
        view.rerender(<Reasoning type="reasoning" text="Already thought with new output." status={{ type: 'running' }} />)

        expect(screen.getByTestId('reasoning-markdown')).toHaveAttribute('data-smooth', 'false')
    })
})
