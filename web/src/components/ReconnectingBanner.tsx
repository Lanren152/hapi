import { Spinner } from '@/components/Spinner'
import { useTranslation } from '@/lib/use-translation'

function getReasonLabel(reason: string, t: (key: string) => string): string {
    if (reason === 'heartbeat-timeout') {
        return t('reconnecting.reason.heartbeatTimeout')
    }
    if (reason === 'visibility-recovery') {
        return t('reconnecting.reason.visibilityRecovery')
    }
    if (reason === 'connect-timeout') {
        return t('reconnecting.reason.connectTimeout')
    }
    if (reason === 'transport-error') {
        return t('reconnecting.reason.transportError')
    }
    if (reason === 'closed') {
        return t('reconnecting.reason.closed')
    }
    if (reason === 'error') {
        return t('reconnecting.reason.error')
    }
    return reason
}

export function ReconnectingBanner({
    isReconnecting,
    reason
}: {
    isReconnecting: boolean
    reason?: string | null
}) {
    const { t } = useTranslation()
    const reasonLabel = reason ? getReasonLabel(reason, t) : null

    // Keep the live region mounted (sr-only while hidden) so screen readers
    // announce the message that arrives together with the banner content.
    return (
        <div
            role="status"
            aria-live="polite"
            className={isReconnecting
                ? 'fixed top-0 left-0 right-0 bg-[var(--app-banner-bg)] text-[var(--app-banner-text)] text-center pb-2 pt-[calc(env(safe-area-inset-top)+0.5rem)] text-sm font-medium z-50 flex items-center justify-center gap-2 border-b border-[var(--app-divider)]'
                : 'sr-only'}
        >
            {isReconnecting ? (
                <>
                    <Spinner size="sm" label={null} className="text-[var(--app-banner-text)]" />
                    {t('reconnecting.message')}
                    {reasonLabel ? <span className="text-[var(--app-hint)]">({reasonLabel})</span> : null}
                </>
            ) : null}
        </div>
    )
}
