import { useEffect, useMemo, useState } from 'react'
import { useMutation } from '@tanstack/react-query'
import { Dialog, DialogContent, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Button } from '@/components/ui/button'
import { SelectControl } from '@/components/ui/select-control'
import { useAppContext } from '@/lib/app-context'
import { useSessions } from '@/hooks/queries/useSessions'
import { sessionDisplayName } from '@/lib/sessionTree'
import { scheduleWeekdays } from '@/lib/scheduleDisplay'
import { useTranslation } from '@/lib/use-translation'
import type {
    ManualScheduleKind,
    ScheduleCreateInput,
    ScheduleNotifyMode,
    SchedulePatchInput,
    ScheduleRecord
} from '@/types/schedule'

type IntervalUnit = 'minutes' | 'hours' | 'days'
const UNIT_MS: Record<IntervalUnit, number> = {
    minutes: 60_000,
    hours: 3_600_000,
    days: 86_400_000
}

const MANUAL_KINDS: ManualScheduleKind[] = ['daily', 'weekly', 'monthly', 'interval']
const NOTIFY_MODES: ScheduleNotifyMode[] = ['silent', 'failure', 'always', 'digest']

function resolveInterval(ms: number | null | undefined): { value: string; unit: IntervalUnit } {
    if (!ms || ms <= 0) return { value: '30', unit: 'minutes' }
    if (ms % UNIT_MS.days === 0) return { value: String(ms / UNIT_MS.days), unit: 'days' }
    if (ms % UNIT_MS.hours === 0) return { value: String(ms / UNIT_MS.hours), unit: 'hours' }
    return { value: String(Math.max(1, Math.round(ms / UNIT_MS.minutes))), unit: 'minutes' }
}

const inputClass = 'w-full rounded-lg border border-[var(--app-border)] bg-[var(--app-bg)] px-3 py-2 text-sm text-[var(--app-fg)] outline-none focus:border-[var(--app-link)] focus:ring-1 focus:ring-[var(--app-link)]'
const labelClass = 'mb-1 block text-sm font-medium text-[var(--app-fg)]'
const hintClass = 'mt-1 text-xs text-[var(--app-hint)]'

export function ScheduleFormDialog(props: {
    isOpen: boolean
    onClose: () => void
    schedule?: ScheduleRecord | null
    onSaved: (schedule: ScheduleRecord) => void
}) {
    const { api } = useAppContext()
    const { t } = useTranslation()
    const { sessions } = useSessions(api, { enabled: props.isOpen })
    const editing = Boolean(props.schedule)
    const [title, setTitle] = useState('')
    const [alias, setAlias] = useState('')
    const [runMode, setRunMode] = useState<'reminder' | 'agent'>('reminder')
    const [kind, setKind] = useState<ManualScheduleKind>('daily')
    const [atTime, setAtTime] = useState('09:00')
    const [weekdays, setWeekdays] = useState<number[]>([1, 2, 3, 4, 5])
    const [monthDay, setMonthDay] = useState('1')
    const [intervalValue, setIntervalValue] = useState('30')
    const [intervalUnit, setIntervalUnit] = useState<IntervalUnit>('minutes')
    const [description, setDescription] = useState('')
    const [prompt, setPrompt] = useState('')
    const [targetSessionId, setTargetSessionId] = useState('')
    const [notifyMode, setNotifyMode] = useState<ScheduleNotifyMode>('always')
    const [enabled, setEnabled] = useState(true)
    const [timezone, setTimezone] = useState('UTC')
    const [formError, setFormError] = useState<string | null>(null)

    useEffect(() => {
        if (!props.isOpen) return
        const schedule = props.schedule
        setTitle(schedule?.title ?? '')
        setAlias(schedule?.alias ?? '')
        setRunMode(schedule?.runMode === 'agent' ? 'agent' : 'reminder')
        setKind(schedule && (MANUAL_KINDS as string[]).includes(schedule.kind) ? schedule.kind as ManualScheduleKind : 'daily')
        setAtTime(schedule?.atTime ?? '09:00')
        const days = schedule ? scheduleWeekdays(schedule) : []
        setWeekdays(days.length > 0 ? days : [1, 2, 3, 4, 5])
        setMonthDay(String(schedule?.monthDay ?? 1))
        const interval = resolveInterval(schedule?.intervalMs)
        setIntervalValue(interval.value)
        setIntervalUnit(interval.unit)
        setDescription(schedule?.description ?? '')
        setPrompt(schedule?.prompt ?? '')
        setTargetSessionId(schedule?.targetSessionId ?? '')
        setNotifyMode(schedule?.notifyMode ?? 'always')
        setEnabled(schedule?.enabled ?? true)
        setTimezone(schedule?.timezone || Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC')
        setFormError(null)
    }, [props.isOpen, props.schedule])

    const sessionOptions = useMemo(
        () => sessions.filter((session) => !session.metadata?.routineWorkspace || session.id === targetSessionId),
        [sessions, targetSessionId]
    )

    const validate = (): string | null => {
        if (!title.trim()) return t('schedules.form.titleRequired')
        if (kind !== 'interval') {
            if (!/^([01]\d|2[0-3]):[0-5]\d$/.test(atTime)) return t('schedules.form.timeRequired')
        }
        if (kind === 'weekly' && weekdays.length === 0) return t('schedules.form.weekdaysRequired')
        if (kind === 'monthly') {
            const day = Number(monthDay)
            if (!Number.isInteger(day) || day < 1 || day > 31) return t('schedules.form.monthDayInvalid')
        }
        if (kind === 'interval') {
            const value = Number(intervalValue)
            if (!Number.isFinite(value) || value <= 0 || Math.floor(value) !== value) return t('schedules.form.intervalRequired')
        }
        if (runMode === 'agent' && !prompt.trim()) return t('schedules.form.prompt.required')
        return null
    }

    const mutation = useMutation({
        mutationFn: async () => {
            if (!api) throw new Error('API unavailable')
            const body: ScheduleCreateInput = {
                title: title.trim(),
                alias: alias.trim() || null,
                description: description.trim() || null,
                kind,
                timezone,
                atTime: kind === 'interval' ? null : atTime,
                weekdays: kind === 'weekly' ? [...weekdays].sort((a, b) => a - b).join(',') : null,
                monthDay: kind === 'monthly' ? Number(monthDay) : null,
                intervalMs: kind === 'interval' ? Math.round(Number(intervalValue) * UNIT_MS[intervalUnit]) : null,
                runMode,
                prompt: runMode === 'agent' ? prompt.trim() : null,
                targetSessionId: runMode === 'agent' ? (targetSessionId || null) : null,
                notifyMode,
                enabled,
                triggerType: 'time'
            }
            if (props.schedule) {
                return await api.updateSchedule(props.schedule.id, body as SchedulePatchInput)
            }
            return await api.createSchedule(body)
        },
        onSuccess: (result) => {
            props.onSaved(result.schedule)
            props.onClose()
        },
        onError: (error) => {
            setFormError(error instanceof Error ? error.message : String(error))
        }
    })

    const toggleWeekday = (day: number) => {
        setWeekdays((current) => (
            current.includes(day)
                ? current.filter((value) => value !== day)
                : [...current, day].sort((a, b) => a - b)
        ))
    }

    const submit = () => {
        const problem = validate()
        if (problem) {
            setFormError(problem)
            return
        }
        setFormError(null)
        mutation.mutate()
    }

    return (
        <Dialog open={props.isOpen} onOpenChange={(open) => { if (!open && !mutation.isPending) props.onClose() }}>
            <DialogContent className="max-h-[85vh] overflow-y-auto">
                <DialogHeader>
                    <DialogTitle>{t(editing ? 'schedules.form.editTitle' : 'schedules.form.newTitle')}</DialogTitle>
                </DialogHeader>
                <form
                    className="mt-4 space-y-4"
                    onSubmit={(event) => {
                        event.preventDefault()
                        submit()
                    }}
                >
                    <div>
                        <label className={labelClass} htmlFor="schedule-title">{t('schedules.form.title')}</label>
                        <input
                            id="schedule-title"
                            type="text"
                            value={title}
                            onChange={(event) => setTitle(event.target.value)}
                            placeholder={t('schedules.form.title.placeholder')}
                            maxLength={200}
                            className={inputClass}
                            autoFocus
                        />
                    </div>
                    <div>
                        <label className={labelClass} htmlFor="schedule-alias">{t('schedules.form.alias')}</label>
                        <input
                            id="schedule-alias"
                            type="text"
                            value={alias}
                            onChange={(event) => setAlias(event.target.value)}
                            maxLength={60}
                            className={inputClass}
                        />
                        <p className={hintClass}>{t('schedules.form.alias.desc')}</p>
                    </div>

                    <fieldset>
                        <legend className={labelClass}>{t('schedules.form.mode')}</legend>
                        <div className="grid grid-cols-2 gap-2">
                            {(['reminder', 'agent'] as const).map((mode) => (
                                <button
                                    key={mode}
                                    type="button"
                                    role="radio"
                                    aria-checked={runMode === mode}
                                    onClick={() => setRunMode(mode)}
                                    className={`rounded-lg border px-3 py-2 text-left text-sm transition-colors ${runMode === mode ? 'border-[var(--app-link)] bg-[var(--app-subtle-bg)] text-[var(--app-fg)]' : 'border-[var(--app-border)] text-[var(--app-fg)] hover:bg-[var(--app-subtle-bg)]'}`}
                                >
                                    <span className="block font-medium">{t(`schedules.form.mode.${mode}`)}</span>
                                    <span className="mt-0.5 block text-xs text-[var(--app-hint)]">{t(`schedules.form.mode.${mode}.desc`)}</span>
                                </button>
                            ))}
                        </div>
                    </fieldset>

                    <div className="grid grid-cols-2 gap-3">
                        <div>
                            <label className={labelClass} htmlFor="schedule-kind">{t('schedules.form.kind')}</label>
                            <SelectControl
                                id="schedule-kind"
                                value={kind}
                                onChange={(event) => setKind(event.target.value as ManualScheduleKind)}
                                className={inputClass}
                            >
                                {MANUAL_KINDS.map((value) => (
                                    <option key={value} value={value}>{t(`schedules.kind.${value}`)}</option>
                                ))}
                            </SelectControl>
                        </div>
                        {kind !== 'interval' ? (
                            <div>
                                <label className={labelClass} htmlFor="schedule-time">{t('schedules.form.time')}</label>
                                <input
                                    id="schedule-time"
                                    type="time"
                                    value={atTime}
                                    onChange={(event) => setAtTime(event.target.value)}
                                    className={inputClass}
                                />
                            </div>
                        ) : (
                            <div>
                                <label className={labelClass} htmlFor="schedule-interval-value">{t('schedules.form.interval')}</label>
                                <div className="flex gap-2">
                                    <input
                                        id="schedule-interval-value"
                                        type="number"
                                        min={1}
                                        step={1}
                                        value={intervalValue}
                                        onChange={(event) => setIntervalValue(event.target.value)}
                                        className={`${inputClass} min-w-0 flex-1`}
                                    />
                                    <SelectControl
                                        aria-label={t('schedules.form.intervalUnit')}
                                        value={intervalUnit}
                                        onChange={(event) => setIntervalUnit(event.target.value as IntervalUnit)}
                                        className={`${inputClass} min-w-0 flex-1`}
                                    >
                                        {(['minutes', 'hours', 'days'] as const).map((unit) => (
                                            <option key={unit} value={unit}>{t(`schedules.unit.${unit}`)}</option>
                                        ))}
                                    </SelectControl>
                                </div>
                            </div>
                        )}
                    </div>

                    {kind === 'weekly' ? (
                        <fieldset>
                            <legend className={labelClass}>{t('schedules.form.weekdays')}</legend>
                            <div className="flex flex-wrap gap-2">
                                {[1, 2, 3, 4, 5, 6, 7].map((day) => {
                                    const active = weekdays.includes(day)
                                    return (
                                        <button
                                            key={day}
                                            type="button"
                                            role="checkbox"
                                            aria-checked={active}
                                            onClick={() => toggleWeekday(day)}
                                            className={`h-9 min-w-11 rounded-full border px-3 text-sm transition-colors ${active ? 'border-[var(--app-link)] bg-[var(--app-button)] text-[var(--app-button-text)]' : 'border-[var(--app-border)] text-[var(--app-fg)] hover:bg-[var(--app-subtle-bg)]'}`}
                                        >
                                            {t(`schedules.weekday.${day}`)}
                                        </button>
                                    )
                                })}
                            </div>
                        </fieldset>
                    ) : null}

                    {kind === 'monthly' ? (
                        <div>
                            <label className={labelClass} htmlFor="schedule-month-day">{t('schedules.form.monthDay')}</label>
                            <input
                                id="schedule-month-day"
                                type="number"
                                min={1}
                                max={31}
                                step={1}
                                value={monthDay}
                                onChange={(event) => setMonthDay(event.target.value)}
                                className={`${inputClass} w-28`}
                            />
                        </div>
                    ) : null}

                    <p className={hintClass}>{t('schedules.form.timezoneNote', { timezone })}</p>

                    {runMode === 'agent' ? (
                        <>
                            <div>
                                <label className={labelClass} htmlFor="schedule-prompt">{t('schedules.form.prompt')}</label>
                                <textarea
                                    id="schedule-prompt"
                                    rows={4}
                                    value={prompt}
                                    onChange={(event) => setPrompt(event.target.value)}
                                    placeholder={t('schedules.form.prompt.placeholder')}
                                    maxLength={4000}
                                    className={inputClass}
                                />
                            </div>
                            <div>
                                <label className={labelClass} htmlFor="schedule-target">{t('schedules.form.target')}</label>
                                <SelectControl
                                    id="schedule-target"
                                    value={targetSessionId}
                                    onChange={(event) => setTargetSessionId(event.target.value)}
                                    className={inputClass}
                                >
                                    <option value="">{t('schedules.form.target.auto')}</option>
                                    {sessionOptions.map((session) => (
                                        <option key={session.id} value={session.id}>
                                            {sessionDisplayName(session)}
                                        </option>
                                    ))}
                                </SelectControl>
                            </div>
                        </>
                    ) : null}

                    <div>
                        <label className={labelClass} htmlFor="schedule-description">{t('schedules.form.description')}</label>
                        <input
                            id="schedule-description"
                            type="text"
                            value={description}
                            onChange={(event) => setDescription(event.target.value)}
                            maxLength={500}
                            className={inputClass}
                        />
                    </div>

                    <div className="grid grid-cols-2 gap-3">
                        <div>
                            <label className={labelClass} htmlFor="schedule-notify">{t('schedules.form.notify')}</label>
                            <SelectControl
                                id="schedule-notify"
                                value={notifyMode}
                                onChange={(event) => setNotifyMode(event.target.value as ScheduleNotifyMode)}
                                className={inputClass}
                            >
                                {NOTIFY_MODES.map((mode) => (
                                    <option key={mode} value={mode}>{t(`schedules.notify.${mode}`)}</option>
                                ))}
                            </SelectControl>
                        </div>
                        <div className="flex items-end">
                            <label className="flex min-h-9 cursor-pointer items-center gap-2 text-sm text-[var(--app-fg)]">
                                <input
                                    type="checkbox"
                                    checked={enabled}
                                    onChange={(event) => setEnabled(event.target.checked)}
                                    className="h-4 w-4 accent-[var(--app-link)]"
                                />
                                {t('schedules.form.enabled')}
                            </label>
                        </div>
                    </div>

                    {formError ? (
                        <div role="alert" className="rounded-lg border border-red-500/40 bg-red-500/10 px-3 py-2 text-sm text-red-500">
                            {formError}
                        </div>
                    ) : null}

                    <div className="flex justify-end gap-2 pt-2">
                        <Button type="button" variant="outline" onClick={props.onClose} disabled={mutation.isPending}>
                            {t('schedules.form.cancel')}
                        </Button>
                        <Button type="submit" disabled={mutation.isPending}>
                            {mutation.isPending ? t('schedules.form.saving') : t('schedules.form.save')}
                        </Button>
                    </div>
                </form>
            </DialogContent>
        </Dialog>
    )
}
