package app.hapi.companion.feature.chat

import androidx.compose.ui.geometry.Offset
import app.hapi.companion.feature.chat.blocks.ZoomTransformState
import app.hapi.companion.feature.chat.blocks.applyGesture
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 图片手势变换（2026-10-14 曹大人实测两条）。
 *
 * 两条的**共同根源**是：指针事件按**未缩放**的节点坐标发过来。
 * 1. 位移不乘倍数 → 越放大越拖不动；
 * 2. 缩放不补锚点偏移 → 只能从图片中心放大。
 */
class ImageZoomTransformTest {

    private val size = 1000

    private fun state(scale: Float = 1f) = ZoomTransformState().apply {
        this.scale = scale
    }

    /** 拖动必须 1:1 跟手——放大之后不管几倍都是。 */
    @Test fun panTracksTheFingerOneToOneAtAnyZoom() {
        // 从 2× 起：1× 时图片正好铺满、没有可拖的余地（下面单独钉）。
        for (zoom in listOf(2f, 3f, 6f)) {
            val s = state(zoom)
            // 事件里收到的是**局部**位移；屏幕上走过的距离是它的 scale 倍。
            s.applyGesture(
                zoomChange = 1f,
                pan = Offset(100f, 50f),
                centroid = Offset.Unspecified,
                width = size,
                height = size,
            )
            // 局部 100px 在 scale 倍下就是屏幕上 100×scale px，位移必须按这个量走。
            // 旧代码直接加 100，放大 6× 时图只走 1/6 —— 就是「肉」。
            assertEquals("scale=$zoom 时横向位移不对", 100f * zoom, s.offsetX, 0.01f)
            assertEquals("scale=$zoom 时纵向位移不对", 50f * zoom, s.offsetY, 0.01f)
        }
    }

    /** 1× 时图片铺满可视区，拖动应当被钉死（否则会拖出一片空白）。 */
    @Test fun panIsPinnedAtOneX() {
        val s = state(1f)
        s.applyGesture(1f, Offset(100f, 50f), Offset.Unspecified, size, size)
        assertEquals(0f, s.offsetX, 0.01f)
        assertEquals(0f, s.offsetY, 0.01f)
    }

    /** 双指中心不在图片中间时，缩放要把那个点钉住（不能从图片中心放大）。 */
    @Test fun zoomAnchorsOnThePinchCentroid() {
        val s = state(1f)
        // 双指中心在 (750, 500)：相对图片中心 (500,500) 偏右 250。
        s.applyGesture(
            zoomChange = 2f,
            pan = Offset.Zero,
            centroid = Offset(750f, 500f),
            width = size,
            height = size,
        )
        assertEquals(2f, s.scale, 0.001f)
        // 锚点补偿 = 偏移量 × (旧倍 - 新倍) = 250 × (1-2) = -250。
        assertEquals("没有把手指底下那块钉住", -250f, s.offsetX, 0.01f)
        assertEquals(0f, s.offsetY, 0.01f)
    }

    /** 在正中心捏合：图片不该被推走。 */
    @Test fun centerPinchDoesNotShiftTheImage() {
        val s = state(1f)
        s.applyGesture(
            zoomChange = 3f,
            pan = Offset.Zero,
            centroid = Offset(500f, 500f),
            width = size,
            height = size,
        )
        assertEquals(0f, s.offsetX, 0.01f)
        assertEquals(0f, s.offsetY, 0.01f)
    }

    @Test fun zoomIsClampedToTheUsableRange() {
        val s = state(1f)
        s.applyGesture(100f, Offset.Zero, Offset.Unspecified, size, size)
        assertEquals(6f, s.scale, 0.001f)
        s.applyGesture(0.001f, Offset.Zero, Offset.Unspecified, size, size)
        assertEquals(1f, s.scale, 0.001f)
    }
}
