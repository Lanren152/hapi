import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { SessionStatusContent } from '@/components/SessionStatusPanel'
import type { SessionStatusData } from '@/chat/sessionStatus'
import { useTranslation } from '@/lib/use-translation'

/** 运行状态弹窗（对齐安卓 ChatRunStatusSheet）：从状态条的状态入口打开。 */
export function RunStatusDialog(props: {
    isOpen: boolean
    onClose: () => void
    data: SessionStatusData | null
}) {
    const { t } = useTranslation()
    return (
        <Dialog open={props.isOpen} onOpenChange={(open) => { if (!open) props.onClose() }}>
            <DialogContent className="flex max-h-[min(85dvh,36rem)] max-w-lg flex-col overflow-hidden p-0">
                <DialogHeader className="shrink-0 border-b border-[var(--app-divider)] p-4 pr-12">
                    <DialogTitle>{t('session.status.dialogTitle')}</DialogTitle>
                    <DialogDescription>{t('session.status.dialogDescription')}</DialogDescription>
                </DialogHeader>
                <div className="app-scroll-y min-h-0 flex-1 p-4">
                    {props.data
                        ? <SessionStatusContent data={props.data} />
                        : <div className="py-6 text-center text-sm text-[var(--app-hint)]">{t('session.status.empty')}</div>}
                </div>
            </DialogContent>
        </Dialog>
    )
}
