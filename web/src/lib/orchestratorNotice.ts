export type OrchestratorNoticeKind = 'complete' | 'waiting-approval' | 'ended' | 'unknown'

export type OrchestratorNotice = {
    kind: OrchestratorNoticeKind
    childName: string | null
    childId: string | null
    firstLine: string
    summaryPreview: string | null
    actionable: boolean
}

const HEADER_PATTERN = /^\[(子会话完成|子会话等待授权|子会话结束)\]\s+「([^」]+)」\(([^)]+)\)/

const KIND_BY_TAG: Record<string, OrchestratorNoticeKind> = {
    子会话完成: 'complete',
    子会话等待授权: 'waiting-approval',
    子会话结束: 'ended'
}

export function parseOrchestratorNotice(text: string): OrchestratorNotice {
    const lines = text.split(/\r?\n/)
    const firstLine = lines[0] ?? ''
    const match = HEADER_PATTERN.exec(firstLine)
    if (!match) {
        return {
            kind: 'unknown',
            childName: null,
            childId: null,
            firstLine,
            summaryPreview: null,
            actionable: true
        }
    }

    const kind = KIND_BY_TAG[match[1]!] ?? 'unknown'
    const summaryLine = lines[1] ?? ''
    const summaryPreview = kind === 'complete' && summaryLine.startsWith('摘要：')
        ? summaryLine.slice('摘要：'.length).trim() || null
        : null

    return {
        kind,
        childName: match[2]!,
        childId: match[3]!,
        firstLine,
        summaryPreview,
        actionable: kind === 'waiting-approval' || kind === 'unknown'
    }
}
