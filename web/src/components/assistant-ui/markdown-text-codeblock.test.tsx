import type { ComponentType, ReactNode } from 'react'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { I18nProvider } from '@/lib/i18n-context'
import { defaultComponents, MARKDOWN_COMPONENTS_BY_LANGUAGE } from '@/components/assistant-ui/markdown-text'

afterEach(() => cleanup())

// Render the exact components the markdown pipeline wires up for a fenced
// code block: `defaultComponents.CodeHeader` (the toggle header) and
// `defaultComponents.pre` (the languageless-fallback body). Going through
// `defaultComponents` keeps the test on the real production render path
// without widening the module's public surface. `memoizeMarkdownComponents`
// narrows the memoized components to `{ node? }` props, so cast to feed the
// real runtime props the pipeline passes.
const CodeHeader = defaultComponents.CodeHeader as ComponentType<{ language?: string; code: string }>
const Pre = defaultComponents.pre as ComponentType<{ children: ReactNode }>

function renderCodeBlock(code: string, language = 'text') {
    return render(
        <I18nProvider>
            <CodeHeader language={language} code={code} />
            <Pre>{code}</Pre>
        </I18nProvider>
    )
}

describe('markdown-text CodeHeader + Pre wrap toggle', () => {
    beforeEach(() => {
        window.localStorage.clear()
    })

    it('defaults to wrap off: Pre keeps the horizontal-scroll wrapper and w-max pre', () => {
        const { container } = render(
            <I18nProvider>
                <CodeHeader language="typescript" code="const a = 1" />
                <Pre>const a = 1</Pre>
            </I18nProvider>
        )

        expect(container.querySelector('.aui-code-shell-header')).toHaveClass('pl-[22px]', 'pr-[10px]')
        expect(container.querySelector('.overflow-x-auto')).not.toBeNull()
        expect(container.querySelector('.aui-md-pre')).toHaveClass('w-max')
        expect((container.querySelector('.aui-md-pre') as HTMLElement | null)?.style.whiteSpace).not.toBe('pre-wrap')
    })

    // The wrap CSS is applied via inline `style`, not a `whitespace-pre-wrap`
    // Tailwind class: `.aui-md :where(pre) { white-space: pre }` in
    // index.css is unlayered CSS, which the cascade always ranks above ANY
    // `@layer` (including Tailwind's own `utilities` layer) regardless of
    // selector specificity — a class-based approach silently loses inside
    // `.aui-md` markdown code blocks (found live in Phase 4 isolated E2E).
    it('toggling wrap on from CodeHeader flips Pre to inline whitespace-pre-wrap with no horizontal scroll', () => {
        const { container } = render(
            <I18nProvider>
                <CodeHeader language="typescript" code="const a = 1" />
                <Pre>const a = 1</Pre>
            </I18nProvider>
        )

        // Select the toggle by aria-pressed state, not its localized title.
        fireEvent.click(screen.getByRole('button', { pressed: false }))

        expect(container.querySelector('.overflow-x-auto')).toBeNull()
        expect((container.querySelector('.aui-md-pre') as HTMLElement | null)?.style.whiteSpace).toBe('pre-wrap')
        expect(container.querySelector('.aui-md-pre')).not.toHaveClass('w-max')
        expect(screen.getByRole('button', { pressed: true })).toBeInTheDocument()
    })

    it('reads the persisted wrap preference on mount', () => {
        window.localStorage.setItem('hapi-code-wrap', '1')

        const { container } = render(
            <I18nProvider>
                <CodeHeader language="typescript" code="const a = 1" />
                <Pre>const a = 1</Pre>
            </I18nProvider>
        )

        expect((container.querySelector('.aui-md-pre') as HTMLElement | null)?.style.whiteSpace).toBe('pre-wrap')
        expect(screen.getByRole('button', { pressed: true })).toBeInTheDocument()
    })

    it('renders a single http(s) URL block as a policy-backed link', () => {
        const url = 'https://example.com/reports/daily?view=1'
        const { container } = renderCodeBlock(`  ${url}\n`)

        expect(container.querySelector('.aui-code-shell-header')).toBeNull()
        expect(container.querySelector('.aui-md-pre')).toBeNull()
        const link = screen.getByRole('link', { name: url })
        expect(link).toHaveAttribute('href', url)
        expect(link).toHaveClass('aui-md-a', 'text-[var(--app-link)]')
    })

    it('recognizes a URL split across syntax-highlight spans', () => {
        const url = 'https://example.com/highlighted'
        render(
            <I18nProvider>
                <CodeHeader language="text" code={url} />
                <Pre><span><span>https://</span>example.com/highlighted</span></Pre>
            </I18nProvider>
        )

        expect(screen.getByRole('link', { name: url })).toHaveAttribute('href', url)
        expect(document.querySelector('.aui-md-pre')).toBeNull()
    })

    it('also links a single URL in a mermaid-fenced block', () => {
        const url = 'https://example.com/mermaid-url'
        const Mermaid = MARKDOWN_COMPONENTS_BY_LANGUAGE.mermaid.SyntaxHighlighter as ComponentType<{ code: string }>
        render(<I18nProvider><Mermaid code={url} /></I18nProvider>)

        expect(screen.getByRole('link', { name: url })).toHaveAttribute('href', url)
    })

    it('keeps ordinary code blocks as code cards', () => {
        const { container } = renderCodeBlock('const answer = 42', 'typescript')

        expect(screen.queryByRole('link')).toBeNull()
        expect(container.querySelector('.aui-code-shell-header')).not.toBeNull()
        expect(container.querySelector('.aui-md-pre')?.textContent).toBe('const answer = 42')
    })

    it('keeps multi-line and mixed-content blocks as code cards', () => {
        const multi = 'https://example.com\nhttps://example.org'
        const first = renderCodeBlock(multi)
        expect(screen.queryByRole('link')).toBeNull()
        expect(first.container.querySelector('.aui-md-pre')?.textContent).toBe(multi)
        first.unmount()

        const mixed = 'See https://example.com for details'
        const second = renderCodeBlock(mixed)
        expect(screen.queryByRole('link')).toBeNull()
        expect(second.container.querySelector('.aui-md-pre')?.textContent).toBe(mixed)
    })
})
