package app.hapi.companion.feature.schedule

import app.hapi.protocol.wire.Schedule

/**
 * 内置「大白话」名称（技术名 → 用户语言），2026-11-24。
 *
 * 展示优先级：用户 alias → 这张映射表 → description → 技术名。
 * 映射只覆盖曹大人机器上的真实任务；未知任务自然落回 description / 技术名。
 * 这是数据而不是 UI 文案，随任务新增维护，不做三语翻译。
 */
val BUILTIN_SCHEDULE_NAMES: Map<String, String> = mapOf(
    "HAPI Guard" to "HAPI 守护",
    "DouyinMonitor" to "抖音新作品抓取",
    "CoverAIDaily" to "CoverAI 新视频入库",
    "LinyiAIGCDaily" to "林逸 AIGC 新视频入库",
    "StockDailyPipeline" to "股票每日流水线",
    "StockFastScanDaily" to "股票快速扫描",
    "StockWeeklyScan" to "股票周度扫描",
    "StockWeeklyReport" to "股票周报",
    "StockSlowScanMonthly" to "股票月度慢扫",
    "StockMonthlyReport" to "股票月报",
    "WeeklyDiskPrune" to "每周磁盘清理",
    "pi-auto-allow-remote-debugging" to "远程调试自动放行",
    "Skill08DailyRun" to "Skill08 早间作战室",
    "体态视频服务" to "体态视频检索服务",
    "Happy Daemon" to "Happy 远程会话守护",
    "FLT Guard" to "FLT 守护",
    "OpenClaw Gateway" to "OpenClaw 网关",
    "cc-connect" to "中医学习连接服务",
    "CodexBridge-Weixin" to "微信桥服务",
    "StockWeb8091" to "股票网页服务",
    "SoftLandingCreativeManagementTask" to "软着陆创意管理",
)

/** 标题展示：alias → 内置映射 → description → 技术名。 */
fun Schedule.displayTitle(): String =
    alias?.takeIf { it.isNotBlank() }
        ?: BUILTIN_SCHEDULE_NAMES[title]
        ?: description?.takeIf { it.isNotBlank() }
        ?: title

/** 技术名是否值得在副标题/详情里另行展示。 */
fun Schedule.showsTechnicalName(): Boolean = displayTitle() != title
