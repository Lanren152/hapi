import { useOnlineStatus } from '@/hooks/useOnlineStatus'
import { Spinner } from '@/components/Spinner'
import { useTranslation } from '@/lib/use-translation'

export function SyncingBanner({ isSyncing }: { isSyncing: boolean }) {
    const { t } = useTranslation()
    const isOnline = useOnlineStatus()

    // Don't show syncing banner when offline (OfflineBanner takes precedence).
    // Keep the live region mounted (sr-only while hidden) so screen readers
    // announce the syncing state when it starts.
    const visible = isSyncing && isOnline

    return (
        <div
            role="status"
            aria-live="polite"
            className={visible
                ? 'fixed top-0 left-0 right-0 bg-[var(--app-banner-bg)] text-[var(--app-banner-text)] text-center pb-2 pt-[calc(env(safe-area-inset-top)+0.5rem)] text-sm font-medium z-50 flex items-center justify-center gap-2 border-b border-[var(--app-divider)]'
                : 'sr-only'}
        >
            {visible ? (
                <>
                    <Spinner size="sm" label={null} className="text-[var(--app-banner-text)]" />
                    {t('syncing.title')}
                </>
            ) : null}
        </div>
    )
}
