import { useId, useState } from 'react'
import { parseOrchestratorNotice, type OrchestratorNoticeKind } from '@/lib/orchestratorNotice'
import { useTranslation } from '@/lib/use-translation'

type OrchestratorNoticeProps = {
    text: string
    label: string
}

export function OrchestratorNotice({ text, label }: OrchestratorNoticeProps) {
    const { t } = useTranslation()
    const notice = parseOrchestratorNotice(text)
    const kindLabels: Record<Exclude<OrchestratorNoticeKind, 'unknown'>, string> = {
        complete: t('message.orchestratorComplete'),
        'waiting-approval': t('message.orchestratorWaiting'),
        ended: t('message.orchestratorEnded'),
    }
    const [expanded, setExpanded] = useState(() =>
        notice.kind === 'waiting-approval' || notice.kind === 'unknown'
    )
    const reactId = useId()
    const contentId = `orchestrator-notice-${reactId.replace(/:/g, '')}`
    const title = notice.kind === 'unknown'
        ? notice.firstLine || label
        : notice.childName
            ? `${kindLabels[notice.kind]} · ${notice.childName}`
            : label

    return (
        <div className="ml-auto w-full max-w-[92%] rounded-lg border border-[var(--app-border)] bg-[var(--app-subtle-bg)] px-2 py-1 text-left">
            <button
                type="button"
                aria-expanded={expanded}
                aria-controls={contentId}
                title={notice.firstLine || undefined}
                onClick={() => setExpanded((value) => !value)}
                className="flex min-h-11 w-full items-center gap-2 rounded-md px-1 py-1 text-left text-xs text-[var(--app-fg)] transition-colors hover:bg-[var(--app-secondary-bg)] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--app-link)]"
            >
                <span className="min-w-0 flex-1 truncate font-medium">{title}</span>
                {notice.summaryPreview ? (
                    <span className="hidden max-w-[45%] truncate font-normal text-[var(--app-hint)] sm:block">
                        {notice.summaryPreview}
                    </span>
                ) : null}
                <svg
                    aria-hidden="true"
                    viewBox="0 0 16 16"
                    fill="none"
                    className={`ml-auto h-3.5 w-3.5 shrink-0 text-[var(--app-hint)] transition-transform ${expanded ? 'rotate-180' : ''}`}
                >
                    <path d="M4 6l4 4 4-4" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" />
                </svg>
            </button>
            <div
                id={contentId}
                hidden={!expanded}
                className="border-t border-[var(--app-divider)] px-1 pb-1 pt-2"
            >
                <p className="whitespace-pre-wrap break-words text-sm leading-relaxed text-[var(--app-fg)]">
                    {text}
                </p>
            </div>
        </div>
    )
}
