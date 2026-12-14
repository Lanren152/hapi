import { useCallback, useEffect, useState } from 'react'
import {
    loadMediaDownloadPrefs,
    saveMediaDownloadPrefs,
    type MediaDownloadPrefs
} from '@/lib/mediaDownloadPrefs'

export function useMediaDownloadPrefs(): {
    prefs: MediaDownloadPrefs
    setAutoDownloadFiles: (enabled: boolean) => void
    setAutoDownloadWifiOnly: (enabled: boolean) => void
} {
    const [prefs, setPrefs] = useState<MediaDownloadPrefs>(() => loadMediaDownloadPrefs())

    useEffect(() => {
        const onStorage = (event: StorageEvent) => {
            if (event.key !== 'hapi:mediaDownloadPrefs:v1') return
            setPrefs(loadMediaDownloadPrefs())
        }
        window.addEventListener('storage', onStorage)
        return () => window.removeEventListener('storage', onStorage)
    }, [])

    const update = useCallback((patch: Partial<MediaDownloadPrefs>) => {
        setPrefs((current) => {
            const next = { ...current, ...patch }
            saveMediaDownloadPrefs(next)
            return next
        })
    }, [])

    return {
        prefs,
        setAutoDownloadFiles: (enabled: boolean) => update({ autoDownloadFiles: enabled }),
        setAutoDownloadWifiOnly: (enabled: boolean) => update({ autoDownloadWifiOnly: enabled })
    }
}
