import { useMemo, type ReactNode } from 'react'
import { useAuiState } from '@assistant-ui/react'
import { cn } from '@/lib/utils'
import { useTranslation } from '@/lib/use-translation'
import { useProcessFoldExpansion } from '@/components/AssistantChat/useProcessFoldExpansion'
import { isEligibleForToolGrouping } from '@/chat/toolGroups'
import type { ToolCallBlock } from '@/chat/types'

/**
 * 「过程」折叠（web 端 2026-10-10，对齐手机端定稿方向 C）：把助手回合里连续的
 * 思考（reasoning）与工具调用（tool-call）合并成一行「过程 · 思考 N · 工具 M」，
 * 点一下原地展开。正文（Agent 说的话）把过程切成一段一段，每段各折各的。
 *
 * 接线：`<MessagePrimitive.GroupedParts groupBy={processFoldGroupBy}>` 的 children
 * 渲染函数里，`case "group-process"` 分支渲染行体；`children`（本组所有子部件的
 * 完整子树）只在展开时挂载——折叠状态不渲染子树，DOM 与读屏树都干净。
 */

/**
 * groupBy：思考与工具调用标进同一个组路径，相邻的自动合并成一段。
 *
 * **需要用户决定的交互块绝不折叠**（2026-10-10 曹大人实机反馈）：待批准的权限卡、
 * AskUserQuestion / request_user_input 选项、子代理 / 计划 / 里程碑工具——这些
 * 工具卡片里带着要人操作的按钮，折进去就等于把操作藏了。判定复用工具组那套
 * `isEligibleForToolGrouping`（含 pending 权限与交互工具名单），保持两套折叠
 * 口径一致。
 */
export function processFoldGroupBy(part: { type: string; artifact?: unknown }): readonly ['group-process'] | null {
    if (part.type === 'reasoning') {
        return ['group-process'] as const
    }
    if (part.type !== 'tool-call') {
        return null
    }
    const artifact = (part as { artifact?: unknown }).artifact
    if (artifact !== null && typeof artifact === 'object') {
        const record = artifact as { kind?: unknown; tool?: unknown }
        // 已归组的工具组（ToolGroupBlock）内部全是可折叠工具，直接折。
        if (record.kind === 'tool-group') {
            return ['group-process'] as const
        }
        // agent 发来的媒体文件（generated-image）也是 tool-call part，但
        // artifact 不是 ToolCallBlock——文件是有价值的内容，不折、保持可见。
        // 未知 artifact 同理：不是过程，就别卷进过程行（也避免读空 tool 崩）。
        if (record.kind !== 'tool-call' || record.tool === null || typeof record.tool !== 'object') {
            return null
        }
        if (!isEligibleForToolGrouping(artifact as ToolCallBlock)) {
            return null
        }
    }
    return ['group-process'] as const
}

export type ProcessFoldCounts = {
    thinking: number
    tools: number
}

/**
 * 统计一段「过程」里的思考与工具数量（纯函数，供单测）。
 * 工具组（ToolGroupBlock artifact）按其内部条数展开计，与手机端
 * `foldProcessRuns` 的 distinctBy(id).size 口径一致。
 */
export function countProcessParts(
    parts: readonly { type?: string; artifact?: unknown }[],
    indices: readonly number[]
): ProcessFoldCounts {
    let thinking = 0
    let tools = 0
    for (const index of indices) {
        const part = parts[index]
        if (!part) continue
        if (part.type === 'reasoning') {
            thinking += 1
        } else if (part.type === 'tool-call') {
            const artifact = part.artifact
            const record = artifact !== null && typeof artifact === 'object'
                ? artifact as { kind?: unknown; tools?: unknown }
                : null
            tools += record?.kind === 'tool-group' && Array.isArray(record.tools)
                ? record.tools.length
                : 1
        }
    }
    return { thinking, tools }
}

function FoldChevron(props: { open: boolean }) {
    return (
        <svg
            className={cn('h-3.5 w-3.5 shrink-0 transition-transform duration-200', props.open ? 'rotate-90' : null)}
            viewBox="0 0 16 16"
            fill="none"
            aria-hidden="true"
        >
            <path d="M6 3l5 5-5 5" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" />
        </svg>
    )
}

export function ProcessFoldRow(props: {
    /** 本条分组包含的部件下标（来自 GroupedParts 的 GroupPart）。 */
    indices: readonly number[]
    /** 展开时挂载的子部件子树。 */
    children: ReactNode
}) {
    const { t } = useTranslation()
    const { isExpanded, toggle } = useProcessFoldExpansion()
    const messageId = useAuiState((s) => s.message.id)
    const parts = useAuiState((s) => s.message.parts)
    const key = `${messageId}:${props.indices[0] ?? 0}`
    const expanded = isExpanded(key)

    const counts = useMemo(
        () => countProcessParts(
            Array.isArray(parts) ? parts as readonly { type?: string; artifact?: unknown }[] : [],
            props.indices
        ),
        [parts, props.indices]
    )

    const labelParts = [
        counts.thinking > 0 ? t('process.thinking', { n: counts.thinking }) : null,
        counts.tools > 0 ? t('process.tools', { n: counts.tools }) : null,
    ].filter((value): value is string => value !== null)
    const label = [t('process.fold.label'), ...labelParts].join(' · ')

    return (
        <>
            <button
                type="button"
                aria-expanded={expanded}
                onClick={() => toggle(key)}
                className="flex w-full min-w-0 items-center gap-2 rounded-lg bg-[var(--app-tool-card-bg)] px-3 py-1.5 text-left text-sm text-[var(--app-tool-card-muted-action-fg)] transition-colors hover:bg-[var(--app-tool-card-hover-bg)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--app-link)]"
            >
                <FoldChevron open={expanded} />
                <span className="min-w-0 flex-1 truncate">{label}</span>
            </button>
            {expanded ? <div className="flex min-w-0 flex-col gap-2 pt-2">{props.children}</div> : null}
        </>
    )
}
