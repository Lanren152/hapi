import { describe, expect, it } from 'vitest'
import { parseAgyUsage } from './providerUsage'

const FIXTURE = JSON.stringify({
    command: {
        data: {
            groups: [
                {
                    name: 'Gemini Models',
                    buckets: [
                        { id: 'gemini-weekly', window: 'weekly', remaining_fraction: 0.85 },
                        { id: 'gemini-5h', window: '5h', remaining_fraction: 0.42 }
                    ]
                },
                {
                    name: 'Claude and GPT models',
                    buckets: [
                        { id: '3p-weekly', window: 'weekly', remaining_fraction: 0.99 },
                        { id: '3p-5h', window: '5h', remaining_fraction: 0.97 }
                    ]
                }
            ]
        }
    }
})

describe('parseAgyUsage', () => {
    it('picks the family the session model belongs to', () => {
        const windows = parseAgyUsage(FIXTURE, 'Claude Opus 5.5')
        expect(windows.map((w) => w.id)).toEqual(['5h', 'weekly'])
        expect(windows[0].remainingPercent).toBe(97)
    })

    it('flattens every family when there is no session model', () => {
        const windows = parseAgyUsage(FIXTURE, null)
        expect(windows.map((w) => w.id)).toEqual([
            'gemini:5h',
            'claude/gpt:5h',
            'gemini:weekly',
            'claude/gpt:weekly'
        ])
        expect(windows[0].label).toBe('Gemini 5 小时')
        expect(windows[1].label).toBe('Claude/GPT 5 小时')
    })

    it('returns nothing when the payload has no groups', () => {
        expect(parseAgyUsage('{"command":{"data":{}}}', 'Gemini 4 Neon')).toEqual([])
    })
})
