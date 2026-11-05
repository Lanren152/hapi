package app.hapi.companion.feature.chat

import app.hapi.protocol.chat.ContextUsage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 上下文用量口径（2026-10-11）。纯函数，与网页端 `StatusBar.tsx` / `modelConfig.ts`
 * 同口径——这里钉住的就是「两端显示同一个数」这件事。
 */
class ContextUsageTest {

    // ---- 分母：flavor × model 的启发式 ----

    @Test fun claudeBudgets() {
        assertEquals(190_000.0, ContextUsage.budgetTokens(null, "claude")!!, 0.0)
        assertEquals(190_000.0, ContextUsage.budgetTokens("sonnet", "claude")!!, 0.0)
        assertEquals(990_000.0, ContextUsage.budgetTokens("sonnet[1m]", "claude")!!, 0.0)
        // Fable 光靠裸 id 就是 1M 窗口（SDK 报的就是这个数）。
        assertEquals(990_000.0, ContextUsage.budgetTokens("fable", "claude")!!, 0.0)
        assertEquals(990_000.0, ContextUsage.budgetTokens("fable[1m]", "claude")!!, 0.0)
        assertEquals(990_000.0, ContextUsage.budgetTokens("claude-fable-5", "claude")!!, 0.0)
        assertEquals(190_000.0, ContextUsage.budgetTokens("claude-opus-5-5", "claude")!!, 0.0)
        // 认不出：不是 preset、也没有 claude- 前缀 → 没有分母。
        assertNull(ContextUsage.budgetTokens("haiku", "claude"))
    }

    @Test fun otherFlavorBudgets() {
        assertEquals(248_400.0, ContextUsage.budgetTokens(null, "codex")!!, 0.0)
        assertEquals(190_000.0, ContextUsage.budgetTokens(null, "pi")!!, 0.0)
        // cursor 从模型串的 [context=…] 里解析；解不出就没有分母。
        assertEquals(118_000.0, ContextUsage.budgetTokens("gpt-5[context=128k]", "cursor")!!, 0.0)
        assertNull(ContextUsage.budgetTokens("gpt-5", "cursor"))
        assertNull(ContextUsage.budgetTokens("sonnet", null))
        assertNull(ContextUsage.budgetTokens("sonnet", "grok"))
    }

    // ---- 百分比 ----

    @Test fun percentagesClampToZeroHundred() {
        assertEquals(44 to 56, ContextUsage.percentages(84_000.0, 190_000.0))
        // 超了按 100 算，剩余不许出现负数。
        assertEquals(100 to 0, ContextUsage.percentages(300_000.0, 190_000.0))
        assertEquals(0 to 100, ContextUsage.percentages(0.0, 190_000.0))
    }

    /** 没有分母 → 不显示百分比（返回 null），调用方退化成只显示 token 数。 */
    @Test fun noBudgetMeansNoPercentage() {
        assertNull(ContextUsage.usedPercent(84_000.0, null))
        assertEquals(44, ContextUsage.usedPercent(84_000.0, 190_000.0))
    }

    @Test fun remainingNeverNegative() {
        assertEquals(106_000.0, ContextUsage.remainingTokens(84_000.0, 190_000.0), 0.0)
        assertEquals(0.0, ContextUsage.remainingTokens(300_000.0, 190_000.0), 0.0)
    }

    // ---- 格式化（与网页 formatTokenCount 逐字一致）----

    @Test fun tokenFormatting() {
        assertEquals("1.0M", ContextUsage.formatTokens(1_000_000.0))
        assertEquals("1.5M", ContextUsage.formatTokens(1_500_000.0))
        assertEquals("84k", ContextUsage.formatTokens(84_000.0))
        assertEquals("2k", ContextUsage.formatTokens(1_500.0))
        assertEquals("1k", ContextUsage.formatTokens(1_000.0))
        assertEquals("999", ContextUsage.formatTokens(999.0))
    }
}
