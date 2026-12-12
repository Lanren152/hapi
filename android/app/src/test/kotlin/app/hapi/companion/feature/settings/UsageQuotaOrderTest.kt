package app.hapi.companion.feature.settings

import app.hapi.protocol.wire.ProviderUsageWindow
import org.junit.Assert.assertEquals
import org.junit.Test

class UsageQuotaOrderTest {

    @Test
    fun `window order runs monthly then weekly then five hour`() {
        val groups = quotaWindowGroups(
            listOf(
                ProviderUsageWindow(id = "5h", label = "5 小时"),
                ProviderUsageWindow(id = "monthly", label = "本月"),
                ProviderUsageWindow(id = "weekly", label = "本周"),
            ),
        )
        assertEquals(1, groups.size)
        assertEquals(
            listOf("本月", "本周", "5 小时"),
            groups.single().windows.map { it.label },
        )
    }

    @Test
    fun `unknown windows sort after known periods`() {
        val groups = quotaWindowGroups(
            listOf(
                ProviderUsageWindow(id = "balance", label = "余额"),
                ProviderUsageWindow(id = "rolling", label = "5 小时"),
            ),
        )
        assertEquals(
            listOf("5 小时", "余额"),
            groups.single().windows.map { it.label },
        )
    }

    @Test
    fun `antigravity splits per model and keeps the same period order`() {
        val groups = quotaWindowGroups(
            listOf(
                ProviderUsageWindow(id = "gemini:5h", label = "Gemini 5 小时"),
                ProviderUsageWindow(id = "claude/gpt:5h", label = "Claude/GPT 5 小时"),
                ProviderUsageWindow(id = "gemini:weekly", label = "Gemini 本周"),
                ProviderUsageWindow(id = "claude/gpt:weekly", label = "Claude/GPT 本周"),
            ),
        )
        assertEquals(listOf("Gemini", "Claude/GPT"), groups.map { it.model })
        assertEquals(
            listOf("Gemini 本周", "Gemini 5 小时"),
            groups[0].windows.map { it.label },
        )
        assertEquals(
            listOf("Claude/GPT 本周", "Claude/GPT 5 小时"),
            groups[1].windows.map { it.label },
        )
    }

    @Test
    fun `cell title drops the model prefix only when the id carries one`() {
        assertEquals(
            "本周",
            quotaWindowTitle(ProviderUsageWindow(id = "gemini:weekly", label = "Gemini 本周")),
        )
        assertEquals(
            "余额",
            quotaWindowTitle(ProviderUsageWindow(id = "balance", label = "余额")),
        )
    }

    @Test
    fun `tightest window is the lowest remaining percent`() {
        val windows = listOf(
            ProviderUsageWindow(id = "monthly", label = "本月", remainingPercent = 12.0),
            ProviderUsageWindow(id = "weekly", label = "本周", remainingPercent = 55.0),
            ProviderUsageWindow(id = "5h", label = "5 小时", remainingPercent = 40.0),
        )
        assertEquals("monthly", quotaTightestWindow(windows)?.id)
    }

    @Test
    fun `tightest tie goes to the longer period`() {
        val windows = listOf(
            ProviderUsageWindow(id = "5h", label = "5 小时", remainingPercent = 12.0),
            ProviderUsageWindow(id = "monthly", label = "本月", remainingPercent = 12.0),
        )
        assertEquals("monthly", quotaTightestWindow(windows)?.id)
    }

    @Test
    fun `tightest falls back to the first window when nothing reports a percent`() {
        val windows = listOf(
            ProviderUsageWindow(id = "balance", label = "余额", remainingText = "—"),
        )
        assertEquals("balance", quotaTightestWindow(windows)?.id)
    }
}
