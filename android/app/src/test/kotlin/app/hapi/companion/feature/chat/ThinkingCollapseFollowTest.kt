package app.hapi.companion.feature.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 底部「收起思考」跟随视口（2026-12-16）：
 *
 * 思考正文行在可用视口内可见、而它顶部头行（带收起按钮）已经滚出可用视口上方时，
 * 底部才出现收起浮层；头行还看得到或思考正文已滚出视口时，不重复显示。
 */
class ThinkingCollapseFollowTest {

    private fun span(key: String, top: Int, bottom: Int) = ThinkingCollapseRowSpan(key, top, bottom)

    @Test
    fun `header visible means no bottom collapse pill`() {
        val result = thinkingCollapseFoldId(
            spans = listOf(
                span("process:r1#fold", 100, 140),
                span("process:r1#thinking", 140, 190),
                span("process:r1#thinking-r1", 190, 400),
            ),
            visibleTop = 90,
            visibleBottom = 900,
        )
        assertNull(result)
    }

    @Test
    fun `header scrolled above while thinking body stays visible returns fold id`() {
        val result = thinkingCollapseFoldId(
            spans = listOf(
                span("process:r1#thinking", 40, 95),
                span("process:r1#thinking-r1", 300, 700),
            ),
            visibleTop = 96,
            visibleBottom = 900,
        )
        assertEquals("process:r1", result)
    }

    @Test
    fun `thinking body scrolled below viewport hides bottom pill`() {
        val result = thinkingCollapseFoldId(
            spans = listOf(
                span("process:r1#thinking", 10, 50),
                span("process:r1#thinking-r1", 920, 1200),
            ),
            visibleTop = 96,
            visibleBottom = 900,
        )
        assertNull(result)
    }

    @Test
    fun `partially visible header still counts as visible`() {
        val result = thinkingCollapseFoldId(
            spans = listOf(
                span("process:r1#thinking", 80, 130),
                span("process:r1#thinking-r1", 130, 500),
            ),
            visibleTop = 96,
            visibleBottom = 900,
        )
        assertNull(result)
    }

    @Test
    fun `first revealed fold with hidden header wins and unrelated keys are ignored`() {
        val result = thinkingCollapseFoldId(
            spans = listOf(
                span("chat-history-control", 0, 30),
                span("process:a#thinking", 100, 140),
                span("process:a#thinking-a1", 140, 180),
                span("process:b#thinking", -60, -10),
                span("process:b#thinking-b1", 300, 700),
                span("t1", 700, 760),
            ),
            visibleTop = 90,
            visibleBottom = 900,
        )
        assertEquals("process:b", result)
    }
}
