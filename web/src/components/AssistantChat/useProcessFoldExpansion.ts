import { useCallback, useSyncExternalStore } from 'react'

/**
 * 「过程」折叠行的展开状态（web 端 2026-10-10）。键 = `${messageId}:${firstIndex}`。
 *
 * 转录区会回收/重建消息组件（message-window-store），行内 useState 会在回收时
 * 丢失，所以状态放在模块级 Set + useSyncExternalStore 版本号快照里。展开集合
 * 只存字符串键，不做持久化——刷新页面回到全部折叠，与手机端"按会话恢复"相比
 * 更保守，也不占存储。
 */
const expandedKeys = new Set<string>()
const listeners = new Set<() => void>()
let version = 0

function emit(): void {
    version += 1
    for (const listener of listeners) listener()
}

function subscribe(listener: () => void): () => void {
    listeners.add(listener)
    return () => {
        listeners.delete(listener)
    }
}

function getSnapshot(): number {
    return version
}

export function useProcessFoldExpansion(): {
    isExpanded: (key: string) => boolean
    toggle: (key: string) => void
} {
    useSyncExternalStore(subscribe, getSnapshot, getSnapshot)

    const isExpanded = useCallback((key: string) => expandedKeys.has(key), [])
    const toggle = useCallback((key: string) => {
        if (expandedKeys.has(key)) {
            expandedKeys.delete(key)
        } else {
            expandedKeys.add(key)
        }
        emit()
    }, [])

    return { isExpanded, toggle }
}
