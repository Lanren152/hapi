import { useCallback, useSyncExternalStore } from 'react'

/**
 * 「折叠执行过程」（a11y / 对比手机端 2026-10-10 定稿方向 C）：把每个助手回合里
 * 连续的思考 + 工具调用收成一行「过程」，正文（Agent 说的话）留在外面。
 * 默认开。存储模式照抄 useReasoningCollapse 的单例 store（消息被窗口回收
 * 重建时按卡片逐个挂 storage 监听会爆，所以监听放模块级）。
 */
export const DEFAULT_FOLD_PROCESS = true

const FOLD_PROCESS_STORAGE_KEY = 'hapi-chat-fold-process'

function isBrowser(): boolean {
    return typeof window !== 'undefined' && typeof document !== 'undefined'
}

function safeGetItem(): string | null {
    if (!isBrowser()) return null
    try {
        return localStorage.getItem(FOLD_PROCESS_STORAGE_KEY)
    } catch {
        return null
    }
}

function persistPreference(value: boolean): boolean {
    if (!isBrowser()) return false
    try {
        if (value === DEFAULT_FOLD_PROCESS) {
            localStorage.removeItem(FOLD_PROCESS_STORAGE_KEY)
        } else {
            localStorage.setItem(FOLD_PROCESS_STORAGE_KEY, String(value))
        }
        return true
    } catch {
        return false
    }
}

function parseFoldProcess(raw: string | null): boolean {
    if (raw === 'true') return true
    if (raw === 'false') return false
    return DEFAULT_FOLD_PROCESS
}

export function getInitialFoldProcess(): boolean {
    return parseFoldProcess(safeGetItem())
}

let currentFoldProcess = getInitialFoldProcess()
let hasUnpersistedOverride = false
const listeners = new Set<() => void>()

function syncFromStorage(): void {
    const next = parseFoldProcess(safeGetItem())
    if (next === currentFoldProcess) return
    currentFoldProcess = next
    for (const listener of listeners) listener()
}

function setCurrentFoldProcess(value: boolean): void {
    if (value === currentFoldProcess) return
    currentFoldProcess = value
    for (const listener of listeners) listener()
}

function handleStorage(event: StorageEvent): void {
    if (event.key !== FOLD_PROCESS_STORAGE_KEY) return
    hasUnpersistedOverride = false
    syncFromStorage()
}

function subscribe(listener: () => void): () => void {
    if (!hasUnpersistedOverride) {
        syncFromStorage()
    }
    if (listeners.size === 0 && isBrowser()) {
        window.addEventListener('storage', handleStorage)
    }
    listeners.add(listener)
    return () => {
        listeners.delete(listener)
        if (listeners.size === 0 && isBrowser()) {
            window.removeEventListener('storage', handleStorage)
        }
    }
}

function getSnapshot(): boolean {
    return currentFoldProcess
}

export function useFoldProcess(): {
    foldProcess: boolean
    setFoldProcess: (value: boolean) => void
} {
    const foldProcess = useSyncExternalStore(
        subscribe,
        getSnapshot,
        () => DEFAULT_FOLD_PROCESS,
    )

    const setFoldProcess = useCallback((value: boolean) => {
        hasUnpersistedOverride = !persistPreference(value)
        setCurrentFoldProcess(value)
    }, [])

    return { foldProcess, setFoldProcess }
}
