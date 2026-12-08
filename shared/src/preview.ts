import { renderOpenUi } from './openui'

/**
 * Previews are one-line glances: notifications, peer handoff summaries, the
 * title suggestion prompt. A structured answer puts a program in the message,
 * and showing that program in a glance is noise, so the fence collapses to a
 * label while the prose around it stays.
 */

const HAPI_BLOCK_LABELS: Record<string, string> = {
    metric: '指标',
    metrics: '指标',
    progress: '进度',
    timeline: '时间线',
    ranking: '排行',
    table: '表格',
    comparison: '对比',
    chart: '图表',
    callout: '提示',
    actions: '操作',
    choice: '选择',
    confirm: '确认',
    citations: '引用',
    source: '来源',
    footnotes: '脚注',
    qr: '二维码',
    link: '链接',
    file: '文件',
    gallery: '图片',
    tags: '标签',
    details: '详情',
    artifact: '文件'
}

function openUiLabel(body: string): string {
    const root = renderOpenUi(body).root
    const title = root && 'title' in root && typeof root.title === 'string' ? root.title.trim() : ''
    return title ? `卡片「${title}」` : '卡片'
}

function hapiBlockLabel(body: string): string {
    try {
        const parsed = JSON.parse(body) as { type?: unknown; title?: unknown }
        const label = typeof parsed.type === 'string' ? (HAPI_BLOCK_LABELS[parsed.type] ?? '卡片') : '卡片'
        const title = typeof parsed.title === 'string' ? parsed.title.trim() : ''
        return title ? `${label}「${title}」` : label
    } catch {
        return '卡片'
    }
}

const CLOSED_FENCE = /```(openui|hapi-block)([^\n]*)\n([\s\S]*?)```/g
const OPEN_FENCE = /```(openui|hapi-block)[^\n]*\n([\s\S]*)$/g

function replaceFences(text: string): string {
    return text
        .replace(CLOSED_FENCE, (_match, language: string, _info: string, body: string) =>
            language === 'openui' ? openUiLabel(body) : hapiBlockLabel(body)
        )
        .replace(OPEN_FENCE, (_match, language: string, body: string) =>
            language === 'openui' ? openUiLabel(body) : hapiBlockLabel(body)
        )
}

/** Drop the structured fence bodies a human never reads in a glance. */
export function plainPreviewText(text: string): string {
    if (!text.includes('```')) return text
    return replaceFences(text).replace(/[ \t]+\n/g, '\n').trim()
}
