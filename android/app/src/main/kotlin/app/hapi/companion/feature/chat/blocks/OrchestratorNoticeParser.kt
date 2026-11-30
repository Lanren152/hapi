package app.hapi.companion.feature.chat.blocks

/** 父会话收到的子会话通知类别。 */
internal enum class OrchestratorNoticeKind {
    COMPLETE,
    WAITING_APPROVAL,
    ENDED,
    UNKNOWN,
}

/** 只用于 UI 折叠/读屏的解析结果；原始文本始终独立保留。 */
internal data class OrchestratorNotice(
    val kind: OrchestratorNoticeKind,
    val childName: String?,
    val childId: String?,
    val firstLine: String,
    val summaryPreview: String?,
    val actionable: Boolean,
)

internal const val ORCHESTRATOR_SUMMARY_PREVIEW_CHARS = 80

private val orchestratorHead = Regex("^「(.+?)」\\(([^)]+)\\)")
private val whitespace = Regex("\\s+")

/**
 * 解析 hub 的子会话通知；格式不认识或缺少「名字」(id) 时返回 UNKNOWN，
 * 调用方必须继续展示原始 text。
 */
internal fun parseOrchestratorNotice(text: String): OrchestratorNotice {
    val lines = text.lineSequence().toList()
    val firstLine = lines.firstOrNull().orEmpty()
    val header = firstLine.trim()
    val kind = when {
        header.startsWith("[子会话完成]") -> OrchestratorNoticeKind.COMPLETE
        header.startsWith("[子会话等待授权]") -> OrchestratorNoticeKind.WAITING_APPROVAL
        header.startsWith("[子会话结束]") -> OrchestratorNoticeKind.ENDED
        else -> return unknown(firstLine)
    }
    val prefixEnd = header.indexOf(']') + 1
    if (prefixEnd <= 0) return unknown(firstLine)
    val head = orchestratorHead.find(header.substring(prefixEnd).trim())
        ?: return unknown(firstLine)
    val summaryLine = lines.drop(1).firstOrNull { line ->
        line.trimStart().startsWith("摘要：") ||
            (kind == OrchestratorNoticeKind.WAITING_APPROVAL && line.trimStart().startsWith("requestId："))
    }
    val preview = summaryLine
        ?.substringAfter('：', missingDelimiterValue = "")
        ?.trim()
        ?.let { raw -> whitespace.replace(raw, " ").trim() }
        ?.takeIf { it.isNotEmpty() }
        ?.let { raw ->
            if (raw.length > ORCHESTRATOR_SUMMARY_PREVIEW_CHARS) {
                raw.take(ORCHESTRATOR_SUMMARY_PREVIEW_CHARS) + "…"
            } else {
                raw
            }
        }
    return OrchestratorNotice(
        kind = kind,
        childName = head.groupValues[1],
        childId = head.groupValues[2],
        firstLine = firstLine,
        summaryPreview = preview,
        actionable = kind != OrchestratorNoticeKind.UNKNOWN,
    )
}

private fun unknown(firstLine: String) = OrchestratorNotice(
    kind = OrchestratorNoticeKind.UNKNOWN,
    childName = null,
    childId = null,
    firstLine = firstLine,
    summaryPreview = null,
    actionable = false,
)
