import { beforeEach, describe, expect, it } from 'vitest'
import {
    loadNewSessionDefaults,
    newSessionDefaultsToPreferred,
    resetNewSessionDefaults,
    updateNewSessionDefaults
} from './newSessionDefaults'

describe('new session defaults store', () => {
    beforeEach(() => {
        localStorage.clear()
    })

    it('returns null before any explicit default is saved', () => {
        expect(loadNewSessionDefaults('claude')).toBeNull()
        expect(newSessionDefaultsToPreferred(null)).toBeNull()
    })

    it('stores per-agent defaults and keeps other agents untouched', () => {
        updateNewSessionDefaults('claude', () => ({ model: 'claude-opus-4-6', effort: 'high' }))
        updateNewSessionDefaults('codex', () => ({ permissionMode: 'yolo' }))

        expect(loadNewSessionDefaults('claude')).toMatchObject({
            model: 'claude-opus-4-6',
            effort: 'high',
            permissionMode: 'default',
            yolo: false
        })
        expect(loadNewSessionDefaults('codex')?.permissionMode).toBe('yolo')
    })

    it('converts an entry into preferred launch settings', () => {
        updateNewSessionDefaults('claude', () => ({
            model: 'claude-opus-4-6',
            effort: 'max',
            permissionMode: 'acceptEdits'
        }))
        expect(newSessionDefaultsToPreferred(loadNewSessionDefaults('claude'))).toEqual({
            model: 'claude-opus-4-6',
            cursorSelectedBase: 'auto',
            effort: 'max',
            modelReasoningEffort: 'default',
            permissionMode: 'acceptEdits'
        })
    })

    it('resets an agent back to following the agent defaults', () => {
        updateNewSessionDefaults('claude', () => ({ model: 'claude-opus-4-6' }))
        resetNewSessionDefaults('claude')
        expect(loadNewSessionDefaults('claude')).toBeNull()
    })
})
