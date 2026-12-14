import { useEffect, useMemo, useState } from 'react'
import QRCode from 'qrcode'
import type { RichBlock, RichBlockTone } from '@hapi/protocol'
import { useOptionalHappyChatContext } from '@/components/AssistantChat/context'
import { Button } from '@/components/ui/button'
import { ImagePreview } from '@/components/ImagePreview'
import { useTranslation } from '@/lib/use-translation'
import { downloadBase64File } from '@/lib/file-download'
import { loadFileUrlBlob, triggerBlobDownload } from '@/lib/mediaDownload'
import { tableCsvText } from '@/lib/rich-block'
import { formatFileSize } from '@/lib/file-metadata'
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

/** Direction accents for new blocks: blue/red/ink only, no green or amber. */
const DIRECTION_TEXT: Record<RichBlockTone, string> = {
    neutral: 'text-[var(--app-hint)]',
    positive: 'text-[var(--app-chart-primary)]',
    success: 'text-[var(--app-chart-primary)]',
    negative: 'text-[var(--app-badge-error-text)]',
    danger: 'text-[var(--app-badge-error-text)]',
    warning: 'text-[var(--app-hint)]',
    info: 'text-[var(--app-chart-primary)]',
}

const DIRECTION_DOT: Record<RichBlockTone, string> = {
    neutral: 'bg-[var(--app-hint)]',
    positive: 'bg-[var(--app-chart-primary)]',
    success: 'bg-[var(--app-chart-primary)]',
    negative: 'bg-[var(--app-badge-error-text)]',
    danger: 'bg-[var(--app-badge-error-text)]',
    warning: 'bg-[var(--app-hint)]',
    info: 'bg-[var(--app-chart-primary)]',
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

function compareTableCells(left: unknown, right: unknown): number {
    const a = left === null || left === undefined ? '' : String(left)
    const b = right === null || right === undefined ? '' : String(right)
    const numberA = Number(a.replaceAll(',', ''))
    const numberB = Number(b.replaceAll(',', ''))
    if (a !== '' && b !== '' && Number.isFinite(numberA) && Number.isFinite(numberB)) {
        return numberA - numberB
    }
    return a.localeCompare(b, 'zh-CN')
}

function TableBlock({ block }: { block: Extract<RichBlock, { type: 'table' }> }) {
    const { t } = useTranslation()
    const [sortKey, setSortKey] = useState<string | null>(null)
    const [sortAscending, setSortAscending] = useState(true)
    const [query, setQuery] = useState('')
    const visibleRows = useMemo(() => {
        let rows = block.rows
        if (query.trim()) {
            const needle = query.trim().toLowerCase()
            rows = rows.filter((row) =>
                block.columns.some((column) => String(row[column.key] ?? '').toLowerCase().includes(needle)),
            )
        }
        if (sortKey) {
            rows = [...rows].sort((left, right) => {
                const result = compareTableCells(left[sortKey], right[sortKey])
                return sortAscending ? result : -result
            })
        }
        return rows
    }, [block.columns, block.rows, query, sortAscending, sortKey])

    const toggleSort = (key: string) => {
        if (sortKey === key) {
            setSortAscending((value) => !value)
        } else {
            setSortKey(key)
            setSortAscending(true)
        }
    }

    const downloadCsv = () => {
        const csv = tableCsvText(
            block.columns,
            visibleRows as unknown as Record<string, unknown>[],
        )
        const blob = new Blob([`﻿${csv}`], { type: 'text/csv;charset=utf-8' })
        const url = URL.createObjectURL(blob)
        const link = document.createElement('a')
        link.href = url
        link.download = `${(block.title ?? 'table').trim() || 'table'}.csv`
        link.click()
        URL.revokeObjectURL(url)
    }

    return (
        <div
            data-hapi-rich-block="table"
            className="aui-md-table-wrapper my-3 max-w-full overflow-x-auto rounded-xl bg-[var(--app-md-table-bg)]"
        >
            {visibleRows.length > 0 ? (
                <div className="flex justify-end px-3 pt-2">
                    <button
                        type="button"
                        onClick={downloadCsv}
                        className="rounded-md border border-[var(--app-border)] px-2 py-1 text-[11px] text-[var(--app-hint)] hover:border-[var(--app-link)]"
                    >
                        {t('richBlock.artifact.download')}
                    </button>
                </div>
            ) : null}
            {block.filterable ? (
                <div className="px-3 pt-2">
                    <input
                        type="search"
                        value={query}
                        onChange={(event) => setQuery(event.target.value)}
                        placeholder={t('richBlock.table.filter')}
                        aria-label={t('richBlock.table.filter')}
                        className="w-full rounded-md border border-[var(--app-border)] bg-[var(--app-bg)] px-2 py-1 text-xs text-[var(--app-fg)] outline-none focus:border-[var(--app-link)]"
                    />
                </div>
            ) : null}
            <table className="w-full border-collapse text-sm">
                {block.title ? (
                    <caption className="px-3 pt-3 text-left text-xs text-[var(--app-hint)]">{block.title}</caption>
                ) : null}
                <thead className="bg-[var(--app-md-table-head-bg)]">
                    <tr>
                        {block.columns.map((column) => {
                            const selected = sortKey === column.key
                            return (
                                <th
                                    key={column.key}
                                    scope="col"
                                    aria-sort={selected ? (sortAscending ? 'ascending' : 'descending') : 'none'}
                                    className={cn(
                                        'px-3 py-2 font-semibold text-[var(--app-fg)]',
                                        ALIGN_CLASS[column.align ?? 'left'],
                                    )}
                                >
                                    {block.sortable ? (
                                        <button
                                            type="button"
                                            onClick={() => toggleSort(column.key)}
                                            className="inline-flex items-center gap-1 hover:underline"
                                        >
                                            {column.label}
                                            {selected ? (sortAscending ? '↑' : '↓') : ''}
                                        </button>
                                    ) : (
                                        column.label
                                    )}
                                </th>
                            )
                        })}
                    </tr>
                </thead>
                <tbody>
                    {visibleRows.length === 0 ? (
                        <tr>
                            <td colSpan={block.columns.length} className="px-3 py-3 text-xs text-[var(--app-hint)]">
                                {t('richBlock.table.noRows')}
                            </td>
                        </tr>
                    ) : visibleRows.map((row, rowIndex) => (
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

function MetricsBlock({ block }: { block: Extract<RichBlock, { type: 'metrics' }> }) {
    // 1 个和 3 个用通栏居中（3 个纵排、行间加分隔线）；5 个用 2+2+1，末行通栏。
    const stacked = block.items.length === 1 || block.items.length === 3
    return (
        <section
            data-hapi-rich-block="metrics"
            className="my-3 min-w-0 rounded-xl border border-[var(--app-border)] bg-[var(--app-subtle-bg)] px-4 py-3"
        >
            {block.title ? (
                <div className="mb-2 text-xs text-[var(--app-hint)]">{block.title}</div>
            ) : null}
            <div className={cn('grid', stacked ? 'grid-cols-1' : 'grid-cols-2 gap-3')}>
                {block.items.map((item, index) => (
                    <div
                        key={`${item.label}-${index}`}
                        className={cn(
                            'min-w-0',
                            stacked && 'py-2.5 text-center first:pt-0 last:pb-0',
                            stacked && index > 0 && 'border-t border-[var(--app-divider)]',
                            block.items.length === 5 && index === 4 && 'col-span-2',
                        )}
                    >
                        <div className="truncate text-[11px] text-[var(--app-hint)]">{item.label}</div>
                        <div className="truncate text-lg font-semibold text-[var(--app-fg)]">{item.value}</div>
                        {item.delta ? (
                            <div className={cn('truncate text-[11px]', DIRECTION_TEXT[item.tone ?? 'neutral'])}>
                                {item.delta}
                            </div>
                        ) : null}
                        {item.spark && item.spark.length > 1 ? (
                            <svg viewBox="0 0 100 24" aria-hidden="true" className="mt-1 h-6 w-full">
                                <polyline
                                    points={(() => {
                                        const min = Math.min(...item.spark!)
                                        const max = Math.max(...item.spark!)
                                        const span = max - min || 1
                                        return item.spark!.map((value, index) =>
                                            `${(index / (item.spark!.length - 1)) * 100},${24 - ((value - min) / span) * 22}`,
                                        ).join(' ')
                                    })()}
                                    fill="none"
                                    stroke="var(--app-chart-primary)"
                                    strokeWidth={1.5}
                                    strokeLinecap="round"
                                    strokeLinejoin="round"
                                />
                            </svg>
                        ) : null}
                    </div>
                ))}
            </div>
        </section>
    )
}

const PROGRESS_STATUS_CLASS = {
    pending: 'text-[var(--app-hint)]',
    active: 'text-[var(--app-badge-success-text)]',
    done: 'text-[var(--app-badge-success-text)]',
    error: 'text-[var(--app-badge-error-text)]',
} as const

const PROGRESS_STATUS_GLYPH = {
    pending: '○',
    active: '◐',
    done: '✓',
    error: '!',
} as const

function ProgressBlock({ block }: { block: Extract<RichBlock, { type: 'progress' }> }) {
    const percent = block.percent
    return (
        <section
            data-hapi-rich-block="progress"
            className="my-3 min-w-0 rounded-xl border border-[var(--app-border)] bg-[var(--app-subtle-bg)] px-4 py-3"
        >
            {block.title ? <div className="text-xs text-[var(--app-hint)]">{block.title}</div> : null}
            {percent !== undefined ? (
                <>
                    <div className="mt-1 flex items-center justify-between gap-3">
                        <span className="min-w-0 truncate text-sm text-[var(--app-fg)]">{block.label ?? ''}</span>
                        <span className="shrink-0 text-sm font-semibold tabular-nums text-[var(--app-badge-success-text)]">
                            {Number.isInteger(percent) ? percent : percent.toFixed(1)}%
                        </span>
                    </div>
                    <div
                        className="mt-2 h-1.5 overflow-hidden rounded-full bg-[var(--app-border)]"
                        role="progressbar"
                        aria-valuemin={0}
                        aria-valuemax={100}
                        aria-valuenow={percent}
                        aria-label={block.title ?? block.label ?? 'Progress'}
                    >
                        <div className="h-full rounded-full bg-[var(--app-badge-success-text)]" style={{ width: `${percent}%` }} />
                    </div>
                </>
            ) : null}
            {block.detail ? <div className="mt-1.5 text-[11px] text-[var(--app-hint)]">{block.detail}</div> : null}
            {block.steps && block.steps.length > 0 ? (
                <ul className="mt-2 space-y-1">
                    {block.steps.map((step, index) => (
                        <li key={`${step.label}-${index}`} className="flex items-start gap-2 text-sm">
                            <span className={cn('w-4 shrink-0 text-center text-xs', PROGRESS_STATUS_CLASS[step.status])}>
                                {PROGRESS_STATUS_GLYPH[step.status]}
                            </span>
                            <span className={step.status === 'pending' ? 'text-[var(--app-hint)]' : 'text-[var(--app-fg)]'}>
                                {step.label}
                            </span>
                        </li>
                    ))}
                </ul>
            ) : null}
        </section>
    )
}

function TimelineBlock({ block }: { block: Extract<RichBlock, { type: 'timeline' }> }) {
    return (
        <section
            data-hapi-rich-block="timeline"
            className="my-3 min-w-0 rounded-xl border border-[var(--app-border)] bg-[var(--app-subtle-bg)] px-4 py-3"
        >
            {block.title ? <div className="mb-2 text-xs text-[var(--app-hint)]">{block.title}</div> : null}
            <ol className="space-y-3">
                {block.items.map((item, index) => (
                    <li key={`${item.title}-${index}`} className="flex items-start gap-3">
                        <span className="w-12 shrink-0 pt-0.5 text-right text-[11px] tabular-nums text-[var(--app-hint)]">
                            {item.time ?? ''}
                        </span>
                        <span
                            aria-hidden="true"
                            className={cn('mt-1.5 h-2 w-2 shrink-0 rounded-full', DIRECTION_DOT[item.tone ?? 'neutral'])}
                        />
                        <div className="min-w-0 flex-1">
                            <div className="text-sm font-semibold text-[var(--app-fg)]">{item.title}</div>
                            {item.body ? (
                                <div className="text-sm leading-6 text-[var(--app-hint)]">{item.body}</div>
                            ) : null}
                        </div>
                    </li>
                ))}
            </ol>
        </section>
    )
}

function RankingBlock({ block }: { block: Extract<RichBlock, { type: 'ranking' }> }) {
    return (
        <section
            data-hapi-rich-block="ranking"
            className="my-3 min-w-0 rounded-xl border border-[var(--app-border)] bg-[var(--app-subtle-bg)] px-4 py-3"
        >
            {block.title ? <div className="mb-1 text-xs text-[var(--app-hint)]">{block.title}</div> : null}
            <ol>
                {block.items.map((item, index) => (
                    <li
                        key={`${item.label}-${index}`}
                        className="flex items-center gap-3 border-t border-[var(--app-divider)] py-2 first:border-t-0"
                    >
                        <span className="w-5 shrink-0 text-center text-xs tabular-nums text-[var(--app-hint)]">
                            {index + 1}
                        </span>
                        <div className="min-w-0 flex-1">
                            <div className="truncate text-sm text-[var(--app-fg)]">{item.label}</div>
                            {item.delta ? (
                                <div className={cn('text-[11px]', DIRECTION_TEXT[item.tone ?? 'neutral'])}>{item.delta}</div>
                            ) : null}
                        </div>
                        <span className={cn('shrink-0 text-sm font-semibold tabular-nums', DIRECTION_TEXT[item.tone ?? 'neutral'])}>
                            {item.value}{block.unit ?? ''}
                        </span>
                    </li>
                ))}
            </ol>
        </section>
    )
}

function CitationsBlock({ block }: { block: Extract<RichBlock, { type: 'citations' }> }) {
    return (
        <section
            data-hapi-rich-block="citations"
            className="my-3 min-w-0 rounded-xl border border-[var(--app-border)] bg-[var(--app-subtle-bg)] px-4 py-3"
        >
            {block.title ? <div className="mb-1 text-xs text-[var(--app-hint)]">{block.title}</div> : null}
            <ol className="space-y-2">
                {block.items.map((item, index) => (
                    <li key={`${item.title}-${index}`} className="flex items-start gap-2 text-sm">
                        <span className="shrink-0 text-[11px] text-[var(--app-hint)]">[{index + 1}]</span>
                        <div className="min-w-0">
                            {item.url ? (
                                <a
                                    href={item.url}
                                    target="_blank"
                                    rel="noopener noreferrer"
                                    className="break-words font-medium text-[var(--app-link)] underline-offset-2 hover:underline"
                                >
                                    {item.title}
                                </a>
                            ) : (
                                <span className="break-words font-medium text-[var(--app-fg)]">{item.title}</span>
                            )}
                            {item.snippet ? (
                                <p className="mt-0.5 break-words text-[11px] leading-5 text-[var(--app-hint)]">
                                    {item.snippet}
                                </p>
                            ) : null}
                        </div>
                    </li>
                ))}
            </ol>
        </section>
    )
}

function QrBlock({ block }: { block: Extract<RichBlock, { type: 'qr' }> }) {
    const [dataUrl, setDataUrl] = useState<string | null>(null)
    useEffect(() => {
        let live = true
        setDataUrl(null)
        void QRCode.toDataURL(block.text, { width: 240, margin: 1 }).then((value) => {
            if (live) setDataUrl(value)
        }).catch(() => {
            if (live) setDataUrl(null)
        })
        return () => {
            live = false
        }
    }, [block.text])
    return (
        <section
            data-hapi-rich-block="qr"
            className="my-3 flex min-w-0 flex-col items-center rounded-xl border border-[var(--app-border)] bg-[var(--app-subtle-bg)] px-4 py-3"
        >
            {block.title ? <div className="mb-2 self-start text-xs text-[var(--app-hint)]">{block.title}</div> : null}
            {dataUrl ? (
                <img src={dataUrl} alt={block.label ?? block.text} className="h-48 w-48 rounded-md bg-white p-1" />
            ) : (
                <div className="flex h-48 w-48 items-center justify-center rounded-md bg-[var(--app-border)] text-xs text-[var(--app-hint)]">
                    QR
                </div>
            )}
            {block.label ? <div className="mt-2 text-center text-[11px] text-[var(--app-hint)]">{block.label}</div> : null}
        </section>
    )
}

function LinkBlock({ block }: { block: Extract<RichBlock, { type: 'link' }> }) {
    return (
        <a
            data-hapi-rich-block="link"
            href={block.url}
            target="_blank"
            rel="noopener noreferrer"
            className="my-3 block min-w-0 rounded-xl border border-[var(--app-border)] bg-[var(--app-subtle-bg)] px-4 py-3 no-underline hover:border-[var(--app-link)]"
        >
            {block.site ? <div className="text-[11px] text-[var(--app-hint)]">{block.site}</div> : null}
            <div className="mt-0.5 break-words text-sm font-semibold text-[var(--app-link)]">{block.title}</div>
            {block.description ? (
                <p className="mt-1 break-words text-sm leading-6 text-[var(--app-hint)]">{block.description}</p>
            ) : null}
            <div className="mt-1 truncate font-mono text-[11px] text-[var(--app-hint)]">{block.url}</div>
        </a>
    )
}

/** Native download card: the hub capability URL downloads directly. */
function FileBlock({ block }: { block: Extract<RichBlock, { type: 'file' }> }) {
    const { t } = useTranslation()
    const [downloading, setDownloading] = useState(false)
    const [progress, setProgress] = useState<number | null>(null)
    const [error, setError] = useState<string | null>(null)
    const size = formatFileSize(block.size)
    const meta = [size, block.description].filter((value): value is string => Boolean(value)).join(' · ')
    const badge = (block.fileName.split('.').pop() ?? '').slice(0, 4).toUpperCase() || 'FILE'
    const handleDownload = (event: React.MouseEvent<HTMLAnchorElement>) => {
        event.preventDefault()
        if (downloading) return
        setError(null)
        setDownloading(true)
        setProgress(null)
        void loadFileUrlBlob(block.url, block.fileName, {
            onProgress: (loaded, total) => {
                if (total && total > 0) {
                    setProgress(Math.min(100, Math.round((loaded / total) * 100)))
                }
            }
        })
            .then((blob) => triggerBlobDownload(blob, block.fileName))
            .catch((err: unknown) => {
                setError(err instanceof Error ? err.message : t('richBlock.file.downloadFailed'))
            })
            .finally(() => {
                setDownloading(false)
                setProgress(null)
            })
    }
    return (
        <section
            data-hapi-rich-block="file"
            className="my-3 flex min-w-0 items-center gap-3 rounded-xl border border-[var(--app-border)] bg-[var(--app-subtle-bg)] px-4 py-3"
        >
            <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-[var(--app-border)] text-[10px] font-semibold uppercase text-[var(--app-fg)]">
                {badge}
            </div>
            <div className="min-w-0 flex-1">
                <div className="break-words text-sm font-semibold text-[var(--app-fg)]">
                    {block.title ?? block.fileName}
                </div>
                <div className="mt-0.5 truncate text-[11px] text-[var(--app-hint)]">
                    {meta || t('richBlock.file.label')}
                </div>
                {error ? (
                    <div role="alert" className="mt-0.5 truncate text-[11px] text-red-600">
                        {t('richBlock.file.downloadFailed')}: {error}
                    </div>
                ) : null}
            </div>
            <a
                href={block.url}
                target="_blank"
                rel="noopener noreferrer"
                download={block.fileName}
                aria-busy={downloading || undefined}
                onClick={handleDownload}
                className="shrink-0 rounded-lg border border-[var(--app-border)] px-3 py-1.5 text-xs font-medium text-[var(--app-fg)] no-underline hover:border-[var(--app-link)]"
            >
                {downloading
                    ? progress !== null
                        ? t('media.displayed.downloading', { percent: progress })
                        : t('misc.loading')
                    : t('richBlock.artifact.download')}
            </a>
        </section>
    )
}

function SourceBlock({ block }: { block: Extract<RichBlock, { type: 'source' }> }) {
    return (
        <section
            data-hapi-rich-block="source"
            className="my-2 min-w-0 text-[11px] leading-5 text-[var(--app-hint)]"
        >
            {block.title ? <span className="font-medium text-[var(--app-fg)]">{block.title}：</span> : null}
            {block.url ? (
                <a href={block.url} target="_blank" rel="noopener noreferrer" className="underline-offset-2 hover:underline">
                    {block.text}
                </a>
            ) : (
                <span>{block.text}</span>
            )}
        </section>
    )
}

function FootnotesBlock({ block }: { block: Extract<RichBlock, { type: 'footnotes' }> }) {
    return (
        <section
            data-hapi-rich-block="footnotes"
            className="my-3 min-w-0 rounded-xl border border-[var(--app-border)] bg-[var(--app-subtle-bg)] px-4 py-3"
        >
            {block.title ? <div className="mb-1 text-xs text-[var(--app-hint)]">{block.title}</div> : null}
            <ol className="space-y-1">
                {block.items.map((item, index) => (
                    <li key={`${item.text}-${index}`} className="flex items-start gap-2 text-[11px] leading-5 text-[var(--app-hint)]">
                        <span className="shrink-0">[{index + 1}]</span>
                        {item.url ? (
                            <a href={item.url} target="_blank" rel="noopener noreferrer" className="underline-offset-2 hover:underline">
                                {item.text}
                            </a>
                        ) : (
                            <span>{item.text}</span>
                        )}
                    </li>
                ))}
            </ol>
        </section>
    )
}

function GalleryBlock({ block }: { block: Extract<RichBlock, { type: 'gallery' }> }) {
    return (
        <section
            data-hapi-rich-block="gallery"
            className="my-3 min-w-0 rounded-xl border border-[var(--app-border)] bg-[var(--app-subtle-bg)] px-4 py-3"
        >
            {block.title ? <div className="mb-2 text-xs text-[var(--app-hint)]">{block.title}</div> : null}
            <div className="grid grid-cols-2 gap-2 sm:grid-cols-3">
                {block.items.map((item, index) => (
                    <figure key={`${item.url}-${index}`} className="min-w-0">
                        <ImagePreview
                            src={item.url}
                            fileName={item.alt ?? item.caption ?? `image-${index + 1}`}
                            label={item.alt ?? item.caption ?? `image-${index + 1}`}
                            galleryId="hapi-rich-gallery"
                            buttonClassName="block w-full cursor-zoom-in overflow-hidden rounded-lg"
                            imageClassName="h-24 w-full object-cover"
                        />
                        {item.caption ? (
                            <figcaption className="mt-1 line-clamp-2 text-[11px] leading-4 text-[var(--app-hint)]">
                                {item.caption}
                            </figcaption>
                        ) : null}
                    </figure>
                ))}
            </div>
        </section>
    )
}

function TagsBlock({ block }: { block: Extract<RichBlock, { type: 'tags' }> }) {
    return (
        <section
            data-hapi-rich-block="tags"
            aria-label={block.title}
            className="my-3 flex min-w-0 flex-wrap items-center gap-2"
        >
            {block.title ? <span className="text-xs text-[var(--app-hint)]">{block.title}</span> : null}
            {block.items.map((item, index) => (
                <span
                    key={`${item.label}-${index}`}
                    className={cn(
                        'rounded-full border border-[var(--app-border)] px-2.5 py-0.5 text-xs',
                        DIRECTION_TEXT[item.tone ?? 'neutral'],
                    )}
                >
                    {item.label}
                </span>
            ))}
        </section>
    )
}

function DetailsBlock({ block }: { block: Extract<RichBlock, { type: 'details' }> }) {
    return (
        <details
            data-hapi-rich-block="details"
            className="my-3 min-w-0 rounded-xl border border-[var(--app-border)] bg-[var(--app-subtle-bg)] px-4 py-3"
        >
            <summary className="cursor-pointer text-sm font-semibold text-[var(--app-fg)]">{block.title}</summary>
            <p className="mt-2 whitespace-pre-wrap break-words text-sm leading-6 text-[var(--app-hint)]">{block.body}</p>
        </details>
    )
}

function ComparisonBlock({ block }: { block: Extract<RichBlock, { type: 'comparison' }> }) {
    return (
        <div
            data-hapi-rich-block="comparison"
            className="my-3 max-w-full overflow-x-auto rounded-xl border border-[var(--app-border)] bg-[var(--app-subtle-bg)]"
        >
            <table className="w-full border-collapse text-sm">
                {block.title ? (
                    <caption className="px-3 pt-3 text-left text-xs text-[var(--app-hint)]">{block.title}</caption>
                ) : null}
                <thead>
                    <tr>
                        <th className="px-3 py-2 text-left text-xs text-[var(--app-hint)]" />
                        {block.columns.map((column) => (
                            <th key={column} className="px-3 py-2 text-center text-xs font-semibold text-[var(--app-fg)]">
                                {column}
                            </th>
                        ))}
                    </tr>
                </thead>
                <tbody>
                    {block.rows.map((row, index) => (
                        <tr key={`${row.label}-${index}`} className="border-t border-[var(--app-divider)]">
                            <th scope="row" className="px-3 py-2 text-left text-xs font-normal text-[var(--app-hint)]">
                                {row.label}
                            </th>
                            {row.values.map((value, valueIndex) => (
                                <td key={`${value}-${valueIndex}`} className="px-3 py-2 text-center text-[var(--app-fg)]">
                                    {value}
                                </td>
                            ))}
                        </tr>
                    ))}
                </tbody>
            </table>
        </div>
    )
}


const CHART_PALETTE = [
    'var(--app-chart-primary)',
    'var(--app-badge-error-text)',
    'var(--app-hint)',
    'color-mix(in srgb, var(--app-chart-primary) 55%, var(--app-bg))',
    'color-mix(in srgb, var(--app-badge-error-text) 55%, var(--app-bg))',
    'color-mix(in srgb, var(--app-hint) 55%, var(--app-bg))',
    'color-mix(in srgb, var(--app-chart-primary) 32%, var(--app-bg))',
    'color-mix(in srgb, var(--app-badge-error-text) 32%, var(--app-bg))',
]

function ChartBlock({ block }: { block: Extract<RichBlock, { type: 'chart' }> }) {
    const width = 340
    const height = 150
    const left = 8
    const right = 8
    const top = 8
    const bottom = 8
    const plotWidth = width - left - right
    const plotHeight = height - top - bottom

    const values = block.data.flatMap((point) =>
        block.series
            .map((series) => point[series.key])
            .filter((value): value is number => typeof value === 'number'),
    )
    const maxValue = Math.max(0, ...values)
    const minValue = Math.min(0, ...values)
    const span = maxValue - minValue || 1
    const yFor = (value: number) => top + ((maxValue - value) / span) * plotHeight
    const zeroY = Math.min(top + plotHeight, Math.max(top, yFor(0)))
    const groupWidth = plotWidth / block.data.length
    const colors: Record<string, string> = {
        primary: 'var(--app-chart-primary)',
        danger: 'var(--app-badge-error-text)',
        neutral: 'var(--app-hint)',
    }
    const chartDescription = [
        block.title,
        ...block.data.map((point) => {
            const readings = block.series
                .map((series) => {
                    const value = point[series.key]
                    if (typeof value !== 'number') return null
                    const unit = block.unit ?? ''
                    return `${series.label} ${value}${unit}`
                })
                .filter((value): value is string => Boolean(value))
            return `${String(point[block.xKey])} ${readings.join('，')}`
        }),
    ].join('；')

    if (block.chartType === 'gauge') {
        const value = block.data.flatMap((point) => block.series.map((series) => point[series.key]))
            .find((item): item is number => typeof item === 'number') ?? 0
        const min = block.min ?? 0
        const max = block.max ?? 100
        const range = max - min || 1
        const fraction = Math.min(1, Math.max(0, (value - min) / range))
        const radius = 55
        const circumference = 2 * Math.PI * radius
        return (
            <figure
                data-hapi-rich-block="chart"
                className="my-3 min-w-0 rounded-xl border border-[var(--app-border)] bg-[var(--app-subtle-bg)] px-4 py-3"
            >
                <figcaption className="text-sm font-semibold text-[var(--app-fg)]">{block.title}</figcaption>
                <svg viewBox="0 0 340 160" role="img" aria-label={chartDescription} className="mt-2 block w-full">
                    <circle
                        cx={170}
                        cy={80}
                        r={radius}
                        fill="none"
                        stroke="var(--app-border)"
                        strokeWidth={14}
                        strokeLinecap="round"
                        strokeDasharray={`${circumference * 0.75} ${circumference}`}
                        transform="rotate(135 170 80)"
                    />
                    <circle
                        cx={170}
                        cy={80}
                        r={radius}
                        fill="none"
                        stroke="var(--app-chart-primary)"
                        strokeWidth={14}
                        strokeLinecap="round"
                        strokeDasharray={`${circumference * 0.75 * fraction} ${circumference}`}
                        transform="rotate(135 170 80)"
                    />
                    <text x={170} y={82} textAnchor="middle" fill="var(--app-fg)" fontSize={26} fontWeight={700}>
                        {value}{block.unit ?? ''}
                    </text>
                    <text x={170} y={104} textAnchor="middle" fill="var(--app-hint)" fontSize={11}>
                        {block.series[0]?.label ?? ''}
                    </text>
                </svg>
            </figure>
        )
    }

    if (block.chartType === 'heatmap') {
        const allValues = block.data.flatMap((point) =>
            block.series.map((series) => point[series.key]).filter((value): value is number => typeof value === 'number'),
        )
        const maxValue = Math.max(...allValues, 1)
        return (
            <section
                data-hapi-rich-block="chart"
                className="my-3 min-w-0 rounded-xl border border-[var(--app-border)] bg-[var(--app-subtle-bg)] px-4 py-3"
            >
                <div className="text-sm font-semibold text-[var(--app-fg)]">{block.title}</div>
                <div className="mt-2 space-y-1">
                    {block.series.map((series) => (
                        <div key={series.key} className="flex items-center gap-1">
                            <span className="w-16 shrink-0 truncate text-[10px] text-[var(--app-hint)]">{series.label}</span>
                            {block.data.map((point, index) => {
                                const value = point[series.key]
                                const alpha = typeof value === 'number' ? 0.08 + 0.82 * Math.min(1, Math.max(0, value / maxValue)) : 0.04
                                return (
                                    <div
                                        key={`${series.key}-${index}`}
                                        className="flex h-8 min-w-0 flex-1 items-center justify-center rounded text-[10px]"
                                        style={{ backgroundColor: `rgba(59,130,246,${alpha})` }}
                                    >
                                        <span className={alpha > 0.55 ? 'text-white' : 'text-[var(--app-fg)]'}>
                                            {typeof value === 'number' ? value : '—'}
                                        </span>
                                    </div>
                                )
                            })}
                        </div>
                    ))}
                    <div className="flex gap-1 pl-[68px]">
                        {block.data.map((point, index) => (
                            <span key={index} className="min-w-0 flex-1 truncate text-center text-[10px] text-[var(--app-hint)]">
                                {String(point[block.xKey])}
                            </span>
                        ))}
                    </div>
                </div>
            </section>
        )
    }

    if (block.chartType === 'scatter') {
        const xs = block.data.map((point) => Number(point[block.xKey])).filter(Number.isFinite)
        const ys = block.data.flatMap((point) =>
            block.series.map((series) => point[series.key]).filter((value): value is number => typeof value === 'number'),
        )
        const minX = Math.min(...xs, 0)
        const maxX = Math.max(...xs, 1)
        const minY = Math.min(...ys, 0)
        const maxY = Math.max(...ys, 1)
        const xSpan = maxX - minX || 1
        const ySpan = maxY - minY || 1
        const plot = { left: 12, right: 8, top: 10, bottom: 10, width: 320, height: 140 }
        return (
            <figure
                data-hapi-rich-block="chart"
                className="my-3 min-w-0 rounded-xl border border-[var(--app-border)] bg-[var(--app-subtle-bg)] px-4 py-3"
            >
                <figcaption className="text-sm font-semibold text-[var(--app-fg)]">{block.title}</figcaption>
                <svg viewBox="0 0 340 160" role="img" aria-label={chartDescription} className="mt-2 block w-full">
                    <line x1={plot.left} y1={plot.top + plot.height} x2={plot.left + plot.width} y2={plot.top + plot.height} stroke="var(--app-divider)" />
                    <line x1={plot.left} y1={plot.top} x2={plot.left} y2={plot.top + plot.height} stroke="var(--app-divider)" />
                    {block.series.map((series, seriesIndex) =>
                        block.data.map((point, index) => {
                            const x = Number(point[block.xKey])
                            const y = point[series.key]
                            if (!Number.isFinite(x) || typeof y !== 'number') return null
                            const cx = plot.left + ((x - minX) / xSpan) * plot.width
                            const cy = plot.top + ((maxY - y) / ySpan) * plot.height
                            return (
                                <circle
                                    key={`${series.key}-${index}`}
                                    cx={cx}
                                    cy={cy}
                                    r={4.5}
                                    fill={CHART_PALETTE[seriesIndex % CHART_PALETTE.length]}
                                    opacity={0.85}
                                />
                            )
                        })
                    )}
                </svg>
                <div className="mt-1 flex flex-wrap gap-3">
                    {block.series.map((series, index) => (
                        <span key={series.key} className="inline-flex items-center gap-1 text-[11px] text-[var(--app-hint)]">
                            <span className="h-2 w-2 rounded-full" style={{ backgroundColor: CHART_PALETTE[index % CHART_PALETTE.length] }} />
                            {series.label}
                        </span>
                    ))}
                </div>
            </figure>
        )
    }

    if (block.chartType === 'pie' || block.chartType === 'donut') {
        const series = block.series[0]
        const slices = block.data.map((point, index) => {
            const raw = series ? point[series.key] : null
            return {
                label: String(point[block.xKey]),
                value: typeof raw === 'number' ? raw : 0,
                color: CHART_PALETTE[index % CHART_PALETTE.length],
            }
        })
        const total = slices.reduce((sum, slice) => sum + slice.value, 0)
        let cursor = 0
        const stops = slices.map((slice) => {
            const start = total > 0 ? (cursor / total) * 360 : 0
            cursor += slice.value
            const end = total > 0 ? (cursor / total) * 360 : 0
            return `${slice.color} ${start}deg ${end}deg`
        })
        return (
            <figure
                data-hapi-rich-block="chart"
                className="my-3 min-w-0 rounded-xl border border-[var(--app-border)] bg-[var(--app-subtle-bg)] px-4 py-3"
            >
                <figcaption className="text-sm font-semibold text-[var(--app-fg)]">{block.title}</figcaption>
                <div className="mt-3 flex flex-col items-center gap-3 sm:flex-row">
                    <div
                        role="img"
                        aria-label={chartDescription}
                        className="relative h-36 w-36 shrink-0 rounded-full"
                        style={{ background: `conic-gradient(${stops.join(', ') || 'var(--app-border) 0deg 360deg'})` }}
                    >
                        {block.chartType === 'donut' ? (
                            <div className="absolute inset-8 rounded-full bg-[var(--app-subtle-bg)]" />
                        ) : null}
                    </div>
                    <ul className="min-w-0 flex-1 space-y-1">
                        {slices.map((slice) => (
                            <li key={slice.label} className="flex items-center gap-2 text-xs">
                                <span
                                    aria-hidden="true"
                                    className="h-2 w-2 shrink-0 rounded-full"
                                    style={{ backgroundColor: slice.color }}
                                />
                                <span className="min-w-0 flex-1 truncate text-[var(--app-fg)]">{slice.label}</span>
                                <span className="shrink-0 tabular-nums text-[var(--app-hint)]">
                                    {slice.value}{block.unit ?? ''}
                                    {total > 0 ? ` · ${((slice.value / total) * 100).toFixed(1)}%` : ''}
                                </span>
                            </li>
                        ))}
                    </ul>
                </div>
            </figure>
        )
    }

    const compact = block.compact === true

    return (
        <figure
            data-hapi-rich-block="chart"
            className="my-3 min-w-0 rounded-xl border border-[var(--app-border)] bg-[var(--app-subtle-bg)] px-4 py-3"
        >
            <figcaption className="text-sm font-semibold text-[var(--app-fg)]">{block.title}</figcaption>
            <svg
                viewBox={`0 0 ${width} ${height}`}
                role="img"
                aria-label={chartDescription}
                className={compact ? 'mt-1 h-16 w-full' : 'mt-2 block w-full'}
            >
                <title>{block.title}</title>
                {[0, 1, 2, 3].map((index) => {
                    const y = top + (plotHeight * index) / 3
                    return (
                        <line
                            key={`grid-${index}`}
                            x1={left}
                            y1={y}
                            x2={left + plotWidth}
                            y2={y}
                            stroke="var(--app-divider)"
                            strokeWidth={0.6}
                            opacity={0.7}
                        />
                    )
                })}
                <line
                    x1={left}
                    y1={zeroY}
                    x2={left + plotWidth}
                    y2={zeroY}
                    stroke="var(--app-hint)"
                    strokeWidth={0.8}
                    opacity={0.7}
                />
                {block.annotations?.map((annotation) => {
                    const index = block.data.findIndex((point) => String(point[block.xKey]) === annotation.x)
                    if (index < 0) return null
                    const x = left + (plotWidth / block.data.length) * (index + 0.5)
                    return (
                        <line
                            key={`annotation-${annotation.x}-${annotation.label}`}
                            x1={x}
                            y1={top}
                            x2={x}
                            y2={top + plotHeight}
                            stroke="var(--app-badge-error-text)"
                            strokeWidth={1}
                            strokeDasharray="3 3"
                            opacity={0.55}
                        />
                    )
                })}
                {block.chartType === 'stackedBar' ? (
                    block.data.map((point, index) => {
                        const barWidth = Math.max(2, groupWidth * 0.56)
                        const start = left + groupWidth * (index + 0.5) - barWidth / 2
                        let cursor = 0
                        return block.series.map((series) => {
                            const value = point[series.key]
                            if (typeof value !== 'number' || value === 0) return null
                            const from = yFor(cursor)
                            cursor += value
                            const to = yFor(cursor)
                            return (
                                <rect
                                    key={`stack-${index}-${series.key}`}
                                    x={start}
                                    y={Math.min(from, to)}
                                    width={barWidth}
                                    height={Math.max(1, Math.abs(to - from))}
                                    fill={colors[series.tone ?? 'primary']}
                                />
                            )
                        })
                    })
                ) : block.chartType === 'bar' ? (
                    block.data.flatMap((point, index) => {
                        const barWidth = Math.max(2, (groupWidth * 0.68) / block.series.length)
                        const totalWidth = barWidth * block.series.length
                        const start = left + groupWidth * (index + 0.5) - totalWidth / 2
                        return block.series.map((series, seriesIndex) => {
                            const value = point[series.key]
                            if (typeof value !== 'number') return null
                            const y = yFor(value)
                            return (
                                <rect
                                    key={`bar-${index}-${series.key}`}
                                    x={start + seriesIndex * barWidth}
                                    y={Math.min(y, zeroY)}
                                    width={Math.max(1, barWidth * 0.82)}
                                    height={Math.max(1, Math.abs(zeroY - y))}
                                    rx={2}
                                    fill={colors[series.tone ?? 'primary']}
                                />
                            )
                        })
                    })
                ) : (
                    block.series.map((series) => {
                        const points = block.data
                            .map((point, index) => {
                                const value = point[series.key]
                                if (typeof value !== 'number') return null
                                return `${left + groupWidth * (index + 0.5)},${yFor(value)}`
                            })
                            .filter((value): value is string => Boolean(value))
                        return (
                            <g key={`line-${series.key}`}>
                                {block.chartType === 'area' && points.length > 0 ? (
                                    <polygon
                                        points={`${points} ${points[points.length - 1]!.split(',')[0]},${zeroY} ${points[0]!.split(',')[0]},${zeroY}`}
                                        fill={colors[series.tone ?? 'primary']}
                                        opacity={0.16}
                                    />
                                ) : null}
                                <polyline
                                    points={points.join(' ')}
                                    fill="none"
                                    stroke={colors[series.tone ?? 'primary']}
                                    strokeWidth={2}
                                    strokeLinejoin="round"
                                    strokeLinecap="round"
                                />
                                {block.data.map((point, index) => {
                                    const value = point[series.key]
                                    if (typeof value !== 'number') return null
                                    return (
                                        <circle
                                            key={`dot-${series.key}-${index}`}
                                            cx={left + groupWidth * (index + 0.5)}
                                            cy={yFor(value)}
                                            r={3}
                                            fill={colors[series.tone ?? 'primary']}
                                        />
                                    )
                                })}
                            </g>
                        )
                    })
                )}
            </svg>
            {compact ? null : (
                <>
                    <div className="mt-1 flex w-full">
                        {block.data.map((point, index) => (
                            <div
                                key={`x-${index}`}
                                className="min-w-0 flex-1 truncate text-center text-[10px] leading-4 text-[var(--app-hint)]"
                                title={String(point[block.xKey])}
                            >
                                {String(point[block.xKey])}
                            </div>
                        ))}
                    </div>
                    <div className="mt-2 flex flex-wrap items-center gap-x-3 gap-y-1">
                        {block.series.map((series) => (
                            <span key={series.key} className="inline-flex items-center gap-1 text-[11px] text-[var(--app-hint)]">
                                <span
                                    aria-hidden="true"
                                    className="inline-block h-2 w-2 rounded-full"
                                    style={{ backgroundColor: colors[series.tone ?? 'primary'] }}
                                />
                                {series.label}
                            </span>
                        ))}
                        {block.unit ? (
                            <span className="text-[11px] text-[var(--app-hint)]">{block.unit}</span>
                        ) : null}
                    </div>
                </>
            )}
            {block.annotations && block.annotations.length > 0 ? (
                <div className="mt-2 space-y-0.5 border-t border-[var(--app-divider)] pt-2">
                    {block.annotations.map((annotation) => (
                        <div key={`${annotation.x}-${annotation.label}`} className="text-[11px] text-[var(--app-hint)]">
                            <span className="font-medium text-[var(--app-fg)]">{annotation.x}</span>
                            {' · '}
                            {annotation.label}
                        </div>
                    ))}
                </div>
            ) : null}
        </figure>
    )
}

function ChoiceBlock({ block }: { block: Extract<RichBlock, { type: 'choice' }> }) {
    const ctx = useOptionalHappyChatContext()
    const send = ctx?.onSendMessage
    const { t } = useTranslation()
    const [sent, setSent] = useState<string | null>(null)
    const [draft, setDraft] = useState('')
    const canSend = Boolean(send) && !ctx?.disabled && sent === null

    const run = (message: string) => {
        if (!canSend || !send) return
        setSent(message)
        void Promise.resolve()
            .then(() => send(message))
            // Keep the block usable when the send chain rejects.
            .catch(() => setSent(null))
    }

    const freeTextLabel = block.freeTextLabel ?? t('richBlock.choice.freeText')

    return (
        <section
            role="group"
            aria-label={block.title ?? block.question}
            data-hapi-rich-block="choice"
            className="my-3 flex min-w-0 flex-col gap-2 rounded-xl border border-[var(--app-border)] bg-[var(--app-subtle-bg)] px-4 py-3"
        >
            {block.title ? (
                <div className="text-[11px] font-semibold uppercase tracking-[0.08em] text-[var(--app-hint)]">
                    {block.title}
                </div>
            ) : null}
            <h3 className="text-sm font-semibold text-[var(--app-fg)]">{block.question}</h3>
            <div className="flex flex-col gap-2">
                {block.options.map((option) => (
                    <div key={option.id} className="flex flex-col gap-1">
                        <Button
                            type="button"
                            size="sm"
                            variant={option.style === 'primary' ? 'default' : 'outline'}
                            disabled={!canSend}
                            className="w-full justify-start"
                            onClick={() => run(option.message ?? option.label)}
                        >
                            {option.label}
                        </Button>
                        {option.description ? (
                            <div className="px-1 text-[11px] leading-5 text-[var(--app-hint)]">
                                {option.description}
                            </div>
                        ) : null}
                    </div>
                ))}
            </div>
            {block.freeText ? (
                <div className="flex items-end gap-2">
                    <input
                        value={draft}
                        onChange={(event) => setDraft(event.target.value)}
                        placeholder={freeTextLabel}
                        aria-label={freeTextLabel}
                        disabled={!canSend}
                        className="min-w-0 flex-1 rounded-md border border-[var(--app-border)] bg-[var(--app-bg)] px-2 py-1 text-sm text-[var(--app-fg)] outline-none focus:border-[var(--app-link)]"
                    />
                    <Button
                        type="button"
                        size="sm"
                        variant="outline"
                        disabled={!canSend || draft.trim().length === 0}
                        onClick={() => run(draft.trim())}
                    >
                        {t('richBlock.choice.send')}
                    </Button>
                </div>
            ) : null}
            {sent ? (
                <div role="status" className="text-[11px] text-[var(--app-hint)]">
                    {t('richBlock.choice.sent', { message: sent })}
                </div>
            ) : null}
        </section>
    )
}

function ConfirmBlock({ block }: { block: Extract<RichBlock, { type: 'confirm' }> }) {
    const ctx = useOptionalHappyChatContext()
    const send = ctx?.onSendMessage
    const { t } = useTranslation()
    const [sent, setSent] = useState<string | null>(null)
    const canSend = Boolean(send) && !ctx?.disabled && sent === null
    const cancelLabel = block.cancelLabel ?? t('richBlock.confirm.cancel')
    const danger = block.danger !== false

    const run = (message: string) => {
        if (!canSend || !send) return
        setSent(message)
        void Promise.resolve()
            .then(() => send(message))
            .catch(() => setSent(null))
    }

    return (
        <section
            role="group"
            aria-label={block.title ?? block.question}
            data-hapi-rich-block="confirm"
            className="my-3 flex min-w-0 flex-col gap-2 rounded-xl border border-[var(--app-border)] bg-[var(--app-subtle-bg)] px-4 py-3"
        >
            {block.title ? (
                <div className="text-[11px] font-semibold uppercase tracking-[0.08em] text-[var(--app-hint)]">
                    {block.title}
                </div>
            ) : null}
            <h3 className="text-sm font-semibold text-[var(--app-fg)]">{block.question}</h3>
            {block.detail ? (
                <p className={cn('whitespace-pre-wrap break-words text-sm leading-6', danger ? 'text-[var(--app-badge-error-text)]' : 'text-[var(--app-fg)]')}>
                    {block.detail}
                </p>
            ) : null}
            <div className="mt-1 flex flex-col gap-2">
                <Button
                    type="button"
                    size="sm"
                    variant="outline"
                    disabled={!canSend}
                    className="w-full"
                    onClick={() => run(block.cancelMessage ?? cancelLabel)}
                >
                    {cancelLabel}
                </Button>
                <Button
                    type="button"
                    size="sm"
                    variant={danger ? 'destructive' : 'default'}
                    disabled={!canSend}
                    className="w-full"
                    onClick={() => run(block.confirmMessage)}
                >
                    {block.confirmLabel}
                </Button>
            </div>
            {sent ? (
                <div role="status" className="text-[11px] text-[var(--app-hint)]">
                    {t('richBlock.choice.sent', { message: sent })}
                </div>
            ) : null}
        </section>
    )
}

function artifactMime(path: string, kind: string): string {
    const ext = path.split('.').pop()?.toLowerCase()
    if (ext === 'md' || ext === 'markdown' || kind === 'markdown') return 'text/markdown'
    if (ext === 'html' || kind === 'html') return 'text/html'
    if (ext === 'txt' || kind === 'text') return 'text/plain'
    return 'application/octet-stream'
}

function ArtifactBlock({ block }: { block: Extract<RichBlock, { type: 'artifact' }> }) {
    const ctx = useOptionalHappyChatContext()
    const { t } = useTranslation()
    const open = ctx?.onOpenArtifact
    const [downloading, setDownloading] = useState(false)
    const [downloadError, setDownloadError] = useState(false)
    const canDownload = Boolean(ctx?.api) && Boolean(ctx?.sessionId)

    const download = async () => {
        if (!ctx?.api || !ctx.sessionId || downloading) return
        setDownloading(true)
        setDownloadError(false)
        try {
            const response = await ctx.api.readSessionFile(ctx.sessionId, block.path)
            if (!response.success || !response.content) throw new Error(response.error ?? 'read failed')
            const fileName = block.path.split('/').pop() || 'artifact'
            downloadBase64File(fileName, response.content, artifactMime(block.path, block.kind))
        } catch {
            setDownloadError(true)
        } finally {
            setDownloading(false)
        }
    }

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
            <div className="flex flex-col gap-2 sm:flex-row">
                <Button
                    type="button"
                    size="sm"
                    variant="outline"
                    disabled={!open}
                    onClick={() => open?.(block.path, block.kind)}
                >
                    {t('richBlock.artifact.open')}
                </Button>
                {canDownload ? (
                    <Button
                        type="button"
                        size="sm"
                        variant="outline"
                        disabled={downloading}
                        onClick={() => void download()}
                    >
                        {t('richBlock.artifact.download')}
                    </Button>
                ) : null}
            </div>
            {downloadError ? (
                <div role="status" className="text-[11px] text-[var(--app-badge-error-text)]">
                    {t('richBlock.artifact.downloadFailed')}
                </div>
            ) : null}
        </section>
    )
}

export function RichBlockCard({ block }: { block: RichBlock }) {
    switch (block.type) {
        case 'metric':
            return <MetricBlock block={block} />
        case 'metrics':
            return <MetricsBlock block={block} />
        case 'progress':
            return <ProgressBlock block={block} />
        case 'timeline':
            return <TimelineBlock block={block} />
        case 'ranking':
            return <RankingBlock block={block} />
        case 'table':
            return <TableBlock block={block} />
        case 'callout':
            return <CalloutBlock block={block} />
        case 'actions':
            return <ActionsBlock block={block} />
        case 'choice':
            return <ChoiceBlock block={block} />
        case 'confirm':
            return <ConfirmBlock block={block} />
        case 'citations':
            return <CitationsBlock block={block} />
        case 'qr':
            return <QrBlock block={block} />
        case 'link':
            return <LinkBlock block={block} />
        case 'file':
            return <FileBlock block={block} />
        case 'source':
            return <SourceBlock block={block} />
        case 'footnotes':
            return <FootnotesBlock block={block} />
        case 'gallery':
            return <GalleryBlock block={block} />
        case 'tags':
            return <TagsBlock block={block} />
        case 'details':
            return <DetailsBlock block={block} />
        case 'comparison':
            return <ComparisonBlock block={block} />
        case 'chart':
            return <ChartBlock block={block} />
        case 'artifact':
            return <ArtifactBlock block={block} />
    }
}
