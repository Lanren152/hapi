import { useCallback, useEffect, useState } from 'react'
import { Button } from '@/components/ui/button'
import { ConfirmDialog } from '@/components/ui/ConfirmDialog'
import { SettingsPageContent, SettingsRow, SettingsSection, SettingsSwitch } from '@/components/settings/SettingsPrimitives'
import { useMediaDownloadPrefs } from '@/hooks/useMediaDownloadPrefs'
import { formatFileSize } from '@/lib/file-metadata'
import { clearCachedMedia, listCachedMedia, type CachedMediaSummary } from '@/lib/mediaCache'
import { useTranslation } from '@/lib/use-translation'

function formatBytesOrZero(bytes: number): string {
    return formatFileSize(bytes) ?? `${bytes} B`
}

/**
 * 媒体与文件设置（对齐安卓媒体自动下载偏好）：
 * 生成图片 / hapi-block 文件卡自动在后台预取到本地 IndexedDB 缓存，
 * 这里控制开关并查看 / 清理缓存占用。
 */
export default function SettingsFilesPage() {
    const { t } = useTranslation()
    const { prefs, setAutoDownloadFiles, setAutoDownloadWifiOnly } = useMediaDownloadPrefs()
    const [entries, setEntries] = useState<CachedMediaSummary[]>([])
    const [loading, setLoading] = useState(true)
    const [confirmOpen, setConfirmOpen] = useState(false)
    const [clearing, setClearing] = useState(false)
    const [cleared, setCleared] = useState<string | null>(null)

    const refresh = useCallback(async () => {
        setLoading(true)
        try {
            setEntries(await listCachedMedia())
        } finally {
            setLoading(false)
        }
    }, [])

    useEffect(() => {
        void refresh()
    }, [refresh])

    const totalBytes = entries.reduce((sum, entry) => sum + entry.size, 0)

    const handleClear = async () => {
        setClearing(true)
        try {
            const result = await clearCachedMedia()
            setEntries([])
            setConfirmOpen(false)
            setCleared(t('settings.files.cleared', { count: result.count, size: formatBytesOrZero(result.bytes) }))
        } finally {
            setClearing(false)
        }
    }

    return (
        <SettingsPageContent description={t('settings.files.description')}>
            <SettingsSection title={t('settings.files.download')}>
                <SettingsSwitch
                    label={t('settings.files.autoDownload')}
                    description={t('settings.files.autoDownload.desc')}
                    checked={prefs.autoDownloadFiles}
                    onChange={setAutoDownloadFiles}
                />
                <SettingsSwitch
                    label={t('settings.files.wifiOnly')}
                    description={t('settings.files.wifiOnly.desc')}
                    checked={prefs.autoDownloadWifiOnly}
                    disabled={!prefs.autoDownloadFiles}
                    onChange={setAutoDownloadWifiOnly}
                />
            </SettingsSection>

            <SettingsSection title={t('settings.files.cache')}>
                <SettingsRow
                    label={t('settings.files.cacheUsage')}
                    description={loading
                        ? t('misc.loading')
                        : t('settings.files.cacheUsage.desc', { count: entries.length, size: formatBytesOrZero(totalBytes) })}
                />
                {entries.slice(0, 5).map((entry) => (
                    <div key={entry.key} className="flex min-h-11 items-center justify-between gap-3 px-3 py-2">
                        <span className="min-w-0 flex-1 truncate text-sm text-[var(--app-fg)]">{entry.fileName}</span>
                        <span className="shrink-0 text-xs text-[var(--app-hint)]">{formatBytesOrZero(entry.size)}</span>
                    </div>
                ))}
                {cleared ? (
                    <div role="status" className="px-3 py-2 text-xs text-[var(--app-hint)]">
                        {cleared}
                    </div>
                ) : null}
            </SettingsSection>

            <div className="flex flex-wrap justify-end gap-2">
                <Button type="button" variant="outline" onClick={() => void refresh()} disabled={loading}>
                    {loading ? t('settings.storage.refreshing') : t('settings.storage.refresh')}
                </Button>
                <Button
                    type="button"
                    variant="outline"
                    className="text-red-600"
                    disabled={entries.length === 0 || loading}
                    onClick={() => setConfirmOpen(true)}
                >
                    {t('settings.files.clear')}
                </Button>
            </div>

            <ConfirmDialog
                isOpen={confirmOpen}
                onClose={() => { if (!clearing) setConfirmOpen(false) }}
                title={t('settings.files.clearConfirm.title')}
                description={t('settings.files.clearConfirm.description', { count: entries.length, size: formatBytesOrZero(totalBytes) })}
                confirmLabel={t('settings.files.clear')}
                confirmingLabel={t('settings.files.clearing')}
                onConfirm={handleClear}
                isPending={clearing}
                allowDismissWhilePending
                destructive
            />
        </SettingsPageContent>
    )
}
