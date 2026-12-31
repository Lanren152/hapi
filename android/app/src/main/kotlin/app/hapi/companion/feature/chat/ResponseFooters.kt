package app.hapi.companion.feature.chat

import app.hapi.companion.ui.markdown.richBlockCopyText
import app.hapi.protocol.chat.AgentTextBlock
import app.hapi.protocol.chat.ChatBlock
import app.hapi.protocol.chat.CliOutputBlock
import app.hapi.protocol.chat.CodexReview
import app.hapi.protocol.chat.CodexReviewBlock
import app.hapi.protocol.chat.ToolCallBlock
import app.hapi.protocol.chat.ToolGroupBlock
import app.hapi.protocol.chat.VisibleChatBlock

/**
 * 回复尾部动作行的纯数据计算（2026-11-22，A7；上游 `662b4739`）。
 *
 * 本地转录按「回合」聚合（见 `ChatTranscript.groupTranscriptItems`），所以尾部
 * 一行挂在回合最后一片下面：复制正文、详情、最近活动时间都从这一回合的块算。
 */

/**
 * 一段 Agent 回复的复制正文：正文 + assistant 来源的终端输出 + Codex 评审；
 * 推理、工具、事件、用户来源的终端输出都排除（网页 `getAssistantCopyText` 口径）。
 * 各段 trim 后用空行连接；没有可复制内容时返回空串。
 */
internal fun responseCopyText(blocks: List<VisibleChatBlock>): String =
    blocks.asSequence()
        .mapNotNull(::copyablePart)
        .joinToString("\n\n")

private fun copyablePart(block: VisibleChatBlock): String? = when (block) {
    // 对齐网页 getAssistantCopyText：卡片转摘要，图片卡与 Markdown 图片语法不进复制文本。
    is AgentTextBlock -> richBlockCopyText(block.text)
    // 终端输出只有 assistant 来源算回复正文；user 来源是读者自己贴进去的命令。
    is CliOutputBlock -> block.text.takeIf { block.source != "user" }
    is CodexReviewBlock -> formatCodexReviewText(block.review)
    else -> null
}?.trim()?.ifEmpty { null }

/**
 * 最近活动时间：工具「完成」可能晚于消息创建，尾部时间取整轮最大值
 * （网页 `getResponseGroupTimestamps` 口径）。没有任何块时返回 0。
 */
internal fun lastActivityAt(blocks: List<VisibleChatBlock>): Long =
    blocks.maxOfOrNull(::activityTimestamp) ?: 0L

private fun activityTimestamp(block: VisibleChatBlock): Long = when (block) {
    is ToolGroupBlock -> block.tools.fold(block.createdAt) { latest, tool ->
        maxOf(latest, tool.tool.completedAt?.toLong() ?: tool.createdAt)
    }
    is ToolCallBlock -> maxOf(block.createdAt, block.tool.completedAt?.toLong() ?: block.createdAt)
    is ChatBlock -> block.createdAt
}

/** Port of web `formatCodexReviewText` (`assistant-runtime.ts`)：评审卡的纯文本。 */
internal fun formatCodexReviewText(review: CodexReview): String {
    val lines = mutableListOf("Codex review")
    review.overallCorrectness?.takeIf { it.isNotEmpty() }?.let { lines += "Overall: $it" }
    review.overallExplanation?.takeIf { it.isNotEmpty() }?.let { lines += listOf("", it) }
    if (review.findings.isNotEmpty()) {
        lines += listOf("", "Findings:")
        for (finding in review.findings) {
            val priority = finding.priority?.let { "[P${formatNumber(it)}] " }.orEmpty()
            val location = finding.filePath?.takeIf { it.isNotEmpty() }?.let { path ->
                val start = finding.lineStart
                val end = finding.lineEnd
                val range = when {
                    start == null -> ""
                    end != null && end != start -> ":${formatNumber(start)}-${formatNumber(end)}"
                    else -> ":${formatNumber(start)}"
                }
                " ($path$range)"
            }.orEmpty()
            lines += "- $priority${finding.title}$location"
            lines += "  ${finding.body}"
        }
    }
    return lines.joinToString("\n")
}

/** JS number formatting for integral wire doubles (`1.0` → `1`). */
private fun formatNumber(value: Double): String =
    if (value % 1.0 == 0.0 && kotlin.math.abs(value) < 1e15) {
        value.toLong().toString()
    } else {
        value.toString()
    }
