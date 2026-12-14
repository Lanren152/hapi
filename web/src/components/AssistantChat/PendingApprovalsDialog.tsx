import { useEffect, useState } from 'react'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { useTranslation } from '@/lib/use-translation'
import type { PendingApprovalItem } from '@/lib/pendingApprovals'

/**
 * 待授权面板（对齐安卓 PendingApprovalsSheet）：从状态条「等待授权」打开。
 * 直接读 agentState.requests，审批走和工具卡 footer 相同的 approve/deny 接口。
 */
export function PendingApprovalsDialog(props: {
    isOpen: boolean
    onClose: () => void
    requests: PendingApprovalItem[]
    onAllow: (requestId: string) => Promise<void> | void
    onDeny: (requestId: string) => Promise<void> | void
}) {
    const { t } = useTranslation()
    const [pendingIds, setPendingIds] = useState<Set<string>>(new Set())
    const [error, setError] = useState<string | null>(null)

    useEffect(() => {
        if (!props.isOpen) {
            setPendingIds(new Set())
            setError(null)
        }
    }, [props.isOpen])

    const run = async (id: string, action: (requestId: string) => Promise<void> | void) => {
        setError(null)
        setPendingIds((current) => new Set(current).add(id))
        try {
            await action(id)
        } catch (err) {
            setError(err instanceof Error ? err.message : String(err))
        } finally {
            setPendingIds((current) => {
                const next = new Set(current)
                next.delete(id)
                return next
            })
        }
    }

    return (
        <Dialog open={props.isOpen} onOpenChange={(open) => { if (!open) props.onClose() }}>
            <DialogContent className="flex max-h-[min(85dvh,36rem)] max-w-lg flex-col overflow-hidden p-0">
                <DialogHeader className="shrink-0 border-b border-[var(--app-divider)] p-4 pr-12">
                    <DialogTitle>{t('session.pending.title')}</DialogTitle>
                    <DialogDescription>{t('session.pending.description')}</DialogDescription>
                </DialogHeader>
                <div className="app-scroll-y min-h-0 flex-1 space-y-3 p-4">
                    {error ? (
                        <div role="alert" className="rounded-lg border border-red-500/40 bg-red-500/10 px-3 py-2 text-xs text-red-600">
                            {t('session.pending.failed')}: {error}
                        </div>
                    ) : null}
                    {props.requests.length === 0 ? (
                        <div className="py-6 text-center text-sm text-[var(--app-hint)]">
                            {t('session.pending.empty')}
                        </div>
                    ) : props.requests.map((request) => {
                        const pending = pendingIds.has(request.id)
                        return (
                            <article
                                key={request.id}
                                className="rounded-xl border border-[var(--app-border)] bg-[var(--app-subtle-bg)] p-3"
                            >
                                <div className="break-words text-sm font-semibold text-[var(--app-fg)]">
                                    {request.tool}
                                </div>
                                {request.preview ? (
                                    <pre className="mt-1.5 max-h-24 overflow-y-auto whitespace-pre-wrap break-words rounded-md bg-[var(--app-bg)] px-2.5 py-2 font-mono text-xs leading-5 text-[var(--app-hint)]">
                                        {request.preview}
                                    </pre>
                                ) : null}
                                <div className="mt-3 flex justify-end gap-2">
                                    <Button
                                        type="button"
                                        variant="outline"
                                        size="sm"
                                        disabled={pending}
                                        onClick={() => void run(request.id, props.onDeny)}
                                        className="text-red-600"
                                    >
                                        {t('session.pending.deny')}
                                    </Button>
                                    <Button
                                        type="button"
                                        size="sm"
                                        disabled={pending}
                                        onClick={() => void run(request.id, props.onAllow)}
                                    >
                                        {t('session.pending.allow')}
                                    </Button>
                                </div>
                            </article>
                        )
                    })}
                </div>
            </DialogContent>
        </Dialog>
    )
}
