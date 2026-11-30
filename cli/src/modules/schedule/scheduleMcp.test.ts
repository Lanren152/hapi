import { describe, expect, it } from 'vitest'
import type { AxiosInstance } from 'axios'
import {
    handleScheduleTool,
    scheduleInputSchema
} from './scheduleMcp'

describe('schedule MCP tool', () => {
    it('accepts the documented action and timing fields', () => {
        expect(scheduleInputSchema.parse({
            action: 'create',
            title: '吃药',
            kind: 'daily',
            atTime: '09:00',
            runMode: 'reminder'
        })).toMatchObject({ action: 'create', kind: 'daily' })

        expect(scheduleInputSchema.parse({
            action: 'update',
            id: 's1',
            enabled: false
        })).toMatchObject({ action: 'update', id: 's1', enabled: false })

        expect(scheduleInputSchema.parse({
            action: 'update',
            id: 's1',
            alias: '晨间整理'
        })).toMatchObject({ action: 'update', id: 's1', alias: '晨间整理' })
    })

    it('rejects invalid actions and kinds', () => {
        expect(() => scheduleInputSchema.parse({ action: 'set' })).toThrow()
        expect(() => scheduleInputSchema.parse({ action: 'create', kind: 'logon' })).toThrow()
    })

    it('validates required create/update ids before hitting the hub', async () => {
        await expect(handleScheduleTool({ action: 'create', title: 'x' } as never)).resolves.toMatchObject({
            isError: true
        })
        await expect(handleScheduleTool({ action: 'update' } as never)).resolves.toMatchObject({
            isError: true
        })
    })

    it('reuses the hub JWT flow for list', async () => {
        const http = {
            post: async (url: string) => ({
                status: url.endsWith('/api/auth') ? 200 : 500,
                data: { token: 'jwt' }
            }),
            get: async () => ({
                status: 200,
                data: { schedules: [], serverNow: 1 }
            })
        } as unknown as AxiosInstance

        const result = await handleScheduleTool(
            { action: 'list' },
            { apiUrl: 'http://hub.test', accessToken: 'token', http }
        )
        expect(result).toEqual({ text: 'no schedules', isError: false })
    })

    it('accepts enable/disable actions', () => {
        expect(scheduleInputSchema.parse({ action: 'enable', id: 's1' })).toMatchObject({
            action: 'enable',
            id: 's1'
        })
        expect(scheduleInputSchema.parse({ action: 'disable', id: '抖音监控' })).toMatchObject({
            action: 'disable'
        })
    })

    it('queues Windows run by alias instead of calling run', async () => {
        const posts: Array<{ url: string; body: unknown }> = []
        const http = {
            post: async (url: string, body: unknown) => {
                if (url.endsWith('/api/auth')) return { status: 200, data: { token: 'jwt' } }
                posts.push({ url, body })
                return {
                    status: 201,
                    data: {
                        command: {
                            id: 'c1',
                            scheduleId: 'w1',
                            action: 'run',
                            status: 'pending',
                            createdAt: 1
                        }
                    }
                }
            },
            get: async () => ({
                status: 200,
                data: {
                    schedules: [{
                        id: 'w1',
                        source: 'windows',
                        alias: '抖音监控',
                        title: 'DouyinMonitor',
                        kind: 'daily',
                        runMode: 'mirror',
                        enabled: true,
                        nextAt: null
                    }],
                    serverNow: 1
                }
            })
        } as unknown as AxiosInstance

        const result = await handleScheduleTool(
            { action: 'run', id: '抖音监控' },
            { apiUrl: 'http://hub.test', accessToken: 'token', http }
        )
        expect(result.isError).toBe(false)
        expect(result.text).toContain('queued run c1 pending')
        expect(posts).toHaveLength(1)
        expect(posts[0]?.url).toBe('http://hub.test/api/schedules/w1/commands')
        expect(posts[0]?.body).toEqual({ action: 'run' })
    })

    it('enables manual schedules and queues Windows enable', async () => {
        const patches: unknown[] = []
        const posts: Array<{ url: string; body: unknown }> = []
        const http = {
            post: async (url: string, body: unknown) => {
                if (url.endsWith('/api/auth')) return { status: 200, data: { token: 'jwt' } }
                posts.push({ url, body })
                return {
                    status: 201,
                    data: {
                        command: {
                            id: 'c2',
                            scheduleId: 'w1',
                            action: 'enable',
                            status: 'pending',
                            createdAt: 1
                        }
                    }
                }
            },
            patch: async (_url: string, body: unknown) => {
                patches.push(body)
                return {
                    status: 200,
                    data: {
                        schedule: {
                            id: 'm1',
                            source: 'manual',
                            title: '吃药',
                            kind: 'daily',
                            runMode: 'reminder',
                            enabled: true,
                            nextAt: null
                        }
                    }
                }
            },
            get: async () => ({
                status: 200,
                data: {
                    schedules: [
                        {
                            id: 'm1',
                            source: 'manual',
                            alias: '吃药提醒',
                            title: '吃药',
                            kind: 'daily',
                            runMode: 'reminder',
                            enabled: false,
                            nextAt: null
                        },
                        {
                            id: 'w1',
                            source: 'windows',
                            alias: '抖音监控',
                            title: 'DouyinMonitor',
                            kind: 'daily',
                            runMode: 'mirror',
                            enabled: false,
                            nextAt: null
                        }
                    ],
                    serverNow: 1
                }
            })
        } as unknown as AxiosInstance

        const options = { apiUrl: 'http://hub.test', accessToken: 'token', http }
        const manual = await handleScheduleTool({ action: 'enable', id: '吃药提醒' }, options)
        expect(manual.isError).toBe(false)
        expect(patches).toEqual([{ enabled: true }])

        const windows = await handleScheduleTool({ action: 'enable', id: '抖音监控' }, options)
        expect(windows.isError).toBe(false)
        expect(windows.text).toContain('queued enable c2 pending')
        expect(posts).toHaveLength(1)
        expect(posts[0]?.body).toEqual({ action: 'enable' })
    })

    it('rejects ambiguous aliases', async () => {
        const http = {
            post: async () => ({ status: 200, data: { token: 'jwt' } }),
            get: async () => ({
                status: 200,
                data: {
                    schedules: [
                        { id: 'a', alias: '同名', source: 'manual', title: 'a', kind: 'daily', runMode: 'reminder', enabled: true, nextAt: null },
                        { id: 'b', alias: '同名', source: 'manual', title: 'b', kind: 'daily', runMode: 'reminder', enabled: true, nextAt: null }
                    ],
                    serverNow: 1
                }
            })
        } as unknown as AxiosInstance
        const result = await handleScheduleTool(
            { action: 'run', id: '同名' },
            { apiUrl: 'http://hub.test', accessToken: 'token', http }
        )
        expect(result.isError).toBe(true)
        expect(result.text).toContain('multiple')
    })

    it('updates alias without sending title', async () => {
        let patchBody: unknown = null
        const http = {
            post: async (url: string) => ({
                status: url.endsWith('/api/auth') ? 200 : 500,
                data: { token: 'jwt' }
            }),
            patch: async (_url: string, body: unknown) => {
                patchBody = body
                return {
                    status: 200,
                    data: {
                        schedule: {
                            id: 's1',
                            title: 'daily.js',
                            alias: '内容日报',
                            kind: 'daily',
                            runMode: 'reminder',
                            enabled: true,
                            nextAt: null
                        }
                    }
                }
            }
        } as unknown as AxiosInstance

        const result = await handleScheduleTool(
            { action: 'update', id: 's1', alias: '内容日报' },
            { apiUrl: 'http://hub.test', accessToken: 'token', http }
        )
        expect(patchBody).toEqual({ alias: '内容日报' })
        expect(result.isError).toBe(false)
        expect(result.text).toContain('内容日报')
        expect(result.text).toContain('daily.js')
    })

    it('accepts ignore/unignore/restore actions', () => {
        expect(scheduleInputSchema.parse({ action: 'ignore', id: 's1' })).toMatchObject({
            action: 'ignore'
        })
        expect(scheduleInputSchema.parse({ action: 'unignore', id: 's1' })).toMatchObject({
            action: 'unignore'
        })
        expect(scheduleInputSchema.parse({ action: 'restore', id: 's1' })).toMatchObject({
            action: 'restore'
        })
    })

    it('hides ignored rows from list and patches ignore by alias', async () => {
        const patches: unknown[] = []
        const http = {
            post: async () => ({ status: 200, data: { token: 'jwt' } }),
            get: async () => ({
                status: 200,
                data: {
                    schedules: [
                        {
                            id: 's1',
                            alias: '在用',
                            title: 'active',
                            ignored: false,
                            source: 'manual',
                            kind: 'daily',
                            runMode: 'reminder',
                            enabled: true,
                            nextAt: null
                        },
                        {
                            id: 's2',
                            alias: '已收纳',
                            title: 'parked',
                            ignored: true,
                            source: 'manual',
                            kind: 'daily',
                            runMode: 'reminder',
                            enabled: true,
                            nextAt: null
                        }
                    ],
                    serverNow: 1
                }
            }),
            patch: async (_url: string, body: unknown) => {
                patches.push(body)
                return {
                    status: 200,
                    data: {
                        schedule: {
                            id: 's2',
                            alias: '已收纳',
                            title: 'parked',
                            ignored: true,
                            source: 'manual',
                            kind: 'daily',
                            runMode: 'reminder',
                            enabled: true,
                            nextAt: null
                        }
                    }
                }
            }
        } as unknown as AxiosInstance
        const options = { apiUrl: 'http://hub.test', accessToken: 'token', http }

        const list = await handleScheduleTool({ action: 'list' }, options)
        expect(list.text).toContain('active')
        expect(list.text).not.toContain('parked')

        const parked = await handleScheduleTool({ action: 'ignore', id: '已收纳' }, options)
        expect(parked.isError).toBe(false)
        expect(parked.text).toContain('ignored')
        expect(patches).toEqual([{ ignored: true }])
    })

    it('restores a deleted id when alias resolution misses', async () => {
        const restoredIds: string[] = []
        const http = {
            post: async (url: string) => {
                if (url.endsWith('/api/auth')) return { status: 200, data: { token: 'jwt' } }
                restoredIds.push(url)
                return {
                    status: 200,
                    data: {
                        schedule: {
                            id: 'deleted-1',
                            title: '旧提醒',
                            ignored: false,
                            source: 'manual',
                            kind: 'daily',
                            runMode: 'reminder',
                            enabled: true,
                            nextAt: null
                        }
                    }
                }
            },
            get: async () => ({ status: 200, data: { schedules: [], serverNow: 1 } })
        } as unknown as AxiosInstance

        const result = await handleScheduleTool(
            { action: 'restore', id: 'deleted-1' },
            { apiUrl: 'http://hub.test', accessToken: 'token', http }
        )
        expect(result.isError).toBe(false)
        expect(result.text).toContain('restored')
        expect(result.text).toContain('旧提醒')
        expect(restoredIds).toEqual(['http://hub.test/api/schedules/deleted-1/restore'])
    })

    it('accepts retime and branches Windows queue vs manual patch', async () => {
        expect(scheduleInputSchema.parse({
            action: 'retime',
            id: 's1',
            atTime: '08:30',
            weekdays: '1,3,5',
            monthDay: 15
        })).toMatchObject({ action: 'retime', atTime: '08:30' })

        const posts: Array<{ url: string; body: unknown }> = []
        const patches: unknown[] = []
        const http = {
            post: async (url: string, body: unknown) => {
                if (url.endsWith('/api/auth')) return { status: 200, data: { token: 'jwt' } }
                posts.push({ url, body })
                return {
                    status: 201,
                    data: {
                        command: {
                            id: 'c3',
                            scheduleId: 'w1',
                            action: 'retime',
                            status: 'pending',
                            createdAt: 1
                        }
                    }
                }
            },
            patch: async (_url: string, body: unknown) => {
                patches.push(body)
                return {
                    status: 200,
                    data: {
                        schedule: {
                            id: 'm1',
                            source: 'manual',
                            title: '吃药',
                            kind: 'daily',
                            runMode: 'reminder',
                            enabled: true,
                            nextAt: null
                        }
                    }
                }
            },
            get: async () => ({
                status: 200,
                data: {
                    schedules: [
                        {
                            id: 'w1',
                            source: 'windows',
                            alias: '抖音监控',
                            title: 'DouyinMonitor',
                            kind: 'daily',
                            runMode: 'mirror',
                            enabled: true,
                            nextAt: null
                        },
                        {
                            id: 'w2',
                            source: 'windows',
                            alias: '周报任务',
                            title: 'WeeklyTask',
                            kind: 'weekly',
                            runMode: 'mirror',
                            enabled: true,
                            nextAt: null
                        },
                        {
                            id: 'm1',
                            source: 'manual',
                            alias: '吃药提醒',
                            title: '吃药',
                            kind: 'daily',
                            runMode: 'reminder',
                            enabled: true,
                            nextAt: null
                        }
                    ],
                    serverNow: 1
                }
            })
        } as unknown as AxiosInstance
        const options = { apiUrl: 'http://hub.test', accessToken: 'token', http }

        const windows = await handleScheduleTool(
            { action: 'retime', id: '抖音监控', atTime: '08:30' },
            options
        )
        expect(windows.isError).toBe(false)
        expect(windows.text).toContain('queued retime c3 pending')
        expect(posts[0]?.body).toEqual({ action: 'retime', payload: { atTime: '08:30' } })

        await handleScheduleTool(
            { action: 'retime', id: '周报任务', atTime: '07:00', weekdays: '5,1,5' },
            options
        )
        expect(posts[1]?.body).toEqual({
            action: 'retime',
            payload: { atTime: '07:00', weekdays: [1, 5] }
        })

        const manual = await handleScheduleTool(
            { action: 'retime', id: '吃药提醒', atTime: '07:15' },
            options
        )
        expect(manual.isError).toBe(false)
        expect(manual.text).toContain('retimed')
        expect(patches).toEqual([{ atTime: '07:15' }])

        const missingAt = await handleScheduleTool({ action: 'retime', id: '抖音监控' }, options)
        expect(missingAt.isError).toBe(true)
        expect(missingAt.text).toContain('requires atTime')
    })
})
