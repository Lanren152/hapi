import { useEffect, useRef, useState, type FC, type PropsWithChildren } from 'react'
import {
    useAuiState,
    type ReasoningGroupProps,
    type ReasoningMessagePartComponent,
} from '@assistant-ui/react'
import { MarkdownTextPrimitive } from '@assistant-ui/react-markdown'
import { cn } from '@/lib/utils'
import { useReasoningCollapse } from '@/hooks/useReasoningCollapse'
import {
    MARKDOWN_CLASSNAME,
    MARKDOWN_COMPONENTS_BY_LANGUAGE,
    MARKDOWN_PLUGINS,
    MARKDOWN_REHYPE_PLUGINS,
    defaultComponents,
    denyOnlyTransform,
    UriConfirmProvider,
} from '@/components/assistant-ui/markdown-text'

function ChevronIcon(props: { className?: string; open?: boolean }) {
    return (
        <svg
            xmlns="http://www.w3.org/2000/svg"
            width="12"
            height="12"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            strokeWidth="2"
            strokeLinecap="round"
            strokeLinejoin="round"
            className={cn(
                'transition-transform duration-200',
                props.open ? 'rotate-90' : '',
                props.className
            )}
        >
            <polyline points="9 18 15 12 9 6" />
        </svg>
    )
}

function ShimmerDot() {
    return (
        <span className="inline-block h-1.5 w-1.5 rounded-full bg-current animate-pulse" />
    )
}

export const Reasoning: ReasoningMessagePartComponent = ({ text, status }) => {
    const previousTextRef = useRef(text)
    const runStartedWithRunningRef = useRef(status.type === 'running')
    const hasTextChangedDuringRunRef = useRef(false)

    // The runtime keeps resumed reasoning history complete until a new output
    // block exists. Once this part is actually running, preserve assistant-ui's
    // typewriter from its first paint. A complete -> running transition with
    // unchanged text is still treated as hydration, not new reasoning output.
    if (status.type !== 'running') {
        runStartedWithRunningRef.current = false
        hasTextChangedDuringRunRef.current = false
    } else if (
        text !== previousTextRef.current
    ) {
        hasTextChangedDuringRunRef.current = true
    }
    const smooth = status.type === 'running'
        && (runStartedWithRunningRef.current || hasTextChangedDuringRunRef.current)

    previousTextRef.current = text

    return (
        <UriConfirmProvider>
            <MarkdownTextPrimitive
                smooth={smooth}
                remarkPlugins={MARKDOWN_PLUGINS}
                rehypePlugins={MARKDOWN_REHYPE_PLUGINS}
                components={defaultComponents}
                componentsByLanguage={MARKDOWN_COMPONENTS_BY_LANGUAGE}
                urlTransform={denyOnlyTransform}
                className={cn(MARKDOWN_CLASSNAME, 'aui-reasoning-content text-[13.5px] text-[var(--app-hint)]')}
            />
        </UriConfirmProvider>
    )
}

type HappyReasoningGroupProps = PropsWithChildren<
    Partial<Pick<ReasoningGroupProps, 'startIndex' | 'endIndex'>>
>

export const ReasoningGroup: FC<HappyReasoningGroupProps> = ({
    children,
    startIndex = 0,
    endIndex,
}) => {
    const [isOpen, setIsOpen] = useState(false)

    const isStreaming = useAuiState((state) => {
        const parts = state.message.parts.slice(startIndex, endIndex === undefined ? undefined : endIndex + 1)
        return parts.some((part) => part.type === 'reasoning' && part.status.type === 'running')
    })
    const { reasoningCollapsed } = useReasoningCollapse()

    useEffect(() => {
        if (!isStreaming) return
        setIsOpen(!reasoningCollapsed)
    }, [isStreaming, reasoningCollapsed])

    const handleToggle = () => {
        setIsOpen((open) => !open)
    }

    return (
        <div data-hapi-share-exclude="true" className="aui-reasoning-group my-3 overflow-hidden rounded-2xl bg-[var(--app-reasoning-bg)]">
            <button
                type="button"
                aria-expanded={isOpen}
                onClick={handleToggle}
                className={cn(
                    'flex w-full items-center gap-1.5 px-3.5 py-2.5 text-left text-xs font-medium',
                    'text-[var(--app-hint)] hover:text-[var(--app-fg)]',
                    'transition-colors cursor-pointer select-none'
                )}
            >
                <ChevronIcon open={isOpen} />
                <span>Reasoning</span>
                {isStreaming && (
                    <span className="ml-1 flex items-center gap-1 text-[var(--app-hint)]">
                        <ShimmerDot />
                    </span>
                )}
            </button>

            {/*
             * 展开/折叠用 grid-rows 动画（0fr → 1fr），展开后内容自然全高铺开：
             * 原来的 60vh 内滚区已删除（2026-10-10 a11y 改造——一屏多个嵌套滚动
             * 区会把读屏的浏览卡在「滚动区域」上；内容高度超出 5000px 的老上限
             * 也会被静默裁掉）。外层聊天视口的滚动接管一切。
             */}
            <div
                className={cn(
                    'grid transition-[grid-template-rows,opacity] duration-200 ease-in-out',
                    isOpen ? 'grid-rows-[1fr] opacity-100' : 'grid-rows-[0fr] opacity-0'
                )}
            >
                <div className="aui-reasoning-scroll min-h-0 overflow-hidden border-t border-[var(--app-divider)] px-3.5 py-3">
                    {children}
                </div>
            </div>
        </div>
    )
}
