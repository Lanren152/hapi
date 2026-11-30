import { describe, expect, it } from 'bun:test'
import {
    HAPI_DISPATCHER_MODE_ENV,
    HAPI_PARENT_SESSION_ID_ENV,
    buildChildSessionSteerInstruction,
    buildDispatcherSteerInstruction,
    buildOrchestrationSteerInstruction
} from './orchestration'

describe('buildChildSessionSteerInstruction', () => {
    it('states the parent id, shared workspace, reporting rules, and context hygiene', () => {
        const text = buildChildSessionSteerInstruction('parent-42')
        expect(text).toContain('parent session parent-42')
        expect(text).toContain('share the workspace')
        expect(text).toContain('notifies the parent automatically')
        expect(text).toContain('ping_peer')
        expect(text).toContain('parent-42')
        expect(text).toContain('list_peers')
        expect(text).toContain('/compact or /compress')
        expect(text).toContain('do not silently mix tasks')
    })

    it('returns empty text without a parent id', () => {
        expect(buildChildSessionSteerInstruction('  ')).toBe('')
    })
})

describe('buildDispatcherSteerInstruction', () => {
    it('describes the supervisor role and its guardrails', () => {
        const text = buildDispatcherSteerInstruction()
        expect(text).toContain('supervisor')
        expect(text).toContain('spawn_session')
        expect(text).toContain('parallel workstreams')
        expect(text).toContain('Do not spawn children for small or strictly sequential work')
        expect(text).toContain('only when dispatcher mode is on or the user explicitly asks')
    })
})

describe('buildOrchestrationSteerInstruction', () => {
    it('shows generic child-session usage to every root session', () => {
        const text = buildOrchestrationSteerInstruction({} as NodeJS.ProcessEnv)
        expect(text).toContain('Child session usage (HAPI)')
        expect(text).toContain('spawn_session')
        expect(text).toContain('Reuse an existing child session in the same domain')
        expect(text).toContain('/compact')
        expect(text).toContain('/compress')
        expect(text).toContain('/clear')
        expect(text).toContain('effort=max')
        expect(text).toContain('3-4 active child windows')
        expect(text).toContain('one window, one task')
        expect(text).toContain('Archive a child session when done and reopen it by name')
        expect(text).not.toContain('Dispatch mode')
    })

    it('prefers the child section when a parent id is present', () => {
        const text = buildOrchestrationSteerInstruction({
            [HAPI_PARENT_SESSION_ID_ENV]: 'parent-7',
            [HAPI_DISPATCHER_MODE_ENV]: '1'
        } as NodeJS.ProcessEnv)
        expect(text).toContain('parent session parent-7')
        expect(text).not.toContain('Dispatch mode')
    })

    it('adds dispatch mode for root sessions with the flag on', () => {
        const text = buildOrchestrationSteerInstruction({
            [HAPI_DISPATCHER_MODE_ENV]: '1'
        } as NodeJS.ProcessEnv)
        expect(text).toContain('Child session usage (HAPI)')
        expect(text).toContain('Dispatch mode (HAPI)')
    })

    it('keeps the generic usage when dispatch mode is off', () => {
        expect(buildOrchestrationSteerInstruction({
            [HAPI_DISPATCHER_MODE_ENV]: '0'
        } as NodeJS.ProcessEnv)).toContain('Child session usage (HAPI)')
    })
})
