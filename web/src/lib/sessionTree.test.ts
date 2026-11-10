import { describe, expect, it } from 'vitest'
import type { SessionSummary } from '@hapi/protocol'
import { buildSessionTreeMeta, orderSessionsForTree, sessionDisplayName } from './sessionTree'

function session(
    id: string,
    overrides: {
        parent?: string
        name?: string
        promptTitle?: string
        path?: string
        active?: boolean
        thinking?: boolean
    } = {}
): SessionSummary {
    return {
        id,
        active: overrides.active ?? false,
        thinking: overrides.thinking ?? false,
        updatedAt: 0,
        metadata: {
            path: overrides.path ?? '/work/project',
            ...(overrides.name ? { name: overrides.name } : {}),
            ...(overrides.promptTitle ? { promptTitle: overrides.promptTitle } : {}),
            ...(overrides.parent ? { parentSessionId: overrides.parent } : {})
        }
    } as unknown as SessionSummary
}

describe('orderSessionsForTree', () => {
    it('places children right after their parent and keeps root order', () => {
        const ordered = orderSessionsForTree([
            session('root-a'),
            session('child-1', { parent: 'root-a' }),
            session('root-b'),
            session('child-2', { parent: 'root-a' })
        ])
        expect(ordered.map((s) => s.id)).toEqual(['root-a', 'child-1', 'child-2', 'root-b'])
    })

    it('keeps orphans as roots and survives parent cycles', () => {
        const orphan = session('orphan', { parent: 'missing' })
        const a = session('a', { parent: 'b' })
        const b = session('b', { parent: 'a' })
        const ordered = orderSessionsForTree([orphan, a, b])
        expect(ordered.map((s) => s.id)).toEqual(['orphan', 'a', 'b'])
    })

    it('returns a copy for single sessions', () => {
        const single = session('only')
        const input = [single]
        const ordered = orderSessionsForTree(input)
        expect(ordered).toEqual([single])
        expect(ordered).not.toBe(input)
    })
})

describe('buildSessionTreeMeta', () => {
    it('computes depth, parent name, and active child counts', () => {
        const sessions = [
            session('root', { name: '包工头' }),
            session('child', { parent: 'root', name: '研究员', active: true }),
            session('grandchild', { parent: 'child', thinking: true }),
            session('idle-child', { parent: 'root' })
        ]
        const meta = buildSessionTreeMeta(sessions)

        expect(meta.get('root')).toEqual({ depth: 0, parentName: null, activeChildCount: 1, childCount: 2 })
        expect(meta.get('child')).toEqual({ depth: 1, parentName: '包工头', activeChildCount: 1, childCount: 1 })
        expect(meta.get('grandchild')).toEqual({ depth: 2, parentName: '研究员', activeChildCount: 0, childCount: 0 })
        expect(meta.get('idle-child')).toEqual({ depth: 1, parentName: '包工头', activeChildCount: 0, childCount: 0 })
    })

    it('treats missing parents as roots with no parent name', () => {
        const meta = buildSessionTreeMeta([session('orphan', { parent: 'gone' })])
        expect(meta.get('orphan')).toEqual({ depth: 0, parentName: null, activeChildCount: 0, childCount: 0 })
    })
})

describe('sessionDisplayName', () => {
    it('prefers the stored name, then the prompt title, then the directory basename, then the id prefix', () => {
        expect(sessionDisplayName(session('a', { name: '研究员' }))).toBe('研究员')
        expect(sessionDisplayName(session('a', { path: '/work/api-service', promptTitle: '修登录' }))).toBe('修登录')
        expect(sessionDisplayName(session('a', { path: '/work/api-service' }))).toBe('api-service')
        expect(sessionDisplayName(session('abcdef123456', { path: '/' }))).toBe('abcdef12')
    })
})
