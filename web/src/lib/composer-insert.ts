/**
 * 往输入框插入文本（2026-10-31「引用」用）。
 *
 * 消息操作按钮渲染在 assistant-ui 的 message 作用域里，那里的 `useAui()` 拿到的是
 * message 客户端，`aui.composer()` 直接抛 "Composer is not available"（实测），
 * 所以改成广播事件：输入框自己监听、把文本追加到草稿末尾并把焦点交回输入框。
 */
export const COMPOSER_INSERT_EVENT = 'hapi-composer-insert'

export type ComposerInsertDetail = {
    text: string
}

export function dispatchComposerInsert(text: string): void {
    if (typeof window === 'undefined') return
    if (text.length === 0) return
    window.dispatchEvent(new CustomEvent<ComposerInsertDetail>(COMPOSER_INSERT_EVENT, {
        detail: { text }
    }))
}

/** 追加规则：草稿非空时空一行再接，末尾补换行，光标可以继续往下写。 */
export function appendComposerText(current: string, text: string): string {
    return current.trim().length > 0
        ? `${current.trimEnd()}\n\n${text}\n`
        : `${text}\n`
}
