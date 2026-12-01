import { useState } from 'react'
import type { RichBlock, RichBlockTone } from '@hapi/protocol'
import { useOptionalHappyChatContext } from '@/components/AssistantChat/context'
import { Button } from '@/components/ui/button'
import { useTranslation } from '@/lib/use-translation'
import { cn } from '@/lib/utils'

type RichBlockAction = Extract<RichBlock, { type: 'actions' }>['actions'][number]

/**
 * hapi-block/v1 renderers.
 *
 * Content is rendered as text nodes only — never HTML — and actions can only
 * send a preset message through the existing chat send chain. Without a send
 * context (file preview, fixture viewer) the action row stays read-only.
 */

const TONE_TEXT: Record<RichBlockTone, string> = {
    neutral: 'text-[var(--app-fg)]',
    positive: 'text-[var(--app-badge-success-text)]',
    success: 'text-[var(--app-badge-success-text)]',
    negative: 'text-[var(--app-badge-error-text)]',
    danger: 'text-[var(--app-badge-error-text)]',
    warning: 'text-[var(--app-badge-warning-text)]',
    info: 'text-[var(--app-link)]',
}

const TONE_BORDER: Record<RichBlockTone, string> = {
    neutral: 'border-l-[color:var(--app-hint)]',
    positive: 'border-l-[color:var(--app-badge-success-text)]',
    success: 'border-l-[color:var(--app-badge-success-text)]',
    negative: 'border-l-[color:var(--app-badge-error-text)]',
    danger: 'border-l-[color:var(--app-badge-error-text)]',
    warning: 'border-l-[color:var(--app-badge-warning-text)]',
    info: 'border-l-[color:var(--app-link)]',
}

const METRIC_DELTA_TEXT: Record<RichBlockTone, string> = {
    neutral: 'text-[var(--app-hint)]',
    positive: 'text-[var(--app-badge-success-text)]',
    success: 'text-[var(--app-badge-success-text)]',
    negative: 'text-[var(--app-badge-error-text)]',
    danger: 'text-[var(--app-badge-error-text)]',
    warning: 'text-[var(--app-badge-warning-text)]',
    info: 'text-[var(--app-link)]',
}

function MetricBlock({ block }: { block: Extract<RichBlock, { type: 'metric' }> }) {
    const deltaClass = block.tone ? METRIC_DELTA_TEXT[block.tone] : 'text-[var(--app-hint)]'
    return (
        <figure
            data-hapi-rich-block="metric"
            className="my-3 flex min-w-0 flex-col gap-1 rounded-xl border border-[var(--app-border)] bg-[var(--app-subtle-bg)] px-4 py-3"
        >
            {block.title ? (
                <figcaption className="text-xs leading-5 text-[var(--app-hint)]">{block.title}</figcaption>
            ) : null}
            <div className="flex min-w-0 flex-wrap items-baseline gap-x-3 gap-y-1">
                <span className="break-words text-2xl font-semibold leading-8 tracking-[-0.01em] tabular-nums text-[var(--app-fg)]">
                    {block.value}
                </span>
                {block.delta ? (
                    <span className={cn('text-sm font-medium tabular-nums', deltaClass)}>{block.delta}</span>
                ) : null}
            </div>
        </figure>
    )
}

const ALIGN_CLASS = {
    left: 'text-left',
    center: 'text-center',
    right: 'text-right',
} as const

function TableBlock({ block }: { block: Extract<RichBlock, { type: 'table' }> }) {
    return (
        <div className="aui-md-table-wrapper my-3 max-w-full overflow-x-auto rounded-xl bg-[var(--app-md-table-bg)]">
            <table data-hapi-rich-block="table" className="w-full border-collapse text-sm">
                {block.title ? (
                    <caption className="px-3 pt-3 text-left text-xs text-[var(--app-hint)]">{block.title}</caption>
                ) : null}
                <thead className="bg-[var(--app-md-table-head-bg)]">
                    <tr>
                        {block.columns.map((column) => (
                            <th
                                key={column.key}
                                scope="col"
                                className={cn(
                                    'px-3 py-2 font-semibold text-[var(--app-fg)]',
                                    ALIGN_CLASS[column.align ?? 'left'],
                                )}
                            >
                                {column.label}
                            </th>
                        ))}
                    </tr>
                </thead>
                <tbody>
                    {block.rows.map((row, rowIndex) => (
                        <tr key={rowIndex} className="border-t border-[var(--app-divider)]">
                            {block.columns.map((column) => {
                                const value = row[column.key]
                                return (
                                    <td
                                        key={column.key}
                                        className={cn(
                                            'px-3 py-2 align-top text-[var(--app-fg)]',
                                            ALIGN_CLASS[column.align ?? 'left'],
                                        )}
                                    >
                                        {value === null || value === undefined ? '' : String(value)}
                                    </td>
                                )
                            })}
                        </tr>
                    ))}
                </tbody>
            </table>
        </div>
    )
}

function CalloutBlock({ block }: { block: Extract<RichBlock, { type: 'callout' }> }) {
    return (
        <aside
            role="note"
            data-hapi-rich-block="callout"
            className={cn(
                'my-3 min-w-0 rounded-r-2xl border-l-[3px] bg-[var(--app-subtle-bg)] px-4 py-3',
                TONE_BORDER[block.tone],
            )}
        >
            {block.title ? (
                <div className={cn('text-sm font-semibold', TONE_TEXT[block.tone])}>{block.title}</div>
            ) : null}
            <p className={cn('whitespace-pre-wrap break-words text-sm leading-7 text-[var(--app-fg)]', block.title ? 'mt-1' : '')}>
                {block.body}
            </p>
        </aside>
    )
}

const ACTION_VARIANT = {
    default: 'outline',
    primary: 'default',
    danger: 'destructive',
} as const

function ActionButton(props: { action: RichBlockAction; canSend: boolean; pending: boolean; onRun: (action: RichBlockAction) => void }) {
    return (
        <Button
            type="button"
            size="sm"
            variant={ACTION_VARIANT[props.action.style ?? 'default']}
            disabled={!props.canSend || props.pending}
            data-hapi-share-export-exclude="true"
            onClick={() => props.onRun(props.action)}
        >
            {props.action.label}
        </Button>
    )
}

function ActionsBlock({ block }: { block: Extract<RichBlock, { type: 'actions' }> }) {
    const ctx = useOptionalHappyChatContext()
    const send = ctx?.onSendMessage
    const [pendingId, setPendingId] = useState<string | null>(null)
    const canSend = Boolean(send) && !ctx?.disabled

    const run = (action: RichBlockAction) => {
        if (!send || ctx?.disabled || pendingId !== null) return
        setPendingId(action.id)
        void Promise.resolve()
            .then(() => send(action.message))
            // Rejected sends surface through the composer/send-error pipeline.
            .catch(() => undefined)
            .finally(() => setPendingId(null))
    }

    return (
        <div
            role="group"
            aria-label={block.title}
            data-hapi-rich-block="actions"
            className="my-3 flex min-w-0 flex-wrap items-center gap-2"
        >
            {block.title ? (
                <span className="text-xs leading-5 text-[var(--app-hint)]">{block.title}</span>
            ) : null}
            {block.actions.map((action) => (
                <ActionButton
                    key={action.id}
                    action={action}
                    canSend={canSend}
                    pending={pendingId !== null}
                    onRun={run}
                />
            ))}
        </div>
    )
}

function ArtifactBlock({ block }: { block: Extract<RichBlock, { type: 'artifact' }> }) {
    const ctx = useOptionalHappyChatContext()
    const { t } = useTranslation()
    const open = ctx?.onOpenArtifact
    return (
        <section
            data-hapi-rich-block="artifact"
            className="my-3 flex min-w-0 flex-col gap-3 rounded-xl border border-[var(--app-border)] bg-[var(--app-subtle-bg)] px-4 py-3 sm:flex-row sm:items-center"
        >
            <div className="min-w-0 flex-1">
                <div className="text-[11px] font-semibold uppercase tracking-[0.08em] text-[var(--app-hint)]">
                    {t('richBlock.artifact.label')}
                </div>
                <div className="mt-0.5 break-words text-sm font-semibold text-[var(--app-fg)]">{block.title}</div>
                {block.summary ? (
                    <p className="mt-1 whitespace-pre-wrap break-words text-sm leading-6 text-[var(--app-hint)]">
                        {block.summary}
                    </p>
                ) : null}
                <div className="mt-1 truncate font-mono text-[11px] text-[var(--app-hint)]" title={block.path}>
                    {block.kind} · {block.path}
                </div>
            </div>
            <Button
                type="button"
                size="sm"
                variant="outline"
                disabled={!open}
                onClick={() => open?.(block.path, block.kind)}
            >
                {t('richBlock.artifact.open')}
            </Button>
        </section>
    )
}

export function RichBlockCard({ block }: { block: RichBlock }) {
    switch (block.type) {
        case 'metric':
            return <MetricBlock block={block} />
        case 'table':
            return <TableBlock block={block} />
        case 'callout':
            return <CalloutBlock block={block} />
        case 'actions':
            return <ActionsBlock block={block} />
        case 'artifact':
            return <ArtifactBlock block={block} />
    }
}
