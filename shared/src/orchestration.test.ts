import { describe, expect, it } from 'bun:test'
import {
    HAPI_DISPATCHER_MODE_ENV,
    HAPI_PARENT_SESSION_ID_ENV,
    buildChildSessionSteerInstruction,
    buildDispatcherSteerInstruction,
    buildOrchestrationSteerInstruction
} from './orchestration'

describe('buildChildSessionSteerInstruction', () => {
    it('states the parent id, shared workspace, and reporting rules', () => {
        const text = buildChildSessionSteerInstruction('parent-42')
        expect(text).toContain('parent session parent-42')
        expect(text).toContain('share the workspace')
        expect(text).toContain('notifies the parent automatically')
        expect(text).toContain('ping_peer')
        expect(text).toContain('parent-42')
        expect(text).toContain('list_peers')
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
    })
})

describe('buildOrchestrationSteerInstruction', () => {
    it('prefers the child section when a parent id is present', () => {
        const text = buildOrchestrationSteerInstruction({
            [HAPI_PARENT_SESSION_ID_ENV]: 'parent-7',
            [HAPI_DISPATCHER_MODE_ENV]: '1'
        } as NodeJS.ProcessEnv)
        expect(text).toContain('parent session parent-7')
        expect(text).not.toContain('Dispatch mode')
    })

    it('uses dispatch mode only for root sessions with the flag on', () => {
        expect(buildOrchestrationSteerInstruction({
            [HAPI_DISPATCHER_MODE_ENV]: '1'
        } as NodeJS.ProcessEnv)).toContain('Dispatch mode')
        expect(buildOrchestrationSteerInstruction({
            [HAPI_DISPATCHER_MODE_ENV]: '0'
        } as NodeJS.ProcessEnv)).toBe('')
        expect(buildOrchestrationSteerInstruction({} as NodeJS.ProcessEnv)).toBe('')
    })
})
