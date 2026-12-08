import { describe, expect, test } from 'bun:test'
import { plainPreviewText } from './preview'

const OPENUI = [
    '```openui',
    '$agents = ["Claude", "Codex"]',
    'cmp = Compare($agents, [["Token", "41M", "12M"]])',
    'root = Panel([cmp], "Agent 对比")',
    '```'
].join('\n')

describe('plainPreviewText', () => {
    test('collapses an openui fence to the card title', () => {
        expect(plainPreviewText(`三天用量如下。\n\n${OPENUI}\n\n结论见下。`)).toBe(
            '三天用量如下。\n\n卡片「Agent 对比」\n\n结论见下。'
        )
    })

    test('collapses a hapi-block fence to its type and title', () => {
        const block = '```hapi-block\n{"v":1,"type":"table","title":"明细","columns":[{"key":"a","label":"A"}],"rows":[]}\n```'
        expect(plainPreviewText(block)).toBe('表格「明细」')
    })

    test('a broken card still labels instead of dumping source', () => {
        expect(plainPreviewText('```openui\nroot = Panel(\n```')).toBe('卡片')
        expect(plainPreviewText('```hapi-block\n{not json}\n```')).toBe('卡片')
    })

    test('a fence still streaming is collapsed too', () => {
        // 半截程序解析不出标题，退成「卡片」也比甩出源码强。
        expect(plainPreviewText('先看用量\n```openui\nroot = Panel([cmp], "本周用量"')).toBe(
            '先看用量\n卡片'
        )
        expect(plainPreviewText('先看用量\n```openui\nroot = Panel([cmp], "本周用量")\n别的')).toBe(
            '先看用量\n卡片「本周用量」'
        )
    })

    test('plain text and other code fences are left alone', () => {
        const text = '跑一下\n```bash\nls -l\n```\n就这样'
        expect(plainPreviewText(text)).toBe(text)
    })
})
