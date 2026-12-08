import { describe, expect, it, vi } from 'vitest'
import { fireEvent, render, screen } from '@testing-library/react'
import { OpenUiCard } from '@/components/assistant-ui/openui-block'
import { MarkdownRenderer } from '@/components/MarkdownRenderer'
import { HappyChatProvider, type HappyChatContextValue } from '@/components/AssistantChat/context'
import { I18nProvider } from '@/lib/i18n-context'
import type { ApiClient } from '@/api/client'

function chatContext(overrides: Partial<HappyChatContextValue> = {}): HappyChatContextValue {
    return {
        api: {} as ApiClient,
        sessionId: 'session-1',
        metadata: null,
        terminalToolDisplayMode: 'compact',
        disabled: false,
        showSessionSummaryInChat: false,
        onRefresh: () => {},
        hasMoreMessages: false,
        isSyncingTail: false,
        isLoadingMoreMessages: false,
        loadOlderMessagesPreservingScroll: async () => 'loaded',
        ...overrides,
    }
}

const COMPARE = [
    'cmp = Compare(["Claude", "Codex"], [["Token", "41M", "12M"], ["耗时(h)", "6.5", "3.2"]], "本周用量")',
    'root = Panel([cmp], "Agent 对比")',
].join('\n')

const TREND = [
    'trend = Trend(["Token(M)"], [["12-06", 3.1], ["12-07", 14.8], ["12-08", 4.2]], "每日 Token")',
    'root = Panel([trend], "走势")',
].join('\n')

function renderCard(source: string, chat?: HappyChatContextValue) {
    const card = (
        <I18nProvider>
            <OpenUiCard source={source} />
        </I18nProvider>
    )
    return render(chat ? <HappyChatProvider value={chat}>{card}</HappyChatProvider> : card)
}

describe('OpenUiCard', () => {
    it('renders one panel surface with a table by default', () => {
        const { container } = renderCard(COMPARE)
        expect(container.querySelector('[data-hapi-openui="panel"]')).not.toBeNull()
        expect(screen.getByText('Agent 对比')).toBeInTheDocument()
        expect(screen.getByText('本周用量')).toBeInTheDocument()
        const headers = Array.from(container.querySelectorAll('thead th')).map((cell) => cell.textContent)
        expect(headers).toEqual(['', 'Claude', 'Codex'])
        expect(screen.getByText('41M')).toBeInTheDocument()
    })

    it('switches to grouped bars locally, without another model turn', () => {
        const { container } = renderCard(COMPARE)
        const select = screen.getByLabelText('本周用量 版式')
        fireEvent.change(select, { target: { value: 'groupedBar' } })
        expect(container.querySelector('table')).toBeNull()
        expect(screen.getAllByText('Claude').length).toBeGreaterThan(0)
        expect(screen.getByText('6.5')).toBeInTheDocument()
    })

    it('reports the delta as a percent of the first column', () => {
        renderCard(COMPARE)
        fireEvent.change(screen.getByLabelText('本周用量 版式'), { target: { value: 'delta' } })
        expect(screen.getByText('-71%')).toBeInTheDocument()
        expect(screen.getByText('-51%')).toBeInTheDocument()
    })

    it('sends ToAssistant button presses through the chat context', () => {
        const onSendMessage = vi.fn()
        renderCard(
            ['btn = Button("看用量", @ToAssistant("打开用量统计"))', 'root = Panel([btn], "动作")'].join('\n'),
            chatContext({ onSendMessage } as Partial<HappyChatContextValue>),
        )
        fireEvent.click(screen.getByRole('button', { name: '看用量' }))
        expect(onSendMessage).toHaveBeenCalledWith('打开用量统计')
    })

    it('returns nothing for a program that cannot be drawn', () => {
        const { container } = renderCard('root = NotAComponent("x")')
        expect(container.querySelector('[data-hapi-openui="panel"]')).toBeNull()
    })

    it('renders a trend as a labelled chart', () => {
        renderCard(
            [
                'trend = Trend(["Token(M)"], [["12-02", 3.1], ["12-03", 14.8]], "每日 Token")',
                'root = Panel([trend], "走势")',
            ].join('\n'),
        )
        const svg = document.querySelector('svg[role="img"]')
        expect(svg).not.toBeNull()
        expect(svg!.getAttribute('aria-label')).toContain('12-03')
        expect(screen.getByText('Token(M)')).toBeInTheDocument()
    })

    it('reads one point when its column is tapped', () => {
        const { container } = renderCard(TREND)
        fireEvent.click(screen.getByRole('button', { name: /^12-07/ }))
        expect(container.querySelector('[aria-live="polite"]')?.textContent).toBe('12-07 · 14.8')
        fireEvent.click(screen.getByRole('button', { name: /^12-07/ }))
        expect(container.querySelector('[aria-live="polite"]')).toBeNull()
    })

    it('gives the lead line more weight than body copy', () => {
        const { container } = renderCard(
            'root = Panel([Text("结论句", style: "lead"), Text("正文句")], "结论")',
        )
        const paragraphs = Array.from(container.querySelectorAll('p'))
        const lead = paragraphs.find((p) => p.textContent === '结论句')
        const body = paragraphs.find((p) => p.textContent === '正文句')
        expect(lead?.className).toContain('font-semibold')
        expect(body?.className).not.toContain('font-semibold')
    })

    it('turns an openui fence into the card inside markdown', () => {
        const { container } = render(
            <I18nProvider>
                <MarkdownRenderer standalone content={'```openui\n' + COMPARE + '\n```'} />
            </I18nProvider>,
        )
        expect(container.querySelector('[data-hapi-openui="panel"]')).not.toBeNull()
    })

    it('keeps a broken fence as a code block', () => {
        const { container } = render(
            <I18nProvider>
                <MarkdownRenderer standalone content={'```openui\nroot = Text(\n```'} />
            </I18nProvider>,
        )
        expect(container.querySelector('[data-hapi-openui="panel"]')).toBeNull()
        expect(container.textContent).toContain('root = Text(')
    })
})
