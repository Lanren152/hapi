package app.hapi.companion.feature.chat.blocks

import app.hapi.protocol.chat.UserTextBlock
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** 父会话收到的子会话通知类别。 */
internal enum class OrchestratorNoticeKind {
    COMPLETE,
    WAITING_APPROVAL,
    ENDED,
    UNKNOWN,
}

/** 只用于 UI 折叠/读屏/结构化回执的解析结果；原始文本始终独立保留。 */
internal data class OrchestratorNotice(
    val kind: OrchestratorNoticeKind,
    val childName: String?,
    val childId: String?,
    val firstLine: String,
    val summaryPreview: String?,
    /** 完整摘要正文（用于结构化回执卡片展示）；无摘要时为 null。 */
    val summaryBody: String? = null,
    /** 退出原因或状态附加说明（如「用户结束」）；无括号尾注时为 null。 */
    val statusDetail: String? = null,
    /** 等待授权时的请求 ID（如 req-7）与工具名称。 */
    val requestId: String? = null,
    val toolName: String? = null,
    val actionable: Boolean,
)

internal const val ORCHESTRATOR_SUMMARY_PREVIEW_CHARS = 80

private val orchestratorHead = Regex("^「(.+?)」\\(([^)]+)\\)")
private val whitespace = Regex("\\s+")
private val statusDetailRegex = Regex("[（(]([^）)]+)[）)]")
private val requestIdRegex = Regex("requestId\\s*[：:]\\s*([A-Za-z0-9_.:-]+)")
private val waitingToolRegex = Regex("(?:等(?:待)?你决定|waiting for approval)[：:]\\s*([^。\\n]+)")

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
    val afterPrefix = header.substring(prefixEnd).trim()
    val head = orchestratorHead.find(afterPrefix)
        ?: return unknown(firstLine)
    val tail = afterPrefix.substring(head.range.last + 1).trim()
    val statusDetail = statusDetailRegex.find(tail)?.groupValues?.getOrNull(1)?.trim()
        ?.takeIf { it.isNotEmpty() }
    val toolName = if (kind == OrchestratorNoticeKind.WAITING_APPROVAL) {
        waitingToolRegex.find(tail)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
    } else {
        null
    }
    var requestId: String? = null
    for (line in lines.drop(1)) {
        val m = requestIdRegex.find(line)
        if (m != null) {
            requestId = m.groupValues[1]
            break
        }
    }
    val summaryLine = lines.drop(1).firstOrNull { line ->
        line.trimStart().startsWith("摘要：") ||
            (kind == OrchestratorNoticeKind.WAITING_APPROVAL && line.trimStart().startsWith("requestId："))
    }
    val summaryBody = lines.drop(1).firstOrNull { it.trimStart().startsWith("摘要：") }
        ?.substringAfter('：', missingDelimiterValue = "")
        ?.trim()
        ?.let { raw -> whitespace.replace(raw, " ").trim() }
        ?.takeIf { it.isNotEmpty() }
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
        summaryBody = summaryBody,
        statusDetail = statusDetail,
        requestId = requestId,
        toolName = toolName,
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

/** `meta.sentFrom == "orchestrator"` 判定；meta 是原始 wire JSON。 */
internal fun JsonElement?.isOrchestratorNote(): Boolean {
    val obj = this as? JsonObject ?: return false
    val value = obj["sentFrom"] as? JsonPrimitive ?: return false
    return value.contentOrNull == "orchestrator"
}

/**
 * 可收进「子会话回执册」的终态通知：连续出现时并成一本可翻页的书册。
 * 等待授权必须始终整宽可见，未知格式保留原文兜底，两者都不参与合并。
 */
internal fun UserTextBlock.isDeckableOrchestratorNotice(): Boolean {
    if (!meta.isOrchestratorNote()) return false
    return when (parseOrchestratorNotice(text).kind) {
        OrchestratorNoticeKind.COMPLETE, OrchestratorNoticeKind.ENDED -> true
        else -> false
    }
}
