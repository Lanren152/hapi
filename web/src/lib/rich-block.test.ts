import { readFileSync } from 'node:fs'
import { join, resolve } from 'node:path'
import { describe, expect, it } from 'vitest'
import { RICH_BLOCK_MAX_BYTES } from '@hapi/protocol'
import {
    richBlockCopyText,
    richBlockSummary,
    splitRichBlockMarkdown,
} from '@/lib/rich-block'

const fixturesDir = resolve(process.cwd(), '../shared/fixtures/rich-block')
const readFixture = (name: string) => readFileSync(join(fixturesDir, name), 'utf8').trim()

function fence(json: string, info = 'hapi-block'): string {
    return `\`\`\`${info}\n${json}\n\`\`\``
}

describe('splitRichBlockMarkdown', () => {
    it.each([
        ['metric.json', 'metric'],
        ['metrics.json', 'metrics'],
        ['progress.json', 'progress'],
        ['timeline.json', 'timeline'],
        ['ranking.json', 'ranking'],
        ['table.json', 'table'],
        ['table-interactive.json', 'table'],
        ['callout.json', 'callout'],
        ['actions.json', 'actions'],
        ['citations.json', 'citations'],
        ['source.json', 'source'],
        ['footnotes.json', 'footnotes'],
        ['qr.json', 'qr'],
        ['link.json', 'link'],
        ['gallery.json', 'gallery'],
        ['tags.json', 'tags'],
        ['details.json', 'details'],
        ['comparison.json', 'comparison'],
        ['chart.json', 'chart'],
        ['chart-pie.json', 'chart'],
        ['chart-gauge.json', 'chart'],
        ['chart-scatter.json', 'chart'],
        ['chart-heatmap.json', 'chart'],
        ['artifact.json', 'artifact'],
    ])('splits valid fixture %s into a rich part', (name, type) => {
        const markdown = `Intro\n\n${fence(readFixture(name))}\n\nOutro`
        const parts = splitRichBlockMarkdown(markdown)

        expect(parts.map((part) => part.kind)).toEqual(['markdown', 'rich', 'markdown'])
        const rich = parts[1]
        expect(rich?.kind).toBe('rich')
        if (rich?.kind === 'rich') expect(rich.block.type).toBe(type)
        expect(parts[0]?.kind === 'markdown' && parts[0].text).toBe('Intro\n\n')
        expect(parts[2]?.kind === 'markdown' && parts[2].text).toBe('\nOutro')
    })

    it('leaves unknown-type and extra-field fixtures as Markdown', () => {
        for (const name of ['invalid-unknown-type.json', 'invalid-extra-field.json']) {
            const markdown = fence(readFixture(name))
            const parts = splitRichBlockMarkdown(markdown)
            expect(parts).toEqual([{ kind: 'markdown', text: markdown }])
        }
    })

    it('leaves invalid JSON, unmetered fences and oversized blocks as Markdown', () => {
        const invalidJson = fence('{"v":1,"type":"metric"')
        expect(splitRichBlockMarkdown(invalidJson)).toEqual([{ kind: 'markdown', text: invalidJson }])

        const oversized = fence(JSON.stringify({
            v: 1,
            type: 'callout',
            tone: 'info',
            body: 'x'.repeat(RICH_BLOCK_MAX_BYTES),
        }))
        expect(splitRichBlockMarkdown(oversized)).toEqual([{ kind: 'markdown', text: oversized }])
    })

    it('leaves a half-written fence (streaming) as Markdown', () => {
        const half = '```hapi-block\n{"v":1,"type":"metric","value":"12"'
        expect(splitRichBlockMarkdown(half)).toEqual([{ kind: 'markdown', text: half }])
    })

    it('does not interpret a hapi-block line nested in an ordinary code fence', () => {
        const nested = '```ts\n```hapi-block\n{"v":1,"type":"metric","value":"1"}\n```\n```'
        expect(splitRichBlockMarkdown(nested)).toEqual([{ kind: 'markdown', text: nested }])
    })

    it('accepts tilde fences and case-insensitive info strings', () => {
        const markdown = `~~~HAPI-BLOCK\n${readFixture('metric.json')}\n~~~`
        const parts = splitRichBlockMarkdown(markdown)
        expect(parts.map((part) => part.kind)).toEqual(['rich'])
    })
})

describe('richBlockSummary', () => {
    it('summarizes each block type for copy', () => {
        expect(richBlockSummary(parse(readFixture('metric.json')))).toBe('营业收入 · 12.8 亿 · +18.6%')
        expect(richBlockSummary(parse(readFixture('callout.json')))).toBe(
            '利润率承压：营收增速高于利润增速，需要检查成本费用、毛利率和现金流。'
        )
        expect(richBlockSummary(parse(readFixture('actions.json')))).toBe('下一步：看详细分析 / 刷新数据')
        expect(richBlockSummary(parse(readFixture('chart.json')))).toBe([
            '利润变化',
            '2023 净利润 120百万，扣非净利润 110百万',
            '2024 净利润 160百万，扣非净利润 148百万',
            '2025 净利润 210百万，扣非净利润 190百万',
        ].join('\n'))
        expect(richBlockSummary(parse(readFixture('artifact.json')))).toBe(
            '季度复盘 · 营收、成本与现金流的季度汇总，附下季度行动项。 · reports/2026-Q3-review.md'
        )
        expect(richBlockSummary(parse(readFixture('metrics.json')))).toBe([
            '关键指标',
            '营业收入 · 12.8 亿 · +18.6%',
            '归母净利润 · 2.16 亿 · +12.3%',
            '经营现金流 · 1.94 亿 · +7.2%',
        ].join('\n'))
        expect(richBlockSummary(parse(readFixture('progress.json')))).toBe([
            '构建进度 · 68% · 3 / 5 步',
            'done 编译',
            'done 测试',
            'active 打包',
            'pending 安装',
        ].join('\n'))
        expect(richBlockSummary(parse(readFixture('timeline.json')))).toBe([
            '今天的处理',
            '09:12 发现异常 Hub 健康检查超时。',
            '09:18 重启服务 Hub 恢复，端口 3006 正常。',
            '09:26 复核 17 个会话仍然在线。',
        ].join('\n'))
        expect(richBlockSummary(parse(readFixture('ranking.json')))).toBe([
            '本周涨幅',
            '1. 中际旭创 12.4%（+2.1）',
            '2. 沪电股份 9.8%（+1.2）',
            '3. 某银行 -2.6%（-0.8）',
        ].join('\n'))
        expect(richBlockSummary(parse(readFixture('table.json')))).toBe([
            '利润变化',
            '年份 | 净利润 | 同比',
            '2023 | 120 | —',
            '2024 | 160 | +33.3%',
            '2025 | 210 | +31.3%',
        ].join('\n'))
        expect(richBlockSummary(parse(readFixture('gallery.json')))).toBe('')
    })
})

describe('richBlockCopyText', () => {
    it('replaces a valid fence with a readable summary and keeps surrounding prose', () => {
        const markdown = `营收数据如下。\n\n${fence(readFixture('metric.json'))}\n\n以上。`
        expect(richBlockCopyText(markdown)).toBe('营收数据如下。\n\n营业收入 · 12.8 亿 · +18.6%\n\n以上。')
    })

    it('keeps invalid fences verbatim', () => {
        const markdown = fence(readFixture('invalid-unknown-type.json'))
        expect(richBlockCopyText(markdown)).toBe(markdown)
    })

    it('takes a valid block out of a json fence', () => {
        // Proxy-routed models keep wrapping the contract in ```json.
        const markdown = fence(readFixture('metric.json'), 'json')
        const parts = splitRichBlockMarkdown(markdown)
        expect(parts).toHaveLength(1)
        expect(parts[0]?.kind).toBe('rich')
    })

    it('takes a valid block out of an unlabelled fence', () => {
        const parts = splitRichBlockMarkdown(fence(readFixture('metric.json'), ''))
        expect(parts[0]?.kind).toBe('rich')
    })

    it('leaves ordinary json in the code block', () => {
        const plain = fence('{"name":"hapi","version":1}', 'json')
        const parts = splitRichBlockMarkdown(plain)
        expect(parts).toHaveLength(1)
        expect(parts[0]?.kind).toBe('markdown')
    })

    it('strips markdown images and html img tags but keeps code spans and fenced code', () => {
        const markdown = [
            '看这两张图：',
            '',
            '![现场照片](https://example.com/site-1.jpg "上午")',
            '',
            '<img src="https://example.com/site-2.jpg" alt="配电间" />',
            '',
            '这里是[年报](https://example.com/report)链接，`![保留](url)` 保持原样。',
            '',
            '```md',
            '![代码里的图片](https://example.com/in-code.png)',
            '```',
        ].join('\n')
        expect(richBlockCopyText(markdown)).toBe([
            '看这两张图：',
            '',
            '这里是[年报](https://example.com/report)链接，`![保留](url)` 保持原样。',
            '',
            '```md',
            '![代码里的图片](https://example.com/in-code.png)',
            '```',
        ].join('\n'))
    })

    it('drops inline, reference and html images without leaving stray spacing', () => {
        expect(richBlockCopyText('请看 ![示意图](https://example.com/a.png) 后面。')).toBe('请看后面。')
        expect(richBlockCopyText('A ![img](a.png) B')).toBe('A B')
        expect(richBlockCopyText('前文\n![图](https://example.com/a.png)\n后文')).toBe('前文\n后文')
        expect(richBlockCopyText('查看 <img src="a.png" alt="图" /> 详情')).toBe('查看详情')
        expect(richBlockCopyText('点击[![现场照片](https://example.com/a.jpg)](https://example.com/photo)查看')).toBe('点击查看')
        expect(richBlockCopyText('> ![引用图](https://example.com/quote.png)\n\n正文')).toBe('正文')
        expect(richBlockCopyText('- ![列表图](https://example.com/list.png)\n- 保留条目')).toBe('- 保留条目')

        const reference = [
            '参考图：',
            '',
            '![街景][street]',
            '',
            '[street]: https://example.com/street.jpg "街景标题"',
            '',
            '继续。',
        ].join('\n')
        expect(richBlockCopyText(reference)).toBe('参考图：\n\n继续。')
    })

    it('omits gallery cards from copy text', () => {
        const markdown = `前面的说明。\n\n${fence(readFixture('gallery.json'))}\n\n后面的结论。`
        const copy = richBlockCopyText(markdown)
        expect(copy).toBe('前面的说明。\n\n后面的结论。')
        expect(copy).not.toContain('现场照片')
        expect(copy).not.toContain('东侧入口')
        expect(copy).not.toContain('example.com')
    })
})

function parse(json: string) {
    const part = splitRichBlockMarkdown(fence(json))[0]
    if (part?.kind !== 'rich') throw new Error('fixture did not parse')
    return part.block
}
