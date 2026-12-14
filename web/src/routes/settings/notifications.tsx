import { useEffect, useState } from 'react'
import { Button } from '@/components/ui/button'
import { SettingsPageContent, SettingsSection, SettingsSwitch } from '@/components/settings/SettingsPrimitives'
import { useAppContext } from '@/lib/app-context'
import { usePushNotifications } from '@/hooks/usePushNotifications'
import {
    loadNotificationPrefs,
    saveNotificationPrefs,
    type NotificationPrefs
} from '@/lib/notificationPrefs'
import { writeNotificationPrefsToIdb } from '@/lib/notificationPrefsIdb'
import { useTranslation } from '@/lib/use-translation'

/**
 * 通知设置（对齐安卓 SettingsPage.Notifications 的网页可做部分）：
 * 浏览器推送的订阅开关、按事件类别过滤、通知内容隐私。
 * 是否弹通知由 Service Worker 读 IndexedDB 里的同一份偏好决定。
 */
export default function SettingsNotificationsPage() {
    const { t } = useTranslation()
    const { api } = useAppContext()
    const {
        isSupported,
        permission,
        isSubscribed,
        requestPermission,
        subscribe,
        unsubscribe
    } = usePushNotifications(api)
    const [prefs, setPrefs] = useState<NotificationPrefs>(() => loadNotificationPrefs())
    const [busy, setBusy] = useState(false)
    const [error, setError] = useState<string | null>(null)

    useEffect(() => {
        void writeNotificationPrefsToIdb(prefs)
    }, [prefs])

    const updatePref = <K extends keyof NotificationPrefs>(key: K, value: NotificationPrefs[K]) => {
        setPrefs((current) => {
            const next = { ...current, [key]: value }
            saveNotificationPrefs(next)
            void writeNotificationPrefsToIdb(next)
            return next
        })
    }

    const enable = async () => {
        setError(null)
        setBusy(true)
        try {
            const granted = permission === 'granted' || await requestPermission()
            if (!granted) {
                setError(t('settings.notifications.permissionDenied'))
                return
            }
            const ok = await subscribe()
            if (!ok) {
                setError(t('settings.notifications.subscribeFailed'))
            }
        } finally {
            setBusy(false)
        }
    }

    const disable = async () => {
        setError(null)
        setBusy(true)
        try {
            await unsubscribe()
        } finally {
            setBusy(false)
        }
    }

    const permissionLabelKey = permission === 'granted'
        ? 'settings.notifications.permission.granted'
        : permission === 'denied'
            ? 'settings.notifications.permission.denied'
            : 'settings.notifications.permission.default'

    return (
        <SettingsPageContent description={t('settings.notifications.description')}>
            <SettingsSection title={t('settings.notifications.system')}>
                {!isSupported ? (
                    <div className="px-3 py-3 text-sm text-[var(--app-hint)]">
                        {t('settings.notifications.unsupported')}
                    </div>
                ) : (
                    <>
                        <div className="flex min-h-12 items-center justify-between gap-3 px-3 py-3">
                            <div className="min-w-0">
                                <div className="text-sm font-medium text-[var(--app-fg)]">
                                    {t('settings.notifications.systemRow')}
                                </div>
                                <div className="mt-0.5 text-xs leading-snug text-[var(--app-hint)]">
                                    {t(permissionLabelKey)}
                                    {' · '}
                                    {isSubscribed
                                        ? t('settings.notifications.subscribed')
                                        : t('settings.notifications.notSubscribed')}
                                </div>
                            </div>
                            <Button
                                type="button"
                                variant={isSubscribed ? 'outline' : 'default'}
                                size="sm"
                                disabled={busy}
                                onClick={() => void (isSubscribed ? disable() : enable())}
                            >
                                {isSubscribed
                                    ? t('settings.notifications.disable')
                                    : t('settings.notifications.enable')}
                            </Button>
                        </div>
                        {error ? (
                            <div role="alert" className="px-3 py-2 text-xs text-red-600">
                                {error}
                            </div>
                        ) : null}
                    </>
                )}
            </SettingsSection>

            <SettingsSection title={t('settings.notifications.events')}>
                <SettingsSwitch
                    label={t('settings.notifications.permissionRequests')}
                    description={t('settings.notifications.permissionRequests.desc')}
                    checked={prefs.permissionRequests}
                    onChange={(value) => updatePref('permissionRequests', value)}
                />
                <SettingsSwitch
                    label={t('settings.notifications.inputRequests')}
                    description={t('settings.notifications.inputRequests.desc')}
                    checked={prefs.inputRequests}
                    onChange={(value) => updatePref('inputRequests', value)}
                />
                <SettingsSwitch
                    label={t('settings.notifications.ready')}
                    description={t('settings.notifications.ready.desc')}
                    checked={prefs.ready}
                    onChange={(value) => updatePref('ready', value)}
                />
            </SettingsSection>

            <SettingsSection title={t('settings.notifications.privacy')}>
                <SettingsSwitch
                    label={t('settings.notifications.hideChatContent')}
                    description={t('settings.notifications.hideChatContent.desc')}
                    checked={prefs.hideChatContent}
                    onChange={(value) => updatePref('hideChatContent', value)}
                />
                <SettingsSwitch
                    label={t('settings.notifications.replyPreview')}
                    description={t('settings.notifications.replyPreview.desc')}
                    checked={prefs.replyPreview}
                    onChange={(value) => updatePref('replyPreview', value)}
                />
            </SettingsSection>
        </SettingsPageContent>
    )
}
