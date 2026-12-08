package app.hapi.companion.feature.notify

import app.hapi.companion.ui.markdown.OpenUiNode
import app.hapi.companion.ui.markdown.renderOpenUi

/**
 * 通知栏、回执摘要这类「一眼」文本：结构化围栏折叠成标签，正文保留。
 *
 * 与 `shared/src/preview.ts` 的 `plainPreviewText` 同构——Hub 已经用那条规则压
 * 原生通知与标题建议，App 本地通知走同一套，否则同一个回答在两条通道里长得不一样。
 * 未闭合的围栏（还在流式输出）也要折叠，不能把半截程序推给人。
 */
internal fun plainPreviewText(text: String): String {
    if (!text.contains("```")) return text
    val collapsed = CLOSED_FENCE.replace(text) { match ->
        fenceLabel(match.groupValues[1], match.groupValues[3])
    }
    val tail = OPEN_FENCE.replace(collapsed) { match ->
        fenceLabel(match.groupValues[1], match.groupValues[2])
    }
    return tail.replace(TRAILING_SPACES, "\n").trim()
}

private val CLOSED_FENCE = Regex("```(openui|hapi-block)([^\\n]*)\\n([\\s\\S]*?)```")
private val OPEN_FENCE = Regex("```(openui|hapi-block)[^\\n]*\\n([\\s\\S]*)$")
private val TRAILING_SPACES = Regex("[ \\t]+\\n")

private fun fenceLabel(language: String, body: String): String =
    if (language == "openui") openUiLabel(body) else hapiBlockLabel(body)

private fun openUiLabel(body: String): String {
    val root = runCatching { renderOpenUi(body).root }.getOrNull()
    val title = ((root as? OpenUiNode.Panel)?.title ?: "").trim()
    return if (title.isEmpty()) "卡片" else "卡片「$title」"
}

/** 与 `shared/src/richBlock.ts` 的类型一一对应；新增类型两边一起补。 */
private val HAPI_BLOCK_LABELS = mapOf(
    "metric" to "指标",
    "metrics" to "指标",
    "progress" to "进度",
    "timeline" to "时间线",
    "ranking" to "排行",
    "table" to "表格",
    "comparison" to "对比",
    "chart" to "图表",
    "callout" to "提示",
    "actions" to "操作",
    "choice" to "选择",
    "confirm" to "确认",
    "citations" to "引用",
    "source" to "来源",
    "footnotes" to "脚注",
    "qr" to "二维码",
    "link" to "链接",
    "file" to "文件",
    "gallery" to "图片",
    "tags" to "标签",
    "details" to "详情",
    "artifact" to "文件",
)

private val BLOCK_TYPE = Regex("\"type\"\\s*:\\s*\"([^\"]+)\"")
private val BLOCK_TITLE = Regex("\"title\"\\s*:\\s*\"([^\"]*)\"")

private fun hapiBlockLabel(body: String): String {
    val type = BLOCK_TYPE.find(body)?.groupValues?.get(1)
    val label = type?.let { HAPI_BLOCK_LABELS[it] } ?: "卡片"
    val title = BLOCK_TITLE.find(body)?.groupValues?.get(1)?.trim().orEmpty()
    return if (title.isEmpty()) label else "$label「$title」"
}
