import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useNavigate, useParams } from '@tanstack/react-router'
import { Button } from '@/components/ui/button'
import { ConfirmDialog } from '@/components/ui/ConfirmDialog'
import { SettingsPageContent, SettingsRow, SettingsSection } from '@/components/settings/SettingsPrimitives'
import { ScheduleFormDialog } from '@/components/schedules/ScheduleFormDialog'
import { useAppContext } from '@/lib/app-context'
import { useAppGoBack } from '@/hooks/useAppGoBack'
import { useTranslation } from '@/lib/use-translation'
import { useToast } from '@/lib/toast-context'
import { queryKeys } from '@/lib/query-keys'
import {
    formatScheduleMoment,
    formatScheduleRelative,
    scheduleDisplayTitle,
    scheduleRowState,
    scheduleRunModeKey,
    scheduleTimingSummary,
    windowsResultFailed
} from '@/lib/scheduleDisplay'
import type { ScheduleRecord } from '@/types/schedule'

function BackIcon() {
    return (
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" className="h-5 w-5" aria-hidden="true">
            <path d="m15 18-6-6 6-6" />
        </svg>
    )
}

function stateClass(state: ReturnType<typeof scheduleRowState>): string {
    switch (state) {
        case 'active': return 'bg-emerald-500/10 text-emerald-600 dark:text-emerald-400'
        case 'running': return 'bg-sky-500/10 text-sky-600 dark:text-sky-400'
        case 'failed': return 'bg-red-500/10 text-red-600 dark:text-red-400'
        default: return 'bg-[var(--app-subtle-bg)] text-[var(--app-hint)]'
    }
}

export default function ScheduleDetailPage() {
    const { scheduleId } = useParams({ from: '/schedules/$scheduleId' })
    const navigate = useNavigate()
    const goBack = useAppGoBack()
    const { api } = useAppContext()
    const { t, locale } = useTranslation()
    const queryClient = useQueryClient()
    const { addToast } = useToast()
    const [editOpen, setEditOpen] = useState(false)
    const [deleteOpen, setDeleteOpen] = useState(false)

    const listQuery = useQuery({
        queryKey: queryKeys.schedules,
        queryFn: async () => {
            if (!api) throw new Error('API unavailable')
            return await api.getSchedules()
        },
        enabled: Boolean(api),
        refetchInterval: 30_000
    })

    const schedule = listQuery.data?.schedules.find((item) => item.id === scheduleId) ?? null
    const serverNow = listQuery.data?.serverNow ?? Date.now()

    const runsQuery = useQuery({
        queryKey: queryKeys.scheduleRuns(scheduleId),
        queryFn: async () => {
            if (!api) throw new Error('API unavailable')
            return await api.getScheduleRuns(scheduleId, 20)
        },
        enabled: Boolean(api) && Boolean(schedule),
        refetchInterval: 15_000
    })

    const notifyError = (error: unknown) => {
        addToast({
            title: t('schedules.toast.actionFailed'),
            body: error instanceof Error ? error.message : t('dialog.error.default'),
            sessionId: '',
            url: ''
        })
    }

    const runMutation = useMutation({
        mutationFn: async (target: ScheduleRecord) => {
            if (!api) throw new Error('API unavailable')
            if (target.source === 'windows') {
                await api.createScheduleCommand(target.id, 'run')
                return 'submitted' as const
            }
            await api.runScheduleNow(target.id)
            return 'started' as const
        },
        onSuccess: (outcome) => {
            void queryClient.invalidateQueries({ queryKey: queryKeys.schedules })
            void queryClient.invalidateQueries({ queryKey: queryKeys.scheduleRuns(scheduleId) })
            addToast({
                title: t(outcome === 'submitted' ? 'schedules.toast.runSubmitted' : 'schedules.toast.runStarted'),
                body: '',
                sessionId: '',
                url: ''
            })
        },
        onError: notifyError
    })

    const toggleMutation = useMutation({
        mutationFn: async (target: ScheduleRecord) => {
            if (!api) throw new Error('API unavailable')
            if (target.source === 'windows') {
                await api.createScheduleCommand(target.id, target.enabled ? 'disable' : 'enable')
                return 'submitted' as const
            }
            await api.updateSchedule(target.id, { enabled: !target.enabled })
            return 'done' as const
        },
        onSuccess: (outcome, target) => {
            void queryClient.invalidateQueries({ queryKey: queryKeys.schedules })
            addToast({
                title: t(outcome === 'submitted'
                    ? 'schedules.toast.toggleSubmitted'
                    : target.enabled ? 'schedules.toast.disabled' : 'schedules.toast.enabled'),
                body: '',
                sessionId: '',
                url: ''
            })
        },
        onError: notifyError
    })

    const deleteMutation = useMutation({
        mutationFn: async () => {
            if (!api || !schedule) throw new Error('API unavailable')
            await api.deleteSchedule(schedule.id)
        },
        onSuccess: () => {
            void queryClient.invalidateQueries({ queryKey: queryKeys.schedules })
            addToast({ title: t('schedules.toast.deleted'), body: '', sessionId: '', url: '' })
            navigate({ to: '/schedules' })
        },
        onError: notifyError
    })

    if (listQuery.isLoading) {
        return (
            <div className="flex h-full min-h-0 flex-col bg-[var(--app-bg)]">
                <div className="p-6 text-center text-sm text-[var(--app-hint)]">{t('misc.loading')}</div>
            </div>
        )
    }

    if (!schedule) {
        return (
            <div className="flex h-full min-h-0 flex-col bg-[var(--app-bg)]">
                <header className="shrink-0 border-b border-[var(--app-border)] pt-[env(safe-area-inset-top)]">
                    <div className="mx-auto flex w-full max-w-content items-center gap-2 p-3">
                        <button
                            type="button"
                            onClick={goBack}
                            aria-label={t('common.back')}
                            className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full text-[var(--app-hint)] hover:bg-[var(--app-subtle-bg)] hover:text-[var(--app-fg)]"
                        >
                            <BackIcon />
                        </button>
                        <h1 className="min-w-0 flex-1 truncate text-lg font-semibold">{t('schedules.detail.title')}</h1>
                    </div>
                </header>
                <div className="p-6 text-center text-sm text-[var(--app-hint)]">
                    {listQuery.error
                        ? `${t('schedules.loadFailed')}: ${listQuery.error instanceof Error ? listQuery.error.message : String(listQuery.error)}`
                        : t('schedules.detail.notFound')}
                </div>
            </div>
        )
    }

    const state = scheduleRowState(schedule)
    const title = scheduleDisplayTitle(schedule)
    const isWindows = schedule.source === 'windows'
    const canRun = !schedule.ignored && (isWindows ? schedule.runAllowed !== false : schedule.runMode !== 'mirror')
    const afterSchedule = schedule.afterScheduleId
        ? listQuery.data?.schedules.find((item) => item.id === schedule.afterScheduleId) ?? null
        : null
    const runs = runsQuery.data?.runs ?? []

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
                        <h1 className="truncate text-lg font-semibold text-[var(--app-fg)]">{title}</h1>
                        <p className="truncate text-xs text-[var(--app-hint)]">{t(scheduleRunModeKey(schedule))} · {scheduleTimingSummary(schedule, t)}</p>
                    </div>
                </div>
            </header>

            <div className="app-scroll-y min-h-0 flex-1">
                <SettingsPageContent>
                    <div className="flex flex-wrap gap-2">
                        {canRun ? (
                            <Button
                                type="button"
                                size="sm"
                                onClick={() => runMutation.mutate(schedule)}
                                disabled={runMutation.isPending}
                            >
                                {t('schedules.action.runNow')}
                            </Button>
                        ) : null}
                        <Button
                            type="button"
                            variant="outline"
                            size="sm"
                            onClick={() => toggleMutation.mutate(schedule)}
                            disabled={toggleMutation.isPending}
                        >
                            {t(schedule.enabled ? 'schedules.action.disable' : 'schedules.action.enable')}
                        </Button>
                        {!isWindows ? (
                            <Button type="button" variant="outline" size="sm" onClick={() => setEditOpen(true)}>
                                {t('schedules.edit')}
                            </Button>
                        ) : null}
                        {!isWindows ? (
                            <Button
                                type="button"
                                variant="outline"
                                size="sm"
                                className="text-red-500 hover:text-red-500"
                                onClick={() => setDeleteOpen(true)}
                            >
                                {t('schedules.delete')}
                            </Button>
                        ) : null}
                    </div>

                    {isWindows ? (
                        <div className="rounded-xl border border-[var(--app-border)] bg-[var(--app-subtle-bg)] px-3 py-2 text-xs text-[var(--app-hint)]">
                            {t('schedules.detail.readonly.windows')}
                        </div>
                    ) : null}

                    <SettingsSection title={t('schedules.detail.overview')}>
                        <SettingsRow
                            label={t('schedules.detail.status')}
                            trailing={<span className={`inline-flex rounded-full px-2 py-0.5 text-[11px] font-medium ${stateClass(state)}`}>{t(`schedules.state.${state}`)}</span>}
                        />
                        {schedule.alias?.trim() && schedule.alias.trim() !== schedule.title ? (
                            <SettingsRow label={t('schedules.form.title')} trailing={<span className="text-sm text-[var(--app-fg)]">{schedule.title}</span>} />
                        ) : null}
                        <SettingsRow label={t('schedules.detail.type')} trailing={<span className="text-sm text-[var(--app-fg)]">{t(scheduleRunModeKey(schedule))}</span>} />
                        <SettingsRow label={t('schedules.detail.timing')} trailing={<span className="text-sm text-[var(--app-fg)]">{scheduleTimingSummary(schedule, t)}</span>} />
                        <SettingsRow label={t('schedules.detail.timezone')} trailing={<span className="text-sm text-[var(--app-fg)]">{schedule.timezone}</span>} />
                        <SettingsRow
                            label={t('schedules.detail.next')}
                            trailing={<span className="text-sm text-[var(--app-fg)]">{schedule.nextAt != null
                                ? `${formatScheduleMoment(schedule.nextAt, locale, schedule.timezone)} · ${formatScheduleRelative(schedule.nextAt, serverNow, t)}`
                                : t('schedules.next.none')}</span>}
                        />
                        <SettingsRow
                            label={t('schedules.detail.lastRun')}
                            trailing={<span className="text-sm text-[var(--app-fg)]">{schedule.lastRunAt != null
                                ? formatScheduleMoment(schedule.lastRunAt, locale, schedule.timezone)
                                : t('schedules.lastRun.never')}</span>}
                        />
                        {windowsResultFailed(schedule.lastResult) ? (
                            <SettingsRow
                                label="Result"
                                trailing={<span className="font-mono text-sm text-red-500">{schedule.lastResult}</span>}
                            />
                        ) : null}
                        {schedule.validUntil != null ? (
                            <SettingsRow
                                label={t('schedules.detail.validUntil')}
                                trailing={<span className="text-sm text-[var(--app-fg)]">{formatScheduleMoment(schedule.validUntil, locale, schedule.timezone)}</span>}
                            />
                        ) : null}
                        <SettingsRow
                            label={t('schedules.detail.trigger')}
                            trailing={<span className="text-sm text-[var(--app-fg)]">{schedule.triggerType === 'after'
                                ? `${t('schedules.detail.trigger.after')}${afterSchedule ? ` · ${scheduleDisplayTitle(afterSchedule)}` : ''}`
                                : t('schedules.detail.trigger.time')}</span>}
                        />
                        <SettingsRow
                            label={t('schedules.detail.notify')}
                            trailing={<span className="text-sm text-[var(--app-fg)]">{t(`schedules.notify.${schedule.notifyMode}`)}</span>}
                        />
                        {schedule.description?.trim() ? (
                            <SettingsRow label={t('schedules.detail.description')} trailing={<span className="max-w-[60%] text-right text-sm text-[var(--app-fg)]">{schedule.description}</span>} />
                        ) : null}
                        {schedule.note?.trim() ? (
                            <SettingsRow label={t('schedules.detail.note')} trailing={<span className="max-w-[60%] text-right text-sm text-[var(--app-fg)]">{schedule.note}</span>} />
                        ) : null}
                        {schedule.outputPath?.trim() ? (
                            <SettingsRow label={t('schedules.detail.outputPath')} trailing={<span className="max-w-[60%] break-all text-right font-mono text-xs text-[var(--app-fg)]">{schedule.outputPath}</span>} />
                        ) : null}
                    </SettingsSection>

                    {schedule.runMode === 'agent' ? (
                        <SettingsSection title={t('schedules.mode.agent')}>
                            {schedule.prompt?.trim() ? (
                                <div className="px-3 py-3">
                                    <div className="mb-1 text-xs font-medium text-[var(--app-hint)]">{t('schedules.detail.prompt')}</div>
                                    <pre className="whitespace-pre-wrap break-words text-sm text-[var(--app-fg)] font-sans">{schedule.prompt}</pre>
                                </div>
                            ) : null}
                            <SettingsRow
                                label={t('schedules.detail.target')}
                                trailing={schedule.targetSessionId ? (
                                    <Button
                                        type="button"
                                        variant="outline"
                                        size="sm"
                                        onClick={() => navigate({ to: '/sessions/$sessionId', params: { sessionId: schedule.targetSessionId! } })}
                                    >
                                        {t('schedules.action.openTarget')}
                                    </Button>
                                ) : (
                                    <span className="text-sm text-[var(--app-hint)]">{t('schedules.detail.target.auto')}</span>
                                )}
                            />
                        </SettingsSection>
                    ) : null}

                    <SettingsSection title={t('schedules.detail.runs')}>
                        {runsQuery.isLoading ? (
                            <div className="px-3 py-4 text-sm text-[var(--app-hint)]">{t('misc.loading')}</div>
                        ) : runsQuery.error ? (
                            <div className="px-3 py-4 text-sm text-red-500">
                                {t('schedules.detail.runs.loadFailed')}: {runsQuery.error instanceof Error ? runsQuery.error.message : String(runsQuery.error)}
                            </div>
                        ) : runs.length === 0 ? (
                            <div className="px-3 py-4 text-sm text-[var(--app-hint)]">{t('schedules.detail.runs.empty')}</div>
                        ) : (
                            runs.map((run) => {
                                const statusClass = run.status === 'success'
                                    ? 'bg-emerald-500/10 text-emerald-600 dark:text-emerald-400'
                                    : run.status === 'running'
                                        ? 'bg-sky-500/10 text-sky-600 dark:text-sky-400'
                                        : 'bg-red-500/10 text-red-600 dark:text-red-400'
                                return (
                                    <div key={run.id} className="px-3 py-3">
                                        <div className="flex flex-wrap items-center gap-2">
                                            <span className={`inline-flex rounded-full px-2 py-0.5 text-[11px] font-medium ${statusClass}`}>
                                                {t(`schedules.run.status.${run.status}`)}
                                            </span>
                                            <span className="text-xs text-[var(--app-hint)]">{t(`schedules.run.trigger.${run.trigger}`)}</span>
                                            <span className="text-xs text-[var(--app-hint)]">{formatScheduleMoment(run.startedAt, locale, schedule.timezone)}</span>
                                            {run.sessionId ? (
                                                <button
                                                    type="button"
                                                    onClick={() => navigate({ to: '/sessions/$sessionId', params: { sessionId: run.sessionId! } })}
                                                    className="ml-auto text-xs font-medium text-[var(--app-link)] hover:underline"
                                                >
                                                    {t('schedules.detail.runs.session')}
                                                </button>
                                            ) : null}
                                        </div>
                                        {run.summary?.trim() ? (
                                            <div className="mt-1 whitespace-pre-wrap break-words text-sm text-[var(--app-fg)]">{run.summary}</div>
                                        ) : null}
                                        {run.error?.trim() ? (
                                            <div className="mt-1 break-words text-sm text-red-500">{run.error}</div>
                                        ) : null}
                                    </div>
                                )
                            })
                        )}
                    </SettingsSection>
                </SettingsPageContent>
            </div>

            <ScheduleFormDialog
                isOpen={editOpen}
                onClose={() => setEditOpen(false)}
                schedule={schedule}
                onSaved={() => {
                    void queryClient.invalidateQueries({ queryKey: queryKeys.schedules })
                    addToast({ title: t('schedules.toast.saved'), body: '', sessionId: '', url: '' })
                }}
            />

            <ConfirmDialog
                isOpen={deleteOpen}
                onClose={() => setDeleteOpen(false)}
                title={t('schedules.deleteConfirm.title', { name: title })}
                description={t('schedules.deleteConfirm.description')}
                confirmLabel={t('schedules.deleteConfirm.confirm')}
                confirmingLabel={t('schedules.deleteConfirm.confirm')}
                isPending={deleteMutation.isPending}
                destructive
                centerTitle
                onConfirm={async () => {
                    await deleteMutation.mutateAsync()
                    setDeleteOpen(false)
                }}
            />
        </div>
    )
}
