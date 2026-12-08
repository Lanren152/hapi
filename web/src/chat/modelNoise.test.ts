import { describe, expect, it } from 'vitest'
import { stripModelNoise } from '@/chat/modelNoise'

describe('stripModelNoise', () => {
    it('drops lines that only carry DSML tags', () => {
        const text = '表格在这里。\n\n</ | DSML | parameter>\n</ | DSML | invoke>\n</ | DSML | calls>'
        expect(stripModelNoise(text)).toBe('表格在这里。')
    })

    it('removes an inline tag and keeps the content', () => {
        expect(stripModelNoise('结果如下</ | DSML | invoke>')).toBe('结果如下')
    })

    it('keeps paragraph spacing of untouched text', () => {
        const text = '第一段\n\n第二段'
        expect(stripModelNoise(text)).toBe(text)
    })

    it('leaves honest mentions of the word alone', () => {
        const text = '模型用的是 DSML 语法，这里只是说明。'
        expect(stripModelNoise(text)).toBe(text)
    })
})
