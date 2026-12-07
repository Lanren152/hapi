import { readFileSync } from 'node:fs'
import { join, resolve } from 'node:path'
import type { ComponentType } from 'react'
import { describe, expect, it, vi } from 'vitest'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { parseRichBlock, type RichBlock } from '@hapi/protocol'
import { RichBlockCard } from '@/components/assistant-ui/rich-block'
import { MARKDOWN_COMPONENTS_BY_LANGUAGE } from '@/components/assistant-ui/markdown-text'
import { MarkdownRenderer } from '@/components/MarkdownRenderer'
import { HappyChatProvider, type HappyChatContextValue } from '@/components/AssistantChat/context'
import { I18nProvider } from '@/lib/i18n-context'
import type { ApiClient } from '@/api/client'

const fixturesDir = resolve(process.cwd(), '../shared/fixtures/rich-block')
const readFixture = (name: string) => readFileSync(join(fixturesDir, name), 'utf8').trim()

function parseFixture(name: string): RichBlock {
    const parsed = parseRichBlock(readFixture(name))
    if (!parsed.ok) throw new Error(`fixture ${name} did not parse: ${parsed.error}`)
    return parsed.block
}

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

function renderCard(name: string, chat?: HappyChatContextValue) {
    const card = (
        <I18nProvider>
            <RichBlockCard block={parseFixture(name)} />
        </I18nProvider>
    )
    return render(chat ? <HappyChatProvider value={chat}>{card}</HappyChatProvider> : card)
}

function renderMarkdown(content: string) {
    return render(
        <I18nProvider>
            <MarkdownRenderer standalone content={content} />
        </I18nProvider>
    )
}

describe('RichBlockCard — metric', () => {
    it('renders title, value and delta', () => {
        const { container } = renderCard('metric.json')

        expect(container.querySelector('[data-hapi-rich-block="metric"]')).not.toBeNull()
        expect(screen.getByText('营业收入')).toBeInTheDocument()
        expect(screen.getByText('12.8 亿')).toBeInTheDocument()
        expect(screen.getByText('+18.6%')).toBeInTheDocument()
    })
})

describe('RichBlockCard — table', () => {
    it('renders declared columns, rows and alignment', () => {
        const { container } = renderCard('table.json')
        const table = container.querySelector('[data-hapi-rich-block="table"]')

        expect(table).not.toBeNull()
        expect(Array.from(table!.querySelectorAll('th')).map((cell) => cell.textContent)).toEqual([
            '年份',
            '净利润',
            '同比',
        ])
        expect(Array.from(table!.querySelectorAll('tbody tr')).map((row) =>
            Array.from(row.querySelectorAll('td')).map((cell) => cell.textContent)
        )).toEqual([
            ['2023', '120', '—'],
            ['2024', '160', '+33.3%'],
            ['2025', '210', '+31.3%'],
        ])
        expect(table!.querySelectorAll('th')[1]).toHaveClass('text-right')
    })
})

describe('RichBlockCard — callout', () => {
    it('renders title and body as text, never HTML', () => {
        const parsed = parseRichBlock(JSON.stringify({
            v: 1,
            type: 'callout',
            tone: 'danger',
            title: '注意',
            body: '<img src=x onerror="alert(1)"> 不要执行',
        }))
        if (!parsed.ok) throw new Error(parsed.error)
        const { container } = render(
            <I18nProvider>
                <RichBlockCard block={parsed.block} />
            </I18nProvider>
        )

        expect(container.querySelector('img')).toBeNull()
        expect(screen.getByText('<img src=x onerror="alert(1)"> 不要执行')).toBeInTheDocument()
    })
})

describe('RichBlockCard — actions', () => {
    it('is read-only without a send context', () => {
        renderCard('actions.json')

        for (const button of screen.getAllByRole('button')) {
            expect(button).toBeDisabled()
        }
    })

    it('sends the preset message through the chat context', async () => {
        const onSendMessage = vi.fn()
        renderCard('actions.json', chatContext({ onSendMessage }))

        fireEvent.click(screen.getByRole('button', { name: '刷新数据' }))

        await waitFor(() => expect(onSendMessage).toHaveBeenCalledWith('刷新最新数据'))
        expect(onSendMessage).toHaveBeenCalledTimes(1)
    })

    it('disables actions while the session is inactive', () => {
        renderCard('actions.json', chatContext({ disabled: true, onSendMessage: vi.fn() }))

        for (const button of screen.getAllByRole('button')) {
            expect(button).toBeDisabled()
        }
    })
})

describe('RichBlockCard — additional display blocks', () => {
    it('renders a metrics group', () => {
        const { container } = renderCard('metrics.json')
        expect(container.querySelector('[data-hapi-rich-block="metrics"]')).not.toBeNull()
        expect(screen.getByText('营业收入')).toBeInTheDocument()
        expect(screen.getByText('12.8 亿')).toBeInTheDocument()
        expect(container.querySelectorAll('[data-hapi-rich-block="metrics"] svg')).toHaveLength(2)
    })

    it('renders progress with steps', () => {
        const { container } = renderCard('progress.json')
        const progress = container.querySelector('[data-hapi-rich-block="progress"]')
        expect(progress).not.toBeNull()
        expect(progress!.querySelector('[role="progressbar"]')).not.toBeNull()
        expect(screen.getByText('打包')).toBeInTheDocument()
    })

    it('renders timeline, ranking and tags', () => {
        const timeline = renderCard('timeline.json')
        expect(timeline.container.querySelector('[data-hapi-rich-block="timeline"]')).not.toBeNull()
        expect(screen.getByText('发现异常')).toBeInTheDocument()

        const ranking = renderCard('ranking.json')
        expect(ranking.container.querySelector('[data-hapi-rich-block="ranking"]')).not.toBeNull()
        expect(screen.getByText('中际旭创')).toBeInTheDocument()

        const tags = renderCard('tags.json')
        expect(tags.container.querySelector('[data-hapi-rich-block="tags"]')).not.toBeNull()
        expect(screen.getByText('高股息')).toBeInTheDocument()
    })

    it('renders citations, gallery, details and comparison', () => {
        const citations = renderCard('citations.json')
        expect(citations.container.querySelector('[data-hapi-rich-block="citations"]')).not.toBeNull()
        expect(screen.getByRole('link', { name: '公司 2025 年年度报告' })).toHaveAttribute(
            'href',
            'https://example.com/annual-report',
        )

        const gallery = renderCard('gallery.json')
        expect(gallery.container.querySelector('[data-hapi-rich-block="gallery"]')).not.toBeNull()
        expect(gallery.container.querySelectorAll('img')).toHaveLength(2)

        const details = renderCard('details.json')
        expect(details.container.querySelector('[data-hapi-rich-block="details"]')).not.toBeNull()
        expect(screen.getByText('计算口径')).toBeInTheDocument()

        const comparison = renderCard('comparison.json')
        expect(comparison.container.querySelector('[data-hapi-rich-block="comparison"]')).not.toBeNull()
        expect(screen.getByText('方案 A')).toBeInTheDocument()
    })
})

describe('RichBlockCard — interactive table', () => {
    it('filters rows and sorts by column', () => {
        const { container } = renderCard('table-interactive.json')
        const table = container.querySelector('[data-hapi-rich-block="table"]')
        expect(table).not.toBeNull()

        const filter = screen.getByLabelText('Filter rows')
        fireEvent.change(filter, { target: { value: '2024' } })
        expect(screen.queryByText('2023')).not.toBeInTheDocument()
        expect(screen.getByText('2024')).toBeInTheDocument()

        fireEvent.change(filter, { target: { value: '' } })
        fireEvent.click(screen.getByRole('button', { name: /年份/ }))
        fireEvent.click(screen.getByRole('button', { name: /年份/ }))
        const firstRow = table!.querySelector('tbody tr')
        expect(firstRow?.textContent).toContain('2025')
    })
})

describe('RichBlockCard — source and footnotes', () => {
    it('renders source notes and footnotes', () => {
        const source = renderCard('source.json')
        expect(source.container.querySelector('[data-hapi-rich-block="source"]')).not.toBeNull()
        expect(screen.getByRole('link', { name: /数据来自/ })).toHaveAttribute(
            'href',
            'https://example.com/annual-report',
        )

        const footnotes = renderCard('footnotes.json')
        expect(footnotes.container.querySelector('[data-hapi-rich-block="footnotes"]')).not.toBeNull()
        expect(screen.getByText('营业收入为合并报表口径。')).toBeInTheDocument()
    })

    it('renders a structured link card', () => {
        const { container } = renderCard('link.json')
        const link = container.querySelector('[data-hapi-rich-block="link"]')
        expect(link).not.toBeNull()
        expect(link).toHaveAttribute('href', 'https://example.com/annual-report')
        expect(screen.getByText('公司 2025 年年度报告')).toBeInTheDocument()
    })
})

describe('RichBlockCard — chart', () => {
    it('renders an accessible chart with series and values', () => {
        const { container } = renderCard('chart.json')

        const chart = container.querySelector('[data-hapi-rich-block="chart"]')
        expect(chart).not.toBeNull()
        expect(chart!.querySelector('svg')).not.toBeNull()
        expect(chart!.querySelectorAll('polyline')).toHaveLength(2)
        expect(screen.getByText('净利润')).toBeInTheDocument()
        expect(screen.getByText('扣非净利润')).toBeInTheDocument()
        expect(chart!.querySelector('svg')?.getAttribute('aria-label')).toContain('2025 净利润 210百万')
    })
})

describe('RichBlockCard — artifact', () => {
    it('is read-only without an artifact context', () => {
        renderCard('artifact.json')

        expect(screen.getByText('季度复盘')).toBeInTheDocument()
        expect(screen.getByTitle('reports/2026-Q3-review.md')).toBeInTheDocument()
        expect(screen.getByRole('button', { name: 'Open artifact' })).toBeDisabled()
    })

    it('opens the artifact path through the chat context', () => {
        const onOpenArtifact = vi.fn()
        renderCard('artifact.json', chatContext({ onOpenArtifact }))

        fireEvent.click(screen.getByRole('button', { name: 'Open artifact' }))

        expect(onOpenArtifact).toHaveBeenCalledWith('reports/2026-Q3-review.md', 'markdown')
    })
})

describe('RichBlockCard — choice', () => {
    it('sends the picked option message through the chat context', async () => {
        const onSendMessage = vi.fn().mockResolvedValue(undefined)
        renderCard('choice.json', chatContext({ onSendMessage }))

        fireEvent.click(screen.getByRole('button', { name: '现在发' }))

        await waitFor(() => expect(onSendMessage).toHaveBeenCalledWith('现在发，按原计划出发版包'))
        await waitFor(() => expect(screen.getByText('Sent: 现在发，按原计划出发版包')).toBeInTheDocument())
    })

    it('stays read-only without a send context', () => {
        renderCard('choice.json')
        expect(screen.getByRole('button', { name: '现在发' })).toBeDisabled()
    })
})

describe('RichBlockCard — confirm', () => {
    it('sends the cancel message from the first button', async () => {
        const onSendMessage = vi.fn().mockResolvedValue(undefined)
        renderCard('confirm.json', chatContext({ onSendMessage }))

        fireEvent.click(screen.getByRole('button', { name: '取消' }))

        await waitFor(() => expect(onSendMessage).toHaveBeenCalledWith('取消，不要重置'))
    })

    it('sends the confirm message', async () => {
        const onSendMessage = vi.fn().mockResolvedValue(undefined)
        renderCard('confirm.json', chatContext({ onSendMessage }))

        fireEvent.click(screen.getByRole('button', { name: '确认丢弃' }))

        await waitFor(() => expect(onSendMessage).toHaveBeenCalledWith('确认执行强制重置，丢弃未提交改动'))
    })
})

describe('MarkdownRenderer standalone — hapi-block fences', () => {
    const fence = (json: string) => `\`\`\`hapi-block\n${json}\n\`\`\``

    it('renders a valid fence as a rich card without the code header', () => {
        const { container } = renderMarkdown(`营收：\n\n${fence(readFixture('metric.json'))}`)

        expect(container.querySelector('[data-hapi-rich-block="metric"]')).not.toBeNull()
        expect(container.querySelector('.aui-code-shell-header')).toBeNull()
        expect(container.querySelector('[data-hapi-code-body]')).toBeNull()
    })

    it('falls back to the ordinary code block for invalid JSON', () => {
        const { container } = renderMarkdown(fence('{"v":1,"type":"metric"'))

        expect(container.querySelector('[data-hapi-rich-block]')).toBeNull()
        expect(container.querySelector('.aui-code-shell-header')).not.toBeNull()
        expect(container.querySelector('[data-hapi-code-body]')).not.toBeNull()
    })

    it('falls back for unknown types and extra fields', () => {
        for (const name of ['invalid-unknown-type.json', 'invalid-extra-field.json']) {
            const { container, unmount } = renderMarkdown(fence(readFixture(name)))
            expect(container.querySelector('[data-hapi-rich-block]')).toBeNull()
            expect(container.querySelector('[data-hapi-code-body]')).not.toBeNull()
            unmount()
        }
    })

    it('falls back while a fence is still half-written', () => {
        const { container } = renderMarkdown('```hapi-block\n{"v":1,"type":"metric","value":"12"')

        expect(container.querySelector('[data-hapi-rich-block]')).toBeNull()
        expect(container.querySelector('[data-hapi-code-body]')).not.toBeNull()
    })

    it('falls back for oversized blocks', () => {
        const { container } = renderMarkdown(fence(JSON.stringify({
            v: 1,
            type: 'callout',
            tone: 'info',
            body: 'x'.repeat(20 * 1024),
        })))

        expect(container.querySelector('[data-hapi-rich-block]')).toBeNull()
        expect(container.querySelector('[data-hapi-code-body]')).not.toBeNull()
    })
})

describe('MARKDOWN_COMPONENTS_BY_LANGUAGE hapi-block overrides', () => {
    type FenceProps = { language: string; code: string }
    const HapiBlock = MARKDOWN_COMPONENTS_BY_LANGUAGE['hapi-block']
    const Header = HapiBlock.CodeHeader as ComponentType<FenceProps>
    const Body = HapiBlock.SyntaxHighlighter as ComponentType<FenceProps>

    it('suppresses the code header only for valid blocks', () => {
        const valid = render(
            <I18nProvider>
                <Header language="hapi-block" code={readFixture('metric.json')} />
            </I18nProvider>
        )
        expect(valid.container.querySelector('.aui-code-shell-header')).toBeNull()
        valid.unmount()

        const invalid = render(
            <I18nProvider>
                <Header language="hapi-block" code={'{'} />
            </I18nProvider>
        )
        expect(invalid.container.querySelector('.aui-code-shell-header')).not.toBeNull()
    })

    it('renders valid blocks as cards and invalid blocks as code', () => {
        const valid = render(
            <I18nProvider>
                <Body language="hapi-block" code={readFixture('callout.json')} />
            </I18nProvider>
        )
        expect(valid.container.querySelector('[data-hapi-rich-block="callout"]')).not.toBeNull()
        valid.unmount()

        const invalid = render(
            <I18nProvider>
                <Body language="hapi-block" code={'{'} />
            </I18nProvider>
        )
        expect(invalid.container.querySelector('[data-hapi-rich-block]')).toBeNull()
        expect(invalid.container.querySelector('[data-hapi-code-body]')).not.toBeNull()
    })
})
