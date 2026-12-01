import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises'
import os from 'node:os'
import path from 'node:path'
import { pingPeer, sendMessage } from './pingPeer'

describe('peer message identity', () => {
    it('sends the structured sender alongside the message', async () => {
        const http = {
            post: vi.fn(async (_url: string, _body?: unknown) => ({ status: 200, data: { ok: true } }))
        }
        const peer = {
            sessionId: 'aaaaaaaa-1111-2222-3333-444444444444',
            name: '例程管家',
            machineId: '懒人的电脑',
            workspace: 'D:/rain/龙虾'
        }

        const delivery = await sendMessage(
            'http://hub.test',
            'jwt',
            'bbbbbbbb-1111-2222-3333-444444444444',
            'hello',
            'ping-peer-test',
            http as never,
            'queue',
            peer
        )

        expect(delivery).toBe('accepted')
        expect(http.post.mock.calls[0]?.[1]).toEqual({
            text: 'hello',
            localId: 'ping-peer-test',
            peer
        })
    })
})

describe('peer handoff delivery', () => {
    let root: string
    let previousRoot: string | undefined

    beforeEach(async () => {
        root = await mkdtemp(path.join(os.tmpdir(), 'hapi-peer-delivery-'))
        previousRoot = process.env.HAPI_SHARED_FILES_DIR
        process.env.HAPI_SHARED_FILES_DIR = root
    })

    afterEach(async () => {
        if (previousRoot === undefined) {
            delete process.env.HAPI_SHARED_FILES_DIR
        } else {
            process.env.HAPI_SHARED_FILES_DIR = previousRoot
        }
        await rm(root, { recursive: true, force: true })
    })

    it('writes the document and sends only the summary plus path', async () => {
        const source = path.join(root, 'source.md')
        await writeFile(source, '# 交接\n完整正文\n', 'utf8')
        const targetId = 'bbbbbbbb-1111-2222-3333-444444444444'
        const posted: Array<{ text?: string; peer?: unknown }> = []
        const http = {
            get: vi.fn(async (url: string) => {
                if (url.endsWith('/api/sessions')) {
                    return {
                        status: 200,
                        data: { sessions: [{ id: targetId, active: true, metadata: { name: '目标窗口', flavor: 'claude' } }] }
                    }
                }
                if (url.endsWith(`/api/sessions/${targetId}`)) {
                    return {
                        status: 200,
                        data: { session: { id: targetId, active: true, metadata: { name: '目标窗口', flavor: 'claude' } } }
                    }
                }
                throw new Error(`unexpected GET ${url}`)
            }),
            post: vi.fn(async (url: string, body?: { text?: string; peer?: unknown }) => {
                if (url.endsWith('/api/auth')) return { status: 200, data: { token: 'jwt' } }
                if (url.endsWith(`/api/sessions/${targetId}/messages`)) {
                    posted.push(body ?? {})
                    return { status: 200, data: { ok: true } }
                }
                throw new Error(`unexpected POST ${url}`)
            })
        }

        const result = await pingPeer({
            sessionIdPrefix: 'bbbbbbbb',
            handoff: { filePath: source, summary: '供需公式已修正' },
            sender: {
                sessionId: 'aaaaaaaa-1111-2222-3333-444444444444',
                name: '来源窗口'
            },
            apiUrl: 'http://hub.test',
            accessToken: 'tok',
            http: http as never
        })

        expect(result.handoffPath).toBeTruthy()
        expect(await readFile(result.handoffPath!, 'utf8')).toBe('# 交接\n完整正文\n')
        expect(posted).toHaveLength(1)
        expect(posted[0]!.text).toContain('交接文档：')
        expect(posted[0]!.text).toContain('摘要：供需公式已修正')
        expect(posted[0]!.text).not.toContain('完整正文')
        expect(posted[0]!.peer).toEqual({
            sessionId: 'aaaaaaaa-1111-2222-3333-444444444444',
            name: '来源窗口'
        })
    })
})
