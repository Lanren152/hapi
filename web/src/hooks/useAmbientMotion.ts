import { useCallback, useEffect, useState } from 'react'

const AMBIENT_MOTION_STORAGE_KEY = 'hapi-ambient-motion'

function isBrowser(): boolean {
    return typeof window !== 'undefined' && typeof document !== 'undefined'
}

function parseAmbientMotion(raw: string | null): boolean {
    return raw !== 'off' && raw !== 'false'
}

export function getInitialAmbientMotion(): boolean {
    if (!isBrowser()) return true
    try {
        return parseAmbientMotion(localStorage.getItem(AMBIENT_MOTION_STORAGE_KEY))
    } catch {
        return true
    }
}

function applyAmbientMotion(enabled: boolean): void {
    if (!isBrowser()) return
    if (enabled) {
        document.documentElement.removeAttribute('data-ambient-motion')
    } else {
        document.documentElement.setAttribute('data-ambient-motion', 'off')
    }
}

// Apply before first paint so a saved "off" does not flash animations.
applyAmbientMotion(getInitialAmbientMotion())

/**
 * 背景动态开关（对齐安卓 theme.ambientMotion）：关掉只保留静态界面，
 * 呼吸点、彩虹流光这类装饰动效全部停住；加载转圈属于功能反馈不受影响。
 */
export function useAmbientMotion(): {
    ambientMotion: boolean
    setAmbientMotion: (enabled: boolean) => void
} {
    const [ambientMotion, setAmbientMotionState] = useState<boolean>(getInitialAmbientMotion)

    useEffect(() => {
        applyAmbientMotion(ambientMotion)
        if (!isBrowser()) return
        try {
            localStorage.setItem(AMBIENT_MOTION_STORAGE_KEY, ambientMotion ? 'on' : 'off')
        } catch {
            // Ignore storage errors
        }
    }, [ambientMotion])

    useEffect(() => {
        if (!isBrowser()) return
        const onStorage = (event: StorageEvent) => {
            if (event.key !== AMBIENT_MOTION_STORAGE_KEY) return
            setAmbientMotionState(parseAmbientMotion(event.newValue))
        }
        window.addEventListener('storage', onStorage)
        return () => window.removeEventListener('storage', onStorage)
    }, [])

    const setAmbientMotion = useCallback((enabled: boolean) => {
        setAmbientMotionState(enabled)
        applyAmbientMotion(enabled)
    }, [])

    return { ambientMotion, setAmbientMotion }
}
