import { useMemo, useState, type ReactNode } from 'react'
import {
    openUiViewsFor,
    renderOpenUi,
    type OpenUiNode,
    type OpenUiRow,
    type OpenUiTone,
    type OpenUiViewId,
} from '@hapi/protocol/openui'
import { useOptionalHappyChatContext } from '@/components/AssistantChat/context'
import { Button } from '@/components/ui/button'
import { cn } from '@/lib/utils'

/**
 * openui card renderer for the web client.
 *
 * One surface per card: `Panel` owns the frame, the title and the action row,
 * and every data component renders bare inside it. The agent declares the data
 * and the intent; the shape comes from the data, and the reader can switch it
 * from the header without another model turn.
 */

const TONE_TEXT: Record<OpenUiTone, string> = {
    neutral: 'text-[var(--app-fg)]',
    positive: 'text-[var(--app-badge-success-text)]',
    success: 'text-[var(--app-badge-success-text)]',
    negative: 'text-[var(--app-badge-error-text)]',
    danger: 'text-[var(--app-badge-error-text)]',
    warning: 'text-[var(--app-badge-warning-text)]',
    info: 'text-[var(--app-link)]',
}

const TONE_BORDER: Record<OpenUiTone, string> = {
    neutral: 'border-l-[color:var(--app-hint)]',
    positive: 'border-l-[color:var(--app-badge-success-text)]',
    success: 'border-l-[color:var(--app-badge-success-text)]',
    negative: 'border-l-[color:var(--app-badge-error-text)]',
    danger: 'border-l-[color:var(--app-badge-error-text)]',
    warning: 'border-l-[color:var(--app-badge-warning-text)]',
    info: 'border-l-[color:var(--app-link)]',
}

const SERIES_COLORS = [
    'var(--app-chart-primary)',
    'var(--app-link)',
    'var(--app-badge-warning-text)',
    'var(--app-hint)',
]

const VIEW_LABELS: Record<OpenUiViewId, string> = {
    auto: '自动',
    table: '表格',
    compact: '紧凑',
    groupedBar: '分组柱',
    bar: '柱状',
    delta: '差值',
    bars: '排行条',
    line: '折线',
    area: '面积',
    donut: '环图',
    stackedBar: '堆叠条',
    inline: '指标带',
    cards: '小卡片',
    timeline: '时间线',
    steps: '步骤条',
    ring: '进度环',
}

/** Numbers as written ("41M", "6.5", "12%"); the suffix sets the magnitude. */
function parseNumber(raw: string | undefined): number {
    if (!raw) return 0
    const match = raw.replace(/,/g, '').match(/[-+]?[0-9]*\.?[0-9]+/)
    if (!match) return 0
    const value = Number(match[0])
    if (!Number.isFinite(value)) return 0
    const suffix = raw.toLowerCase()
    if (suffix.includes('m') && !suffix.includes('ms')) return value * 1_000_000
    if (suffix.includes('k')) return value * 1_000
    return value
}

function hasNumber(raw: string | undefined): boolean {
    return Boolean(raw && /[0-9]/.test(raw))
}

function numberOrNull(raw: string | undefined): number | null {
    return hasNumber(raw) ? parseNumber(raw) : null
}

function formatDelta(delta: number, base: number): string {
    if (Math.abs(base) > 1e-9) {
        const pct = (delta / Math.abs(base)) * 100
        return `${pct > 0 ? '+' : ''}${Math.round(pct)}%`
    }
    const sign = delta > 0 ? '+' : ''
    if (Math.abs(delta) >= 10_000) return `${sign}${Math.round(delta / 10_000)}万`
    return `${sign}${Number.isInteger(delta) ? delta : delta.toFixed(1)}`
}

/** Client-side default shape, mirroring the Android rules. */
function defaultView(node: OpenUiNode): OpenUiViewId {
    switch (node.kind) {
        case 'compare':
            return node.metrics.length <= 4 && node.objects.length <= 3 ? 'table' : 'groupedBar'
        case 'trend':
            return node.data.length <= 12 ? 'line' : 'bar'
        case 'rank':
            return 'bars'
        case 'breakdown':
            return node.items.length <= 6 ? 'donut' : 'stackedBar'
        case 'kpi':
            return 'inline'
        case 'table':
            return 'table'
        case 'timeline':
            return 'timeline'
        case 'progress':
            return node.items.length === 0 ? 'ring' : 'steps'
        default:
            return 'auto'
    }
}

function declaredView(node: OpenUiNode): OpenUiViewId {
    return 'view' in node ? node.view : 'auto'
}

interface Switchable {
    key: string
    label: string
    views: readonly OpenUiViewId[]
}

interface RenderContext {
    viewFor: (key: string, node: OpenUiNode) => OpenUiViewId
    onSend: ((message: string) => void) | null
    onPickView: (key: string, view: OpenUiViewId) => void
    disabled: boolean
    switchables: Switchable[]
}

const SWITCHABLE_KINDS: Record<string, string> = {
    compare: '对比',
    trend: '趋势',
    rank: '排名',
    breakdown: '构成',
    kpi: '指标',
    table: '表格',
    timeline: '时间线',
    progress: '进度',
}

/** Every data node under `node`, keyed the same way the renderer walks it (root is "0"). */
function collectSwitchables(node: OpenUiNode, base: string): Switchable[] {
    const found: Switchable[] = []
    const views = openUiViewsFor(node.kind)
    if (views.length > 0) {
        const title = 'title' in node && typeof node.title === 'string' ? node.title : null
        found.push({
            key: base,
            label: title ?? SWITCHABLE_KINDS[node.kind] ?? base,
            views,
        })
    }
    if (node.kind === 'panel' || node.kind === 'section' || node.kind === 'row') {
        node.children.forEach((child, index) => found.push(...collectSwitchables(child, `${base}.${index}`)))
    }
    return found
}

function NodeView({ node, path, ctx }: { node: OpenUiNode; path: string; ctx: RenderContext }) {
    switch (node.kind) {
        case 'panel': {
            const depth = path.split('.').length
            const own = ctx.switchables.filter(
                (item) => item.key.startsWith(`${path}.`) && item.key.split('.').length === depth + 1,
            )
            return (
                <section
                    data-hapi-openui="panel"
                    className="my-3 min-w-0 rounded-xl border border-[var(--app-border)] bg-[var(--app-subtle-bg)] px-4 py-3"
                >
                    <header className="flex items-center gap-3">
                        <h3 className="min-w-0 flex-1 truncate text-sm font-semibold text-[var(--app-fg)]">
                            {node.title ?? ''}
                        </h3>
                        {own.length > 0 ? (
                            <div className="flex shrink-0 flex-wrap items-center gap-1">
                                {own.map((item) => {
                                    const active = ctx.viewFor(item.key, findNode(node, path, item.key) ?? node)
                                    return (
                                        <select
                                            key={item.key}
                                            aria-label={`${item.label} 版式`}
                                            value={active}
                                            onChange={(event) => ctx.onPickView(item.key, event.target.value as OpenUiViewId)}
                                            className="rounded-md border border-[var(--app-border)] bg-transparent px-2 py-1 text-xs text-[var(--app-fg)]"
                                        >
                                            {item.views.map((view) => (
                                                <option key={view} value={view}>
                                                    {item.label} · {VIEW_LABELS[view]}
                                                </option>
                                            ))}
                                        </select>
                                    )
                                })}
                            </div>
                        ) : null}
                    </header>
                    <div className="mt-3 flex flex-col gap-4">
                        {node.children.map((child, index) => (
                            <NodeView key={index} node={child} path={`${path}.${index}`} ctx={ctx} />
                        ))}
                    </div>
                </section>
            )
        }

        case 'section':
            return (
                <div className="flex flex-col gap-2 border-t border-[var(--app-border)] pt-3">
                    {node.title ? (
                        <h4 className="text-xs font-medium text-[var(--app-hint)]">{node.title}</h4>
                    ) : null}
                    {node.children.map((child, index) => (
                        <NodeView key={index} node={child} path={`${path}.${index}`} ctx={ctx} />
                    ))}
                </div>
            )

        case 'row':
            return (
                <div className="flex flex-wrap items-center gap-2">
                    {node.children.map((child, index) => (
                        <NodeView
                            key={index}
                            // 一排按钮只留最右一个是主操作，和安卓端、底部卡面一致。
                            node={
                                child.kind === 'button' &&
                                index < node.children.length - 1 &&
                                child.style !== 'secondary'
                                    ? { ...child, style: 'secondary' }
                                    : child
                            }
                            path={`${path}.${index}`}
                            ctx={ctx}
                        />
                    ))}
                </div>
            )

        case 'text':
            return (
                <p
                    className={cn(
                        'whitespace-pre-wrap break-words',
                        node.style === 'lead'
                            ? 'text-base font-semibold leading-7'
                            : node.style === 'label'
                              ? 'text-xs leading-5'
                              : node.style === 'mono'
                                ? 'font-mono text-xs leading-6'
                                : 'text-sm leading-7',
                        node.tone ? TONE_TEXT[node.tone] : node.style === 'label' ? 'text-[var(--app-hint)]' : 'text-[var(--app-fg)]',
                    )}
                >
                    {node.text}
                </p>
            )

        case 'badge':
            return (
                <span
                    className={cn(
                        'inline-flex w-fit items-center rounded-full bg-[var(--app-subtle-bg)] px-2 py-0.5 text-xs',
                        node.tone ? TONE_TEXT[node.tone] : 'text-[var(--app-hint)]',
                    )}
                >
                    {node.text}
                </span>
            )

        case 'note':
            return (
                <aside
                    role="note"
                    className={cn(
                        'min-w-0 rounded-r-lg border-l-[3px] bg-[var(--app-subtle-bg)] px-3 py-2',
                        TONE_BORDER[node.tone ?? 'info'],
                    )}
                >
                    {node.title ? (
                        <div className={cn('text-sm font-semibold', TONE_TEXT[node.tone ?? 'info'])}>{node.title}</div>
                    ) : null}
                    <p className="whitespace-pre-wrap break-words text-sm leading-7 text-[var(--app-fg)]">{node.body}</p>
                </aside>
            )

        case 'button': {
            const action = node.action
            const runnable =
                action !== undefined &&
                !ctx.disabled &&
                (action.kind === 'send' ? Boolean(ctx.onSend) : action.kind === 'open')
            return (
                <Button
                    type="button"
                    size="sm"
                    variant={node.style === 'secondary' ? 'outline' : 'default'}
                    disabled={!runnable}
                    onClick={() => {
                        if (!action) return
                        if (action.kind === 'send') ctx.onSend?.(action.message)
                        if (action.kind === 'open') window.open(action.url, '_blank', 'noopener')
                    }}
                >
                    {node.label}
                </Button>
            )
        }

        case 'compare': {
            const view = ctx.viewFor(path, node)
            return (
                <DataSection title={node.title}>
                    {view === 'groupedBar' ? (
                        <CompareBars node={node} />
                    ) : view === 'delta' ? (
                        <CompareDelta node={node} />
                    ) : (
                        <CompareTable node={node} />
                    )}
                </DataSection>
            )
        }

        case 'trend': {
            const view = ctx.viewFor(path, node)
            return (
                <DataSection title={node.title}>
                    <TrendChart node={node} view={view} />
                </DataSection>
            )
        }

        case 'rank': {
            const view = ctx.viewFor(path, node)
            return (
                <DataSection title={node.title}>
                    {view === 'table' ? <RowTable rows={node.items} unit={node.unit} /> : <RankBars items={node.items} unit={node.unit} />}
                </DataSection>
            )
        }

        case 'breakdown': {
            const view = ctx.viewFor(path, node)
            return (
                <DataSection title={node.title}>
                    {view === 'table' ? (
                        <RowTable rows={node.items} unit={node.unit} />
                    ) : view === 'stackedBar' ? (
                        <StackedBar items={node.items} unit={node.unit} />
                    ) : (
                        <Donut items={node.items} unit={node.unit} />
                    )}
                </DataSection>
            )
        }

        case 'kpi':
            return (
                <DataSection title={node.title}>
                    <div className="grid grid-cols-2 gap-3">
                        {node.items.map((item, index) => (
                            <div key={index} className="min-w-0">
                                <div className="truncate text-xs text-[var(--app-hint)]">{item.label}</div>
                                <div className="truncate text-base font-semibold text-[var(--app-fg)]">
                                    {item.values[0] ?? ''}
                                </div>
                                {item.values[1] ? (
                                    <div className="truncate text-xs text-[var(--app-hint)]">{item.values[1]}</div>
                                ) : null}
                            </div>
                        ))}
                    </div>
                </DataSection>
            )

        case 'table':
            return (
                <DataSection title={node.title}>
                    <div className="min-w-0 overflow-x-auto">
                        <table className="w-full border-collapse text-sm">
                            <thead>
                                <tr>
                                    {node.columns.map((column, index) => (
                                        <th
                                            key={index}
                                            scope="col"
                                            className="border-b border-[var(--app-border)] py-1.5 pr-3 text-left text-xs font-medium text-[var(--app-hint)]"
                                        >
                                            {column}
                                        </th>
                                    ))}
                                </tr>
                            </thead>
                            <tbody>
                                {node.rows.map((row, rowIndex) => (
                                    <tr key={rowIndex}>
                                        {row.map((cell, cellIndex) => (
                                            <td
                                                key={cellIndex}
                                                className="border-b border-[var(--app-border)] py-1.5 pr-3 text-[var(--app-fg)]"
                                            >
                                                {cell}
                                            </td>
                                        ))}
                                    </tr>
                                ))}
                            </tbody>
                        </table>
                    </div>
                </DataSection>
            )

        case 'timeline':
            return (
                <DataSection title={node.title}>
                    <ol className="m-0 flex list-none flex-col gap-2 p-0">
                        {node.items.map((item, index) => (
                            <li key={index} className="flex gap-3">
                                <span className="w-14 shrink-0 text-xs text-[var(--app-hint)]">{item.label}</span>
                                <span className="text-sm text-[var(--app-fg)]">{item.values[0] ?? ''}</span>
                            </li>
                        ))}
                    </ol>
                </DataSection>
            )

        case 'progress': {
            const view = ctx.viewFor(path, node)
            if (view === 'ring' || node.items.length === 0) {
                const value = Math.max(0, Math.min(100, node.value ?? 0))
                return (
                    <DataSection title={node.title}>
                        <svg viewBox="0 0 120 120" role="img" aria-label={`进度 ${value}%`} className="h-28 w-28">
                            <circle cx="60" cy="60" r="50" fill="none" stroke="var(--app-border)" strokeWidth="12" />
                            <circle
                                cx="60"
                                cy="60"
                                r="50"
                                fill="none"
                                stroke="var(--app-chart-primary)"
                                strokeWidth="12"
                                strokeLinecap="round"
                                strokeDasharray={`${(2 * Math.PI * 50 * value) / 100} ${2 * Math.PI * 50}`}
                                transform="rotate(-90 60 60)"
                            />
                            <text x="60" y="66" textAnchor="middle" fill="var(--app-fg)" fontSize="20" fontWeight={700}>
                                {value}%
                            </text>
                        </svg>
                    </DataSection>
                )
            }
            return (
                <DataSection title={node.title}>
                    <ol className="m-0 flex list-none flex-col gap-1.5 p-0">
                        {node.items.map((item, index) => (
                            <li key={index} className="flex items-center gap-2 text-sm">
                                <span aria-hidden="true" className="text-[var(--app-hint)]">
                                    {item.values[0] === 'done' ? '✓' : item.values[0] === 'active' ? '◐' : item.values[0] === 'error' ? '!' : '○'}
                                </span>
                                <span className="text-[var(--app-fg)]">{item.label}</span>
                            </li>
                        ))}
                    </ol>
                </DataSection>
            )
        }

        case 'unsupported':
            return (
                <p className="text-xs text-[var(--app-hint)]">
                    {node.name} 暂不支持渲染
                </p>
            )
    }
}

function findNode(root: OpenUiNode, rootPath: string, key: string): OpenUiNode | null {
    const parts = key.split('.')
    if (parts[0] !== rootPath) return null
    let node: OpenUiNode = root
    for (const part of parts.slice(1)) {
        if (node.kind !== 'panel' && node.kind !== 'section' && node.kind !== 'row') return null
        const next = node.children[Number(part)]
        if (!next) return null
        node = next
    }
    return node
}

function DataSection({ title, children }: { title?: string; children: ReactNode }) {
    return (
        <div className="flex min-w-0 flex-col gap-1.5">
            {title ? <div className="text-xs font-medium text-[var(--app-hint)]">{title}</div> : null}
            {children}
        </div>
    )
}

function CompareTable({ node }: { node: Extract<OpenUiNode, { kind: 'compare' }> }) {
    return (
        <div className="min-w-0 overflow-x-auto">
            <table className="w-full border-collapse text-sm">
                <thead>
                    <tr>
                        <th scope="col" className="border-b border-[var(--app-border)] py-1.5 text-left text-xs font-medium text-[var(--app-hint)]" />
                        {node.objects.map((name, index) => (
                            <th
                                key={index}
                                scope="col"
                                className="border-b border-[var(--app-border)] py-1.5 pl-3 text-right text-xs font-medium text-[var(--app-hint)]"
                            >
                                {name}
                            </th>
                        ))}
                    </tr>
                </thead>
                <tbody>
                    {node.metrics.map((metric, index) => (
                        <tr key={index}>
                            <th scope="row" className="border-b border-[var(--app-border)] py-1.5 text-left text-sm font-normal text-[var(--app-hint)]">
                                {metric.label}
                            </th>
                            {node.objects.map((_, column) => (
                                <td
                                    key={column}
                                    className="border-b border-[var(--app-border)] py-1.5 pl-3 text-right text-[var(--app-fg)]"
                                >
                                    {metric.values[column] ?? ''}
                                </td>
                            ))}
                        </tr>
                    ))}
                </tbody>
            </table>
        </div>
    )
}

/** Grouped bars normalise per row: metrics rarely share a unit, so one axis would hide the small ones. */
function CompareBars({ node }: { node: Extract<OpenUiNode, { kind: 'compare' }> }) {
    return (
        <div className="flex min-w-0 flex-col gap-3">
            {node.metrics.map((metric, metricIndex) => {
                const numbers = metric.values.map(numberOrNull)
                const max = Math.max(0, ...numbers.filter((value): value is number => value !== null))
                return (
                    <div key={metricIndex} className="flex min-w-0 flex-col gap-1">
                        <div className="text-xs text-[var(--app-hint)]">{metric.label}</div>
                        {node.objects.map((name, index) => {
                            const value = numbers[index] ?? null
                            const fraction = max > 0 && value !== null ? Math.max(0.02, Math.min(1, value / max)) : 0
                            return (
                                <div key={index} className="flex min-w-0 items-center gap-2">
                                    <span
                                        aria-hidden="true"
                                        className="h-2 w-2 shrink-0 rounded-full"
                                        style={{ background: SERIES_COLORS[index % SERIES_COLORS.length] }}
                                    />
                                    <span className="w-16 shrink-0 truncate text-xs text-[var(--app-hint)]">{name}</span>
                                    <span className="h-2 min-w-0 flex-1 overflow-hidden rounded-full bg-[var(--app-border)]">
                                        <span
                                            className="block h-full rounded-full"
                                            style={{
                                                width: `${fraction * 100}%`,
                                                background: SERIES_COLORS[index % SERIES_COLORS.length],
                                            }}
                                        />
                                    </span>
                                    <span className="w-14 shrink-0 text-right text-xs font-medium text-[var(--app-fg)]">
                                        {metric.values[index] ?? ''}
                                    </span>
                                </div>
                            )
                        })}
                    </div>
                )
            })}
        </div>
    )
}

function CompareDelta({ node }: { node: Extract<OpenUiNode, { kind: 'compare' }> }) {
    return (
        <div className="flex flex-col">
            {node.metrics.map((metric, index) => {
                const first = numberOrNull(metric.values[0])
                const second = numberOrNull(metric.values[1])
                const delta = first !== null && second !== null ? second - first : null
                return (
                    <div key={index} className="flex items-baseline gap-3 border-b border-[var(--app-border)] py-1.5 last:border-b-0">
                        <span className="min-w-0 flex-1 truncate text-sm text-[var(--app-fg)]">{metric.label}</span>
                        <span className="text-xs text-[var(--app-hint)]">{metric.values.join(' / ')}</span>
                        {delta !== null && first !== null ? (
                            <span className="w-12 text-right text-xs font-medium text-[var(--app-hint)]">
                                {formatDelta(delta, first)}
                            </span>
                        ) : null}
                    </div>
                )
            })}
        </div>
    )
}

function TrendChart({ node, view }: { node: Extract<OpenUiNode, { kind: 'trend' }>; view: OpenUiViewId }) {
    const [selected, setSelected] = useState<number | null>(null)
    const width = 340
    const height = 140
    const padX = 34
    const padY = 12
    const plotWidth = width - padX - 8
    const plotHeight = height - padY * 2
    const values = node.data.flatMap((point) => point.values.map(numberOrNull)).filter((value): value is number => value !== null)
    const maxValue = Math.max(1, ...values)
    const minValue = Math.min(0, ...values)
    const span = maxValue - minValue || 1
    const yFor = (value: number) => padY + ((maxValue - value) / span) * plotHeight
    const step = node.data.length > 1 ? plotWidth / (node.data.length - 1) : 0
    const xFor = (index: number) => padX + step * index
    const bandWidth = plotWidth / Math.max(1, node.data.length)
    const ticks = [maxValue, maxValue - span / 2, maxValue - span]
    const description = [
        node.title,
        ...node.data.map((point) => `${point.label} ${point.values.join('/')}`),
    ]
        .filter(Boolean)
        .join('；')

    return (
        <figure className="m-0 min-w-0">
            <svg viewBox={`0 0 ${width} ${height}`} role="img" aria-label={description} className="block w-full">
                {ticks.map((tick, index) => {
                    const y = yFor(tick)
                    return (
                        <g key={index}>
                            <line x1={padX} x2={width - 8} y1={y} y2={y} stroke="var(--app-border)" strokeWidth={1} />
                            <text x={0} y={y + 3} fill="var(--app-hint)" fontSize={9}>
                                {Math.abs(tick) >= 10_000 ? `${Math.round(tick / 10_000)}万` : Number.isInteger(tick) ? tick : tick.toFixed(1)}
                            </text>
                        </g>
                    )
                })}
                {node.series.map((series, seriesIndex) => {
                    const color = SERIES_COLORS[seriesIndex % SERIES_COLORS.length]
                    const points = node.data.map((point, index) => ({
                        x: xFor(index),
                        y: yFor(numberOrNull(point.values[seriesIndex]) ?? 0),
                    }))
                    if (view === 'bar') {
                        const barWidth = Math.max(2, (bandWidth * 0.68) / node.series.length)
                        return (
                            <g key={series}>
                                {node.data.map((point, index) => {
                                    const value = numberOrNull(point.values[seriesIndex])
                                    if (value === null) return null
                                    const y = yFor(value)
                                    return (
                                        <rect
                                            key={index}
                                            x={padX + bandWidth * index + bandWidth * 0.16 + seriesIndex * barWidth}
                                            y={Math.min(y, yFor(0))}
                                            width={barWidth * 0.82}
                                            height={Math.max(1, Math.abs(yFor(0) - y))}
                                            fill={color}
                                        />
                                    )
                                })}
                            </g>
                        )
                    }
                    const path = points.map((point, index) => `${index === 0 ? 'M' : 'L'}${point.x},${point.y}`).join(' ')
                    return (
                        <g key={series}>
                            {view === 'area' ? (
                                <path
                                    d={`${path} L${points.at(-1)?.x ?? padX},${yFor(0)} L${points[0]?.x ?? padX},${yFor(0)} Z`}
                                    fill={color}
                                    fillOpacity={0.16}
                                />
                            ) : null}
                            <path d={path} fill="none" stroke={color} strokeWidth={2} strokeLinecap="round" />
                            {points.map((point, index) => (
                                <circle key={index} cx={point.x} cy={point.y} r={2.5} fill={color} />
                            ))}
                        </g>
                    )
                })}
                {/* 点选读数：一条竖线标出选中的那一天。 */}
                {selected !== null && node.data[selected] ? (
                    <line
                        x1={view === 'bar' ? padX + bandWidth * (selected + 0.5) : xFor(selected)}
                        x2={view === 'bar' ? padX + bandWidth * (selected + 0.5) : xFor(selected)}
                        y1={padY}
                        y2={padY + plotHeight}
                        stroke="var(--app-chart-primary)"
                        strokeOpacity={0.45}
                        strokeWidth={1.5}
                    />
                ) : null}
                {node.data.map((point, index) => {
                    const label = `${point.label} ${node.series
                        .map((series, seriesIndex) => `${series} ${point.values[seriesIndex] ?? ''}`)
                        .join('，')}`
                    return (
                        <rect
                            key={`hit-${index}`}
                            x={padX + bandWidth * index}
                            y={0}
                            width={bandWidth}
                            height={height}
                            fill="transparent"
                            role="button"
                            tabIndex={0}
                            aria-label={label}
                            aria-pressed={selected === index}
                            className="cursor-pointer"
                            onClick={() => setSelected(selected === index ? null : index)}
                            onKeyDown={(event) => {
                                if (event.key !== 'Enter' && event.key !== ' ') return
                                event.preventDefault()
                                setSelected(selected === index ? null : index)
                            }}
                        />
                    )
                })}
            </svg>
            {selected !== null && node.data[selected] ? (
                <div aria-live="polite" className="mt-1 text-[11px] text-[var(--app-fg)]">
                    {node.data[selected]!.label}
                    {node.series.map((series, seriesIndex) => {
                        const value = node.data[selected!]!.values[seriesIndex]
                        if (value === undefined) return null
                        return ` · ${node.series.length > 1 ? `${series} ` : ''}${value}${node.unit ?? ''}`
                    })}
                </div>
            ) : null}
            <div className="mt-1 flex justify-between text-[10px] text-[var(--app-hint)]">
                <span>{node.data[0]?.label ?? ''}</span>
                <span>{node.data.at(-1)?.label ?? ''}</span>
            </div>
            <div className="mt-1 flex flex-wrap gap-3">
                {node.series.map((series, index) => (
                    <span key={series} className="flex items-center gap-1.5 text-[10px] text-[var(--app-hint)]">
                        <span
                            aria-hidden="true"
                            className="h-2 w-2 rounded-full"
                            style={{ background: SERIES_COLORS[index % SERIES_COLORS.length] }}
                        />
                        {series}
                        {node.unit ?? ''}
                    </span>
                ))}
            </div>
        </figure>
    )
}

function RankBars({ items, unit }: { items: OpenUiRow[]; unit?: string }) {
    const max = Math.max(1, ...items.map((item) => numberOrNull(item.values[0]) ?? 0))
    return (
        <div className="flex flex-col gap-2">
            {items.map((item, index) => {
                const value = numberOrNull(item.values[0]) ?? 0
                return (
                    <div key={index} className="flex flex-col gap-1">
                        <div className="flex items-baseline gap-2">
                            <span className="min-w-0 flex-1 truncate text-sm text-[var(--app-fg)]">{item.label}</span>
                            <span className="text-xs font-medium text-[var(--app-fg)]">
                                {item.values[0] ?? ''}
                                {unit ?? ''}
                            </span>
                        </div>
                        <span className="h-1.5 overflow-hidden rounded-full bg-[var(--app-border)]">
                            <span
                                className="block h-full rounded-full bg-[var(--app-chart-primary)]"
                                style={{ width: `${Math.max(2, (value / max) * 100)}%` }}
                            />
                        </span>
                    </div>
                )
            })}
        </div>
    )
}

function StackedBar({ items, unit }: { items: OpenUiRow[]; unit?: string }) {
    const values = items.map((item) => Math.max(0, numberOrNull(item.values[0]) ?? 0))
    const total = values.reduce((sum, value) => sum + value, 0) || 1
    return (
        <div className="flex flex-col gap-2">
            <div className="flex h-3 overflow-hidden rounded-full bg-[var(--app-border)]">
                {items.map((item, index) => (
                    <span
                        key={index}
                        title={`${item.label} ${item.values[0] ?? ''}${unit ?? ''}`}
                        style={{
                            width: `${(values[index]! / total) * 100}%`,
                            background: SERIES_COLORS[index % SERIES_COLORS.length],
                        }}
                    />
                ))}
            </div>
            <div className="flex flex-wrap gap-3">
                {items.map((item, index) => (
                    <span key={index} className="flex items-center gap-1.5 text-[11px] text-[var(--app-hint)]">
                        <span
                            aria-hidden="true"
                            className="h-2 w-2 rounded-full"
                            style={{ background: SERIES_COLORS[index % SERIES_COLORS.length] }}
                        />
                        {item.label} {item.values[0]}
                        {unit ?? ''}
                    </span>
                ))}
            </div>
        </div>
    )
}

function Donut({ items, unit }: { items: OpenUiRow[]; unit?: string }) {
    const values = items.map((item) => Math.max(0, numberOrNull(item.values[0]) ?? 0))
    const total = values.reduce((sum, value) => sum + value, 0) || 1
    const radius = 42
    const circumference = 2 * Math.PI * radius
    let offset = 0
    return (
        <div className="flex items-center gap-4">
            <svg viewBox="0 0 110 110" role="img" aria-label={items.map((item) => `${item.label} ${item.values[0]}`).join('，')} className="h-24 w-24 shrink-0">
                <circle cx="55" cy="55" r={radius} fill="none" stroke="var(--app-border)" strokeWidth="14" />
                {items.map((item, index) => {
                    const fraction = values[index]! / total
                    const dash = circumference * fraction
                    const element = (
                        <circle
                            key={index}
                            cx="55"
                            cy="55"
                            r={radius}
                            fill="none"
                            stroke={SERIES_COLORS[index % SERIES_COLORS.length]}
                            strokeWidth="14"
                            strokeDasharray={`${dash} ${circumference - dash}`}
                            strokeDashoffset={-offset}
                            transform="rotate(-90 55 55)"
                        />
                    )
                    offset += dash
                    return element
                })}
            </svg>
            <div className="flex min-w-0 flex-col gap-1">
                {items.map((item, index) => (
                    <span key={index} className="flex items-center gap-2 text-xs text-[var(--app-hint)]">
                        <span
                            aria-hidden="true"
                            className="h-2 w-2 shrink-0 rounded-full"
                            style={{ background: SERIES_COLORS[index % SERIES_COLORS.length] }}
                        />
                        <span className="min-w-0 truncate text-[var(--app-fg)]">{item.label}</span>
                        <span>
                            {item.values[0]}
                            {unit ?? ''}
                        </span>
                    </span>
                ))}
            </div>
        </div>
    )
}

function RowTable({ rows, unit }: { rows: OpenUiRow[]; unit?: string }) {
    return (
        <table className="w-full border-collapse text-sm">
            <tbody>
                {rows.map((row, index) => (
                    <tr key={index}>
                        <th scope="row" className="border-b border-[var(--app-border)] py-1.5 text-left text-sm font-normal text-[var(--app-hint)]">
                            {row.label}
                        </th>
                        <td className="border-b border-[var(--app-border)] py-1.5 text-right text-[var(--app-fg)]">
                            {(row.values[0] ?? '') + (unit ?? '')}
                        </td>
                    </tr>
                ))}
            </tbody>
        </table>
    )
}

/**
 * Renders one ```openui fence. Returns null when the program cannot be drawn,
 * so the caller can fall back to the ordinary code block.
 */
export function OpenUiCard({ source }: { source: string }) {
    const ctx = useOptionalHappyChatContext()
    const send = ctx?.onSendMessage ?? null
    const disabled = Boolean(ctx?.disabled)
    const [overrides, setOverrides] = useState<Record<string, OpenUiViewId>>({})
    const evaluation = useMemo(() => renderOpenUi(source), [source])
    const switchables = useMemo(
        () => (evaluation.root ? collectSwitchables(evaluation.root, '0') : []),
        [evaluation.root],
    )

    const renderCtx: RenderContext = {
        disabled,
        onSend: send ?? null,
        switchables,
        viewFor: (key, node) => overrides[key] ?? (declaredView(node) !== 'auto' ? declaredView(node) : defaultView(node)),
        onPickView: (key, view) => setOverrides((previous) => ({ ...previous, [key]: view })),
    }

    if (!evaluation.root) return null
    return <NodeView node={evaluation.root} path="0" ctx={renderCtx} />
}
