import { describe, expect, it } from 'vitest'
import {
    applyNotificationPrivacy,
    DEFAULT_NOTIFICATION_PREFS,
    isPushTypeAllowed,
    normalizeNotificationPrefs,
    type NotificationPrefs
} from './notificationPrefs'

const prefs: NotificationPrefs = { ...DEFAULT_NOTIFICATION_PREFS }

describe('notification prefs', () => {
    it('normalizes missing or corrupt fields back to defaults', () => {
        expect(normalizeNotificationPrefs(null)).toEqual(DEFAULT_NOTIFICATION_PREFS)
        expect(normalizeNotificationPrefs({ permissionRequests: false, ready: 'nope' })).toEqual({
            ...DEFAULT_NOTIFICATION_PREFS,
            permissionRequests: false
        })
    })

    it('gates each push type by its category switch', () => {
        expect(isPushTypeAllowed('permission-request', prefs)).toBe(true)
        expect(isPushTypeAllowed('permission-request', { ...prefs, permissionRequests: false })).toBe(false)
        expect(isPushTypeAllowed('input-request', { ...prefs, inputRequests: false })).toBe(false)
        expect(isPushTypeAllowed('ready', { ...prefs, ready: false })).toBe(false)
        expect(isPushTypeAllowed('task-notification', { ...prefs, ready: false })).toBe(false)
        expect(isPushTypeAllowed('unknown-type', { ...prefs, ready: false })).toBe(true)
    })

    it('hides chat content behind a generic title and body when privacy is on', () => {
        expect(applyNotificationPrivacy(
            { title: 'Permission Request', body: 'Claude (Bash)' },
            { ...prefs, hideChatContent: true },
            'zh-CN'
        )).toEqual({ title: 'HAPI', body: '有新消息' })
    })

    it('drops the preview but keeps the title when reply preview is off', () => {
        expect(applyNotificationPrivacy(
            { title: 'Ready for input', body: 'Claude is waiting in Demo' },
            { ...prefs, replyPreview: false },
            'en-US'
        )).toEqual({ title: 'Ready for input', body: 'Tap to open' })
    })

    it('passes the payload through when both privacy switches are open', () => {
        const payload = { title: 'Ready for input', body: 'Claude is waiting in Demo' }
        expect(applyNotificationPrivacy(payload, prefs, 'en-US')).toEqual(payload)
    })
})
