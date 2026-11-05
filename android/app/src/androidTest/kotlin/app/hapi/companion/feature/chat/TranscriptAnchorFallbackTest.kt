package app.hapi.companion.feature.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 锚点行消失时的兜底（2026-11-03）。
 *
 * 旧实现取「第一个还活着的行」——那是已加载内容的上边界。读者在中间读，
 * 锚点一被合并（分片塌陷、折进过程行），补偿就把他拽到上面几十行，
 * 表现就是「屏幕一闪，跳到很上面的消息」。
 *
 * 新契约：从锚点原位置往两边找**最近的**幸存行。
 */
class TranscriptAnchorFallbackTest {

    private fun ids(range: IntRange) = range.map { "r$it" }

    @Test
    fun theAnchorItselfSurvives() {
        assertEquals("r50", nearestSurvivingRowId(ids(0..100), 50, ids(0..100)))
    }

    @Test
    fun picksTheNearestNeighborInsteadOfTheFirstSurvivingRow() {
        // 50 被合并掉了；上面 40、下面 95 都还在，应选 40（近），不是 r0。
        val current = listOf("r0", "r40", "r95")
        assertEquals("r40", nearestSurvivingRowId(ids(0..100), 50, current))
    }

    @Test
    fun fallsBackDownwardWhenNothingAboveSurvives() {
        val current = listOf("r95", "r96")
        assertEquals("r95", nearestSurvivingRowId(ids(0..100), 50, current))
    }

    @Test
    fun fallsBackUpwardWhenNothingBelowSurvives() {
        val current = listOf("r10", "r11")
        assertEquals("r11", nearestSurvivingRowId(ids(0..100), 50, current))
    }

    @Test
    fun returnsNullWhenNothingSurvives() {
        assertNull(nearestSurvivingRowId(ids(0..100), 50, listOf("x1", "x2")))
    }

    @Test
    fun clampsAnOutOfRangeOrigin() {
        assertEquals("r0", nearestSurvivingRowId(ids(0..10), 999, listOf("r0")))
        assertEquals("r10", nearestSurvivingRowId(ids(0..10), -5, listOf("r10")))
    }
}
