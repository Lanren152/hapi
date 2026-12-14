import { useMemo, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useNavigate } from '@tanstack/react-router'
import { Button } from '@/components/ui/button'
import { ScheduleFormDialog } from '@/components/schedules/ScheduleFormDialog'
import { useAppContext } from '@/lib/app-context'
import { useAppGoBack } from '@/hooks/useAppGoBack'
import { useTranslation } from '@/lib/use-translation'
import { useToast } from '@/lib/toast-context'
import { queryKeys } from '@/lib/query-keys'
import {
    formatScheduleMoment,
    formatScheduleRelative,
    isBackgroundService,
    scheduleDisplayTitle,
    scheduleNeedsAttention,
    scheduleRowState,
    scheduleRunModeKey,
    scheduleTimingSummary,
    type ScheduleRowState
} from '@/lib/scheduleDisplay'
import type { ScheduleRecord } from '@/types/schedule'

function BackIcon() {
    return (
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" className="h-5 w-5" aria-hidden="true">
            <path d="m15 18-6-6 6-6" />
        </svg>
    )
}

const STATE_STYLES: Record<ScheduleRowState, string> = {
    active: 'bg-emerald-500/10 text-emerald-600 dark:text-emerald-400',
    disabled: 'bg-[var(--app-subtle-bg)] text-[var(--app-hint)]',
    running: 'bg-sky-500/10 text-sky-600 dark:text-sky-400',
    failed: 'bg-red-500/10 text-red-600 dark:text-red-400',
    ignored: 'bg-[var(--app-subtle-bg)] text-[var(--app-hint)]'
}

function ScheduleBadge(props: { children: string; className?: string }) {
    return (
        <span className={`inline-flex shrink-0 items-center rounded-full px-2 py-0.5 text-[11px] font-medium ${props.className ?? 'bg-[var(--app-subtle-bg)] text-[var(--app-hint)]'}`}>
            {props.children}
        </span>
    )
}

export default function SchedulesPage() {
    const { api } = useAppContext()
    const { t, locale } = useTranslation()
    const navigate = useNavigate()
    const goBack = useAppGoBack()
    const queryClient = useQueryClient()
    const { addToast } = useToast()
    const [search, setSearch] = useState('')
    const [showBackground, setShowBackground] = useState(false)
    const [createOpen, setCreateOpen] = useState(false)
    const [pendingIds, setPendingIds] = useState<Set<string>>(new Set())

    const query = useQuery({
        queryKey: queryKeys.schedules,
        queryFn: async () => {
            if (!api) throw new Error('API unavailable')
            return await api.getSchedules()
        },
        enabled: Boolean(api),
        refetchInterval: 30_000,
        refetchOnWindowFocus: true
    })

    const notifyError = (title: string, error: unknown) => {
        addToast({
            title,
            body: error instanceof Error ? error.message : t('dialog.error.default'),
            sessionId: '',
            url: ''
        })
    }

    const runMutation = useMutation({
        mutationFn: async (schedule: ScheduleRecord) => {
            if (!api) throw new Error('API unavailable')
            if (schedule.source === 'windows') {
                await api.createScheduleCommand(schedule.id, 'run')
                return 'submitted' as const
            }
            await api.runScheduleNow(schedule.id)
            return 'started' as const
        },
        onMutate: (schedule) => {
            setPendingIds((current) => new Set(current).add(schedule.id))
        },
        onSuccess: (outcome) => {
            void queryClient.invalidateQueries({ queryKey: queryKeys.schedules })
            void queryClient.invalidateQueries({ queryKey: ['schedule-runs'] })
            addToast({
                title: t(outcome === 'submitted' ? 'schedules.toast.runSubmitted' : 'schedules.toast.runStarted'),
                body: '',
                sessionId: '',
                url: ''
            })
        },
        onError: (error) => notifyError(t('schedules.toast.actionFailed'), error),
        onSettled: (_data, _error, schedule) => {
            setPendingIds((current) => {
                const next = new Set(current)
                next.delete(schedule.id)
                return next
            })
        }
    })

    const toggleMutation = useMutation({
        mutationFn: async (schedule: ScheduleRecord) => {
            if (!api) throw new Error('API unavailable')
            if (schedule.source === 'windows') {
                await api.createScheduleCommand(schedule.id, schedule.enabled ? 'disable' : 'enable')
                return 'submitted' as const
            }
            await api.updateSchedule(schedule.id, { enabled: !schedule.enabled })
            return 'done' as const
        },
        onMutate: (schedule) => {
            setPendingIds((current) => new Set(current).add(schedule.id))
        },
        onSuccess: (outcome, schedule) => {
            void queryClient.invalidateQueries({ queryKey: queryKeys.schedules })
            addToast({
                title: t(outcome === 'submitted'
                    ? 'schedules.toast.toggleSubmitted'
                    : schedule.enabled ? 'schedules.toast.disabled' : 'schedules.toast.enabled'),
                body: '',
                sessionId: '',
                url: ''
            })
        },
        onError: (error) => notifyError(t('schedules.toast.actionFailed'), error),
        onSettled: (_data, _error, schedule) => {
            setPendingIds((current) => {
                const next = new Set(current)
                next.delete(schedule.id)
                return next
            })
        }
    })

    const serverNow = query.data?.serverNow ?? Date.now()
    const schedules = query.data?.schedules ?? []

    const visible = useMemo(() => {
        const needle = search.trim().toLowerCase()
        return schedules.filter((schedule) => {
            if (!showBackground && isBackgroundService(schedule)) return false
            if (!needle) return true
            return [
                schedule.alias ?? '',
                schedule.title,
                schedule.description ?? '',
                schedule.note ?? '',
                schedule.prompt ?? ''
            ].join('\n').toLowerCase().includes(needle)
        })
    }, [schedules, search, showBackground])

    const groups = useMemo(() => {
        const attention: ScheduleRecord[] = []
        const active: ScheduleRecord[] = []
        const paused: ScheduleRecord[] = []
        const ignored: ScheduleRecord[] = []
        for (const schedule of visible) {
            if (schedule.ignored) ignored.push(schedule)
            else if (!schedule.enabled) paused.push(schedule)
            else if (scheduleNeedsAttention(schedule, serverNow)) attention.push(schedule)
            else active.push(schedule)
        }
        const byNext = (a: ScheduleRecord, b: ScheduleRecord) => (a.nextAt ?? Number.MAX_SAFE_INTEGER) - (b.nextAt ?? Number.MAX_SAFE_INTEGER)
        const byTitle = (a: ScheduleRecord, b: ScheduleRecord) => scheduleDisplayTitle(a).localeCompare(scheduleDisplayTitle(b), locale)
        attention.sort(byNext)
        active.sort(byNext)
        paused.sort(byTitle)
        ignored.sort(byTitle)
        return [
            { key: 'attention', title: t('schedules.group.attention'), items: attention },
            { key: 'active', title: t('schedules.group.active'), items: active },
            { key: 'paused', title: t('schedules.group.paused'), items: paused },
            { key: 'ignored', title: t('schedules.group.ignored'), items: ignored }
        ].filter((group) => group.items.length > 0)
    }, [visible, serverNow, t, locale])

    const canRun = (schedule: ScheduleRecord) => {
        if (schedule.ignored) return false
        if (schedule.source === 'windows') return schedule.runAllowed !== false
        return schedule.runMode !== 'mirror'
    }

    return (
        <div className="flex h-full min-h-0 flex-col bg-[var(--app-bg)]">
            <header className="shrink-0 border-b border-[var(--app-border)] bg-[var(--app-bg)] pt-[env(safe-area-inset-top)]">
                <div className="mx-auto flex w-full max-w-content items-center gap-2 p-3">
                    <button
                        type="button"
                        onClick={goBack}
                        aria-label={t('common.back')}
                        className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full text-[var(--app-hint)] transition-colors hover:bg-[var(--app-subtle-bg)] hover:text-[var(--app-fg)]"
                    >
                        <BackIcon />
                    </button>
                    <div className="min-w-0 flex-1">
                        <h1 className="truncate text-lg font-semibold text-[var(--app-fg)]">{t('schedules.title')}</h1>
                        <p className="truncate text-xs text-[var(--app-hint)]">{t('schedules.description')}</p>
                    </div>
                    <Button type="button" size="sm" onClick={() => setCreateOpen(true)}>
                        {t('schedules.new')}
                    </Button>
                </div>
            </header>

            <div className="app-scroll-y min-h-0 flex-1">
                <div className="mx-auto w-full max-w-content space-y-4 p-3 lg:p-6">
                    <div className="flex flex-wrap items-center gap-3">
                        <input
                            type="search"
                            value={search}
                            onChange={(event) => setSearch(event.target.value)}
                            placeholder={t('schedules.search.placeholder')}
                            aria-label={t('schedules.search.label')}
                            className="h-9 min-w-0 flex-1 rounded-lg border border-[var(--app-border)] bg-[var(--app-bg)] px-3 text-sm text-[var(--app-fg)] outline-none placeholder:text-[var(--app-hint)] focus:border-[var(--app-link)] focus:ring-1 focus:ring-[var(--app-link)]"
                        />
                        <label className="flex shrink-0 cursor-pointer items-center gap-2 text-sm text-[var(--app-fg)]">
                            <input
                                type="checkbox"
                                checked={showBackground}
                                onChange={(event) => setShowBackground(event.target.checked)}
                                className="h-4 w-4 accent-[var(--app-link)]"
                            />
                            {t('schedules.showBackground')}
                        </label>
                        <Button
                            type="button"
                            variant="outline"
                            size="sm"
                            onClick={() => void query.refetch()}
                            disabled={query.isFetching}
                        >
                            {t('schedules.refresh')}
                        </Button>
                    </div>

                    {query.isLoading ? (
                        <div className="py-10 text-center text-sm text-[var(--app-hint)]">{t('misc.loading')}</div>
                    ) : query.error ? (
                        <div role="alert" className="rounded-xl border border-red-500/40 bg-red-500/10 px-4 py-3 text-sm text-red-500">
                            {t('schedules.loadFailed')}: {query.error instanceof Error ? query.error.message : String(query.error)}
                        </div>
                    ) : groups.length === 0 ? (
                        <div className="rounded-xl border border-dashed border-[var(--app-border)] px-4 py-10 text-center text-sm text-[var(--app-hint)]">
                            {search.trim() ? t('schedules.empty.filtered') : t('schedules.empty')}
                        </div>
                    ) : (
                        groups.map((group) => (
                            <section key={group.key} aria-label={group.title}>
                                <h2 className="mb-2 text-sm font-semibold text-[var(--app-hint)]">
                                    {group.title} · {group.items.length}
                                </h2>
                                <div className="space-y-2">
                                    {group.items.map((schedule) => {
                                        const state = scheduleRowState(schedule)
                                        const pending = pendingIds.has(schedule.id)
                                        const title = scheduleDisplayTitle(schedule)
                                        const timing = scheduleTimingSummary(schedule, t)
                                        return (
                                            <article
                                                key={schedule.id}
                                                className="rounded-xl border border-[var(--app-border)] bg-[var(--app-bg)] p-3 shadow-sm"
                                            >
                                                <button
                                                    type="button"
                                                    onClick={() => navigate({ to: '/schedules/$scheduleId', params: { scheduleId: schedule.id } })}
                                                    className="block w-full min-w-0 text-left"
                                                >
                                                    <span className="flex flex-wrap items-center gap-1.5">
                                                        <span className="min-w-0 truncate text-sm font-semibold text-[var(--app-fg)]">{title}</span>
                                                        <ScheduleBadge className={STATE_STYLES[state]}>{t(`schedules.state.${state}`)}</ScheduleBadge>
                                                        <ScheduleBadge>{t(scheduleRunModeKey(schedule))}</ScheduleBadge>
                                                    </span>
                                                    <span className="mt-1 block truncate text-xs text-[var(--app-hint)]">
                                                        {timing}{schedule.description ? ` · ${schedule.description}` : ''}
                                                    </span>
                                                    <span className="mt-1 flex flex-wrap gap-x-3 gap-y-0.5 text-xs text-[var(--app-hint)]">
                                                        <span>
                                                            {t('schedules.next')} {schedule.nextAt != null
                                                                ? `${formatScheduleMoment(schedule.nextAt, locale, schedule.timezone)} · ${formatScheduleRelative(schedule.nextAt, serverNow, t)}`
                                                                : t('schedules.next.none')}
                                                        </span>
                                                        <span>
                                                            {t('schedules.lastRun')} {schedule.lastRunAt != null
                                                                ? formatScheduleMoment(schedule.lastRunAt, locale, schedule.timezone)
                                                                : t('schedules.lastRun.never')}
                                                        </span>
                                                    </span>
                                                </button>
                                                <div className="mt-3 flex flex-wrap justify-end gap-2">
                                                    {canRun(schedule) ? (
                                                        <Button
                                                            type="button"
                                                            variant="outline"
                                                            size="sm"
                                                            disabled={pending}
                                                            onClick={() => runMutation.mutate(schedule)}
                                                        >
                                                            {t('schedules.action.runNow')}
                                                        </Button>
                                                    ) : null}
                                                    <Button
                                                        type="button"
                                                        variant="outline"
                                                        size="sm"
                                                        disabled={pending}
                                                        onClick={() => toggleMutation.mutate(schedule)}
                                                    >
                                                        {t(schedule.enabled ? 'schedules.action.disable' : 'schedules.action.enable')}
                                                    </Button>
                                                </div>
                                            </article>
                                        )
                                    })}
                                </div>
                            </section>
                        ))
                    )}
                </div>
            </div>

            <ScheduleFormDialog
                isOpen={createOpen}
                onClose={() => setCreateOpen(false)}
                onSaved={(schedule) => {
                    void queryClient.invalidateQueries({ queryKey: queryKeys.schedules })
                    addToast({ title: t('schedules.toast.created'), body: scheduleDisplayTitle(schedule), sessionId: '', url: '' })
                    navigate({ to: '/schedules/$scheduleId', params: { scheduleId: schedule.id } })
                }}
            />
        </div>
    )
}
