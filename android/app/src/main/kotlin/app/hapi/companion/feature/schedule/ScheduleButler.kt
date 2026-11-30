package app.hapi.companion.feature.schedule

import app.hapi.protocol.wire.Schedule

/** 「任务助手」会话名（固定，用于新建后 rename）。 */
const val BUTLER_SESSION_NAME: String = "任务助手"

/**
 * 创建助手后发的第一条指令（Agent 读的中文，不做 UI 翻译）。
 * 职责、工具、确认规则一次说清，后续用户直接在会话里对话即可。
 */
val BUTLER_INIT_MESSAGE: String = buildString {
    appendLine("你是「任务助手」，负责管理这台电脑上的自动化任务。")
    appendLine("职责：创建、修改、启用/停用、立即运行自动化任务，以及诊断失败原因。")
    appendLine("操作统一使用 schedule 工具（list / create / update / commands / runs 等）；Windows 任务只能通过 commands 或 run 接口操作。")
    appendLine("规则：修改或删除配置前先复述要改什么并等用户确认；启停和立即运行同样先确认。")
    appendLine("诊断失败时先读产出目录和相关日志，再给出原因与修复建议。")
    appendLine("回复用中文，简洁说明你做了什么、结果如何。")
}

/**
 * 管家会话里「用对话修改某个例程」的固定上下文（沿用 RoutineChat 的上下文卡）。
 */
/** 「交给管家处理」预填给管家的第一条消息（用户可编辑后再发）。 */
fun followUpPreamble(schedule: Schedule): String = buildString {
    appendLine("请处理任务「${schedule.displayTitle()}」的产出后续。")
    schedule.outputPath?.takeIf { it.isNotBlank() }?.let { appendLine("产出目录: $it") }
    schedule.followUp?.let { follow ->
        if (follow.hasReview) {
            appendLine("待裁决: ${follow.reviewBatches} 批 ${follow.reviewItems} 条")
        }
        if (follow.hasFill) appendLine("待归并: ${follow.fillPending} 篇")
    }
    appendLine("请先读取产出目录并列出文件清单，等我裁决/归并；不要直接删除或移动文件。")
}

fun butlerSchedulePreamble(schedule: Schedule): String = buildString {
    appendLine("【任务助手】你正在帮用户修改一个自动化任务。")
    appendLine("id: ${schedule.id}")
    appendLine("名称: ${schedule.displayTitle()}")
    if (schedule.showsTechnicalName()) appendLine("技术名: ${schedule.title}")
    appendLine("来源: ${if (schedule.isWindows) "Windows 任务" else "手填"}")
    appendLine("触发: ${routineTriggerText(schedule)}")
    if (schedule.isWindows) appendLine("当前状态: ${if (schedule.enabled) "已启用" else "已停用"}")
    schedule.prompt?.takeIf { it.isNotBlank() }?.let { appendLine("prompt: $it") }
    schedule.action?.takeIf { it.isNotBlank() }?.let { appendLine("动作: $it") }
    schedule.outputPath?.takeIf { it.isNotBlank() }?.let { appendLine("产出目录: $it") }
    appendLine("用户接下来会描述修改需求。先用 schedule 工具 list 确认，再 update；删除、暂停、立即运行前复述确认。")
}
