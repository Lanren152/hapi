export type NotificationPrefs = {
    permissionRequests: boolean
    inputRequests: boolean
    ready: boolean
    /** Hide session name / message text in the notification body. */
    hideChatContent: boolean
    /** Include the reply preview line; off states only what happened. */
    replyPreview: boolean
}

export const DEFAULT_NOTIFICATION_PREFS: NotificationPrefs = {
    permissionRequests: true,
    inputRequests: true,
    ready: true,
    hideChatContent: false,
    replyPreview: true
}

export const NOTIFICATION_PREFS_STORAGE_KEY = 'hapi:notificationPrefs:v1'

function parsePrefs(raw: unknown): NotificationPrefs {
    const value = raw && typeof raw === 'object' ? raw as Partial<NotificationPrefs> : {}
    const bool = (input: unknown, fallback: boolean): boolean => typeof input === 'boolean' ? input : fallback
    return {
        permissionRequests: bool(value.permissionRequests, DEFAULT_NOTIFICATION_PREFS.permissionRequests),
        inputRequests: bool(value.inputRequests, DEFAULT_NOTIFICATION_PREFS.inputRequests),
        ready: bool(value.ready, DEFAULT_NOTIFICATION_PREFS.ready),
        hideChatContent: bool(value.hideChatContent, DEFAULT_NOTIFICATION_PREFS.hideChatContent),
        replyPreview: bool(value.replyPreview, DEFAULT_NOTIFICATION_PREFS.replyPreview)
    }
}

export function normalizeNotificationPrefs(raw: unknown): NotificationPrefs {
    return parsePrefs(raw)
}

export function loadNotificationPrefs(): NotificationPrefs {
    try {
        const raw = localStorage.getItem(NOTIFICATION_PREFS_STORAGE_KEY)
        if (!raw) return { ...DEFAULT_NOTIFICATION_PREFS }
        return parsePrefs(JSON.parse(raw))
    } catch {
        return { ...DEFAULT_NOTIFICATION_PREFS }
    }
}

export function saveNotificationPrefs(prefs: NotificationPrefs): void {
    try {
        localStorage.setItem(NOTIFICATION_PREFS_STORAGE_KEY, JSON.stringify(prefs))
    } catch {
        // Ignore storage errors
    }
}

/** Whether a push payload type should notify under the current prefs. */
export function isPushTypeAllowed(type: string | undefined, prefs: NotificationPrefs): boolean {
    switch (type) {
        case 'permission-request':
            return prefs.permissionRequests
        case 'input-request':
            return prefs.inputRequests
        case 'ready':
        case 'task-notification':
            return prefs.ready
        default:
            return true
    }
}

/**
 * Apply the notification-content privacy gates (same intent as Android's
 * lock-screen privacy + reply preview switches). The service worker cannot
 * tell whether the OS is showing the notification on a lock screen, so the
 * hide switch applies to every notification body on the web.
 */
export function applyNotificationPrivacy<T extends { title: string; body?: string }>(
    payload: T,
    prefs: NotificationPrefs,
    language?: string
): T {
    const zh = (language ?? (typeof navigator !== 'undefined' ? navigator.language : '')).toLowerCase().startsWith('zh')
    if (prefs.hideChatContent) {
        return {
            ...payload,
            title: 'HAPI',
            body: zh ? '有新消息' : 'New message'
        }
    }
    if (!prefs.replyPreview) {
        return {
            ...payload,
            body: zh ? '点开查看' : 'Tap to open'
        }
    }
    return payload
}
