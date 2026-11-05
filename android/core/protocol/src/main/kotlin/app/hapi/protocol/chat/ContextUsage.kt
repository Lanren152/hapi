package app.hapi.protocol.chat

import app.hapi.protocol.catalog.ClaudeModels
import kotlin.math.roundToInt

/**
 * 上下文用量（2026-10-11）：与网页端 `web/src/components/AssistantChat/StatusBar.tsx`
 * + `web/src/chat/modelConfig.ts` **同口径**的纯计算。两端显示同一个数，规则只写一遍。
 *
 * 分母是**启发式**：优先用消息自带的 `contextWindow`（调用方判断），拿不到才按
 * flavor/model 估。估不出来就返回 null —— 宁可不显示百分比，也不显示一个假的。
 * 一律扣掉 [HEADROOM_TOKENS] 余量：系统提示、工具开销这些隐性 token 会把进度条
 * 顶到 100% 才报警，差一点就误报「快满了」。
 */
object ContextUsage {
    const val HEADROOM_TOKENS = 10_000.0
    const val DEFAULT_CLAUDE_WINDOW = 200_000.0
    const val LARGE_CLAUDE_WINDOW = 1_000_000.0
    /** Codex App Server 的 token-count 事件当前报的窗口。 */
    const val DEFAULT_CODEX_WINDOW = 258_400.0
    /** Pi 支持多provider、窗口不一，200K 是保守默认。 */
    const val DEFAULT_PI_WINDOW = 200_000.0
    const val WARNING_PERCENT = 70
    const val DANGER_PERCENT = 90

    /**
     * 窗口上限（已扣余量）。认不出 flavor/model → null。
     *
     * `contextWindow` 优先级比它高——那是服务端给的实报，调用方要先判。
     */
    fun budgetTokens(model: String?, flavor: String?): Double? {
        val trimmed = model?.trim().orEmpty()
        val window = when (flavor) {
            "codex" -> DEFAULT_CODEX_WINDOW
            "pi" -> DEFAULT_PI_WINDOW
            "cursor" -> trimmed.takeIf { it.isNotEmpty() }?.let(::parseCursorWireContextWindow)
            "claude" -> when {
                trimmed.isEmpty() -> DEFAULT_CLAUDE_WINDOW
                trimmed in ClaudeModels.PRESETS || trimmed.startsWith("claude-") -> {
                    // Fable 光靠裸 id 也是 1M 窗口（SDK 报的就是 1,000,000），
                    // 只认 "[1m]" 后缀会把本地模式的会话算小。
                    val isFable = trimmed == "fable" || trimmed.startsWith("claude-fable")
                    if (trimmed.endsWith("[1m]") || isFable) LARGE_CLAUDE_WINDOW else DEFAULT_CLAUDE_WINDOW
                }
                else -> null
            }
            else -> null
        } ?: return null
        return maxOf(1.0, window - HEADROOM_TOKENS)
    }

    /** 已用/剩余百分比；已用夹在 0–100，剩余 = 100 − 已用。 */
    fun percentages(contextSize: Double, budget: Double): Pair<Int, Int> {
        val used = ((contextSize / budget) * 100).roundToInt().coerceIn(0, 100)
        return used to (100 - used)
    }

    fun usedPercent(contextSize: Double, budget: Double?): Int? =
        budget?.let { percentages(contextSize, it).first }

    /**
     * token 数格式化，与网页 `formatTokenCount` 逐字一致：
     * ≥1M → 一位小数 + M；≥1k → 取整 + k；否则原数。
     */
    fun formatTokens(value: Double): String = when {
        value >= 1_000_000 -> String.format(java.util.Locale.ROOT, "%.1fM", value / 1_000_000)
        value >= 1_000 -> "${(value / 1_000).roundToInt()}k"
        value % 1.0 == 0.0 -> value.toLong().toString()
        else -> value.toString()
    }

    /** 剩余 token（负数按 0 算——超了不该显示"负剩余"）。 */
    fun remainingTokens(contextSize: Double, budget: Double): Double =
        maxOf(0.0, budget - contextSize)

    private val CURSOR_BRACKET = Regex("""\[([^\]]+)]""")
    private val DIGITS = Regex("""(\d+)""")

    /** cursor 的模型串里带 `[context=128k]` 这类方括号参数。 */
    private fun parseCursorWireContextWindow(model: String): Double? {
        val group = CURSOR_BRACKET.find(model)?.groupValues?.get(1) ?: return null
        for (segment in group.split(',')) {
            val part = segment.trim()
            val eq = part.indexOf('=')
            if (eq == -1 || part.take(eq).trim() != "context") continue
            val raw = part.substring(eq + 1).trim().lowercase()
            val digits = DIGITS.find(raw)?.groupValues?.get(1) ?: return null
            val value = digits.toIntOrNull() ?: return null
            if (value <= 0) return null
            return if (raw.endsWith("k")) value * 1000.0 else value.toDouble()
        }
        return null
    }
}
