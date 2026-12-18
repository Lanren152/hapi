package app.hapi.companion.feature.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 底部「收起过程」跟随视口（2026-12-16）：
 *
 * 过程展开后，顶部「过程」折叠行滚出可用视口上方、而它下面还有子行
 * （思考头、思考正文、工具、终端）留在视口内时，底部出现收起整段过程的浮层；
 * 折叠行本身还看得到，或子行都已滚出视口时，不重复显示。
 */
class ProcessCollapseFollowTest {

    private fun foldRow(id: String, top: Int, bottom: Int) = ProcessCollapseRowSpan(
        key = "$id#fold",
        top = top,
        bottom = bottom,
        foldId = id,
        isFoldRow = true,
    )

    private fun child(id: String, key: String, top: Int, bottom: Int) = ProcessCollapseRowSpan(
        key = key,
        top = top,
        bottom = bottom,
        foldId = id,
        isFoldRow = false,
    )

    @Test
    fun `fold row scrolled above with tool rows visible returns fold id`() {
        val result = processCollapseFoldId(
            spans = listOf(
                foldRow("process:r1", -60, -10),
                child("process:r1", "t1", 100, 160),
                child("process:r1", "t2", 170, 230),
            ),
            visibleTop = 0,
            visibleBottom = 900,
        )
        assertEquals("process:r1", result)
    }

    @Test
    fun `fold row visible means no bottom process pill`() {
        val result = processCollapseFoldId(
            spans = listOf(
                foldRow("process:r1", 40, 90),
                child("process:r1", "t1", 100, 160),
            ),
            visibleTop = 0,
            visibleBottom = 900,
        )
        assertNull(result)
    }

    @Test
    fun `thinking body scrolled above while tool rows visible still shows process pill`() {
        val result = processCollapseFoldId(
            spans = listOf(
                foldRow("process:r1", -500, -450),
                child("process:r1", "process:r1#thinking", -440, -390),
                child("process:r1", "process:r1#thinking-r1", -380, -20),
                child("process:r1", "t1", 50, 120),
            ),
            visibleTop = 0,
            visibleBottom = 900,
        )
        assertEquals("process:r1", result)
    }

    @Test
    fun `fold row scrolled above with only header child visible returns fold id`() {
        val result = processCollapseFoldId(
            spans = listOf(
                foldRow("process:r1", -120, -60),
                child("process:r1", "process:r1#thinking", -50, 20),
            ),
            visibleTop = 0,
            visibleBottom = 900,
        )
        assertEquals("process:r1", result)
    }

    @Test
    fun `children scrolled below viewport hide bottom process pill`() {
        val result = processCollapseFoldId(
            spans = listOf(
                foldRow("process:r1", -120, -60),
                child("process:r1", "t1", 930, 1000),
            ),
            visibleTop = 0,
            visibleBottom = 900,
        )
        assertNull(result)
    }

    @Test
    fun `first expanded fold with hidden row and visible child wins`() {
        val result = processCollapseFoldId(
            spans = listOf(
                foldRow("process:a", 90, 140),
                foldRow("process:b", -200, -150),
                child("process:b", "t-b", 300, 700),
                foldRow("process:c", -300, -250),
                child("process:c", "t-c", 700, 760),
            ),
            visibleTop = 0,
            visibleBottom = 900,
        )
        assertEquals("process:b", result)
    }
}
