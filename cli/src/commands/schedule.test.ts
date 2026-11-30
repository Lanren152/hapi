import { describe, expect, it } from 'vitest'
import { parseScheduleArgs } from './schedule'

describe('hapi schedule parser', () => {
    it('parses list and --json', () => {
        expect(parseScheduleArgs(['list', '--json'])).toMatchObject({
            action: 'list',
            json: true
        })
    })

    it('parses create flags including equals forms', () => {
        expect(parseScheduleArgs([
            'create',
            '--title', '吃药',
            '--kind', 'weekly',
            '--at', '09:30',
            '--weekdays', '1,3,5',
            '--run-mode', 'agent',
            '--prompt', '整理资料',
            '--session', 'session-1',
            '--description', '每周三次',
            '--output', 'D:\\rain\\out',
            '--enabled=false'
        ])).toMatchObject({
            action: 'create',
            title: '吃药',
            kind: 'weekly',
            at: '09:30',
            weekdays: '1,3,5',
            runMode: 'agent',
            prompt: '整理资料',
            session: 'session-1',
            description: '每周三次',
            output: 'D:\\rain\\out',
            enabled: false
        })
    })

    it('parses update ids and numeric fields', () => {
        expect(parseScheduleArgs([
            'update', 'schedule-1',
            '--month-day=31',
            '--interval-ms', '120000'
        ])).toMatchObject({
            action: 'update',
            id: 'schedule-1',
            monthDay: 31,
            intervalMs: 120000
        })
    })

    it('parses --alias for create and update', () => {
        expect(parseScheduleArgs([
            'update', 'schedule-1', '--alias', '晨间整理'
        ])).toMatchObject({ action: 'update', id: 'schedule-1', alias: '晨间整理' })
        expect(parseScheduleArgs([
            'create', '--title', 'daily.js', '--alias', '内容日报', '--kind', 'daily', '--at', '09:35'
        ])).toMatchObject({ action: 'create', title: 'daily.js', alias: '内容日报' })
    })

    it('parses enable and disable with an id or alias', () => {
        expect(parseScheduleArgs(['enable', '抖音监控'])).toMatchObject({
            action: 'enable',
            id: '抖音监控'
        })
        expect(parseScheduleArgs(['disable', 'schedule-1'])).toMatchObject({
            action: 'disable',
            id: 'schedule-1'
        })
    })

    it('parses ignore, unignore, and restore', () => {
        expect(parseScheduleArgs(['ignore', '抖音监控'])).toMatchObject({
            action: 'ignore',
            id: '抖音监控'
        })
        expect(parseScheduleArgs(['unignore', 'schedule-1'])).toMatchObject({
            action: 'unignore',
            id: 'schedule-1'
        })
        expect(parseScheduleArgs(['restore', 'schedule-1'])).toMatchObject({
            action: 'restore',
            id: 'schedule-1'
        })
        expect(() => parseScheduleArgs(['restore'])).toThrow('requires an id or alias')
    })

    it('parses retime with at/weekdays/month-day', () => {
        expect(parseScheduleArgs([
            'retime', '抖音监控', '--at', '08:30', '--weekdays', '1,3,5', '--month-day=15'
        ])).toMatchObject({
            action: 'retime',
            id: '抖音监控',
            at: '08:30',
            weekdays: '1,3,5',
            monthDay: 15
        })
        expect(() => parseScheduleArgs(['retime', '抖音监控'])).toThrow('requires --at')
    })

    it('rejects missing ids, required create fields, and unknown flags', () => {
        expect(() => parseScheduleArgs(['update'])).toThrow('requires an id')
        expect(() => parseScheduleArgs(['enable'])).toThrow('requires an id or alias')
        expect(() => parseScheduleArgs(['disable'])).toThrow('requires an id or alias')
        expect(() => parseScheduleArgs(['create', '--title', 'x'])).toThrow('--kind')
        expect(() => parseScheduleArgs(['create', '--kind', 'daily'])).toThrow('--title')
        expect(() => parseScheduleArgs(['list', '--bogus', 'x'])).toThrow('unknown flag')
        expect(() => parseScheduleArgs(['create', '--title', 'x', '--kind', 'logon'])).toThrow('daily|weekly')
        expect(() => parseScheduleArgs(['create', '--title', 'x', '--kind', 'daily', '--enabled', 'maybe']))
            .toThrow('true|false')
    })
})
