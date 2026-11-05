import * as Popover from '@radix-ui/react-popover'
import { useState } from 'react'
import { useAuiState } from '@assistant-ui/react'
import { CheckIcon, CopyIcon, ForkIcon, RewindIcon } from '@/components/icons'
import { dispatchComposerInsert } from '@/lib/composer-insert'
import { useCopyToClipboard } from '@/hooks/useCopyToClipboard'
import { useTranslation } from '@/lib/use-translation'
import { MessageMetadata, buildMessageMetadataLabels, type MessageMetadataProps } from './MessageMetadata'
import { MessageTimestamp } from './MessageTimestamp'
import { cn } from '@/lib/utils'
import { ShareTurnButton } from './ShareTurnButton'
import { MessageActionButton } from './MessageActionButton'
import { ConfirmDialog } from '@/components/ui/ConfirmDialog'

function MoreIcon(props: { className?: string }) {
    return (
        <svg
            xmlns="http://www.w3.org/2000/svg"
            viewBox="0 0 24 24"
            fill="currentColor"
            className={props.className}
            aria-hidden="true"
        >
            <circle cx="5" cy="12" r="2" />
            <circle cx="12" cy="12" r="2" />
            <circle cx="19" cy="12" r="2" />
        </svg>
    )
}

function QuoteIcon(props: { className?: string }) {
    return (
        <svg
            xmlns="http://www.w3.org/2000/svg"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            strokeWidth="2"
            strokeLinecap="round"
            strokeLinejoin="round"
            className={props.className}
            aria-hidden="true"
        >
            <path d="M3 21c3 0 7-1 7-8V5c0-1.25-.756-2.017-2-2H4c-1.25 0-2 .75-2 1.972V11c0 1.25.75 2 2 2 1 0 1 0 1 1v1c0 1-1 2-2 2s-1 .008-1 1.031V20c0 1 0 1 1 1z" />
            <path d="M15 21c3 0 7-1 7-8V5c0-1.25-.757-2.017-2-2h-4c-1.25 0-2 .75-2 1.972V11c0 1.25.75 2 2 2h.75c0 2.25.25 4-2.75 4v3c0 1 0 1 1 1z" />
        </svg>
    )
}

export type MessageHistoryAction = {
    kind: 'forkCurrent' | 'forkAtMessage' | 'rewind'
    messageLocalId?: string
}

type MessageActionsProps = {
    align: 'start' | 'end'
    copyText?: string
    metadata?: Omit<MessageMetadataProps, 'className'>
    messageElementId?: string
    showFork?: boolean
    allowForkWhileRunning?: boolean
    showRewind?: boolean
    historyActionPending?: boolean
    onFork?: () => Promise<void>
    onRewind?: () => Promise<void>
}

type MessageActionsAuiState = {
    message: { id: string }
    thread?: {
        isRunning?: boolean
    } | null
}

/**
 * Primitive selector for `useAuiState` / `useSyncExternalStore`.
 * Must return an Object.is-stable value rather than a fresh object.
 *
 * @internal Exported for unit testing.
 */
export function selectThreadIsRunning(state: MessageActionsAuiState): boolean {
    return state.thread?.isRunning ?? false
}

export function MessageActions({
    align,
    copyText,
    metadata,
    messageElementId,
    showFork = false,
    allowForkWhileRunning = false,
    showRewind = false,
    historyActionPending = false,
    onFork,
    onRewind
}: MessageActionsProps) {
    const { copied, copy } = useCopyToClipboard()
    const { t } = useTranslation()
    const threadIsRunning = useAuiState((state) => selectThreadIsRunning(state))
    const canCopy = Boolean(copyText)
    const hasMetadata = metadata ? buildMessageMetadataLabels(metadata).length > 0 : false
    const [forkOpen, setForkOpen] = useState(false)
    const [rewindOpen, setRewindOpen] = useState(false)
    const [moreOpen, setMoreOpen] = useState(false)
    const [forkPending, setForkPending] = useState(false)
    const [rewindPending, setRewindPending] = useState(false)
    const actionsLocked = historyActionPending || forkPending || rewindPending

    const shareButton = messageElementId ? (
        <ShareTurnButton
            messageElementId={messageElementId}
            fallbackText={copyText}
        />
    ) : null

    const hasRewind = showRewind && Boolean(onRewind)
    const hasFork = showFork && Boolean(onFork)
    const historyButtons = !actionsLocked && (hasRewind || hasFork) ? (
        <>
            {showRewind && onRewind && !threadIsRunning ? (
                <MessageActionButton
                    label={t('message.rewind')}
                    onClick={() => setRewindOpen(true)}
                >
                    <RewindIcon className="h-3.5 w-3.5" />
                </MessageActionButton>
            ) : null}
            {showFork && onFork && (!threadIsRunning || allowForkWhileRunning) ? (
                <MessageActionButton
                    label={t('message.fork')}
                    onClick={() => setForkOpen(true)}
                >
                    <ForkIcon className="h-3.5 w-3.5" />
                </MessageActionButton>
            ) : null}
        </>
    ) : null

    const copyButton = canCopy ? (
        <MessageActionButton
            label={copied ? t('message.copied') : t('message.copy')}
            onClick={() => copy(copyText!)}
        >
            {copied ? <CheckIcon className="h-3.5 w-3.5 text-green-500" /> : <CopyIcon className="h-3.5 w-3.5" />}
        </MessageActionButton>
    ) : null

    // 引用：把这条消息按引用块（每行 > 前缀）追加进输入框，并把焦点交回输入框
    // （2026-10-31，对齐手机端「引用这一段」；网页消息不拆段，整条即一段）。
    // 消息在 assistant-ui 的 message 作用域里，这里 `useAui()` 拿不到 composer
    // （实测抛 "Composer is not available"），改为广播事件由输入框接收。
    const quoteButton = canCopy ? (
        <MessageActionButton
            label={t('message.quote')}
            onClick={() => {
                const quoted = copyText!
                    .split('\n')
                    .map((line) => (line.length > 0 ? `> ${line}` : '>'))
                    .join('\n')
                dispatchComposerInsert(quoted)
            }}
        >
            <QuoteIcon className="h-3.5 w-3.5" />
        </MessageActionButton>
    ) : null

    // 2026-10-31（对齐手机端「复制 + ⋯」）：复制留在明面，分享/引用/分叉/回退/
    // 消息详情收进「更多操作」菜单。一个回合从 3~5 个焦点位降到 2 个。
    const hasMoreActions = Boolean(shareButton) || Boolean(quoteButton) || Boolean(historyButtons) || Boolean(hasMetadata && metadata)
    const moreMenu = hasMoreActions ? (
        <Popover.Root open={moreOpen} onOpenChange={setMoreOpen}>
            <Popover.Trigger asChild>
                <MessageActionButton
                    label={t('message.more')}
                    aria-haspopup="dialog"
                    aria-expanded={moreOpen}
                >
                    <MoreIcon className="h-3.5 w-3.5" />
                </MessageActionButton>
            </Popover.Trigger>
            <Popover.Portal>
                <Popover.Content
                    side="bottom"
                    align={align === 'end' ? 'end' : 'start'}
                    sideOffset={6}
                    collisionPadding={8}
                    className="z-50 rounded-md border border-[var(--app-border)] bg-[var(--app-bg)] px-2 py-2 shadow-lg"
                >
                    <div className="flex items-center gap-1" onClick={() => setMoreOpen(false)}>
                        {shareButton}
                        {quoteButton}
                        {historyButtons}
                    </div>
                    {hasMetadata && metadata ? (
                        <div className="mt-1 max-w-[min(22rem,calc(100vw-1rem))] border-t border-[var(--app-divider)] pt-1">
                            <MessageMetadata {...metadata} />
                        </div>
                    ) : null}
                </Popover.Content>
            </Popover.Portal>
        </Popover.Root>
    ) : null

    return (
        <>
            <div
                className={cn(
                    'happy-message-actions mt-1 flex h-5 items-center gap-1',
                    align === 'end' ? 'justify-end' : 'justify-start'
                )}
            >
                {copyButton}
                {moreMenu}
                <DesktopTimestamp />
            </div>

            <ConfirmDialog
                isOpen={forkOpen}
                onClose={() => {
                    if (!forkPending) setForkOpen(false)
                }}
                title={t('message.fork.confirmTitle')}
                description={t('message.fork.confirmDescription')}
                confirmLabel={t('message.fork')}
                confirmingLabel={t('message.fork.confirming')}
                isPending={forkPending}
                centerTitle
                onConfirm={async () => {
                    if (!onFork) return
                    setForkPending(true)
                    try {
                        await onFork()
                        setForkOpen(false)
                    } finally {
                        setForkPending(false)
                    }
                }}
            />

            <ConfirmDialog
                isOpen={rewindOpen}
                onClose={() => {
                    if (!rewindPending) setRewindOpen(false)
                }}
                title={t('message.rewind.confirmTitle')}
                description={t('message.rewind.confirmDescription')}
                confirmLabel={t('message.rewind')}
                confirmingLabel={t('message.rewind.confirming')}
                isPending={rewindPending}
                destructive
                centerTitle
                onConfirm={async () => {
                    if (!onRewind) return
                    setRewindPending(true)
                    try {
                        await onRewind()
                        setRewindOpen(false)
                    } finally {
                        setRewindPending(false)
                    }
                }}
            />
        </>
    )
}

function DesktopTimestamp() {
    return (
        <span className="inline-flex ml-1 items-center">
            <MessageTimestamp className="text-[10px] leading-none text-[var(--app-hint)]" />
        </span>
    )
}

