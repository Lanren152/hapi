package app.hapi.companion.feature.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.test.platform.app.InstrumentationRegistry
import app.hapi.companion.feature.chat.blocks.ZoomableImage
import app.hapi.companion.ui.theme.HapiTheme
import coil.ImageLoader
import java.util.concurrent.atomic.AtomicLong
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 缩放/拖动**不许触发重组**（2026-10-14 曹大人反馈「放大了之后浏览图片很肉」）。
 *
 * 病根有两层，都被这里钉住：
 * 1. `graphicsLayer(scaleX = …)` 的**非 lambda 版**在组合阶段读状态 → 每帧重组；
 * 2. `LaunchedEffect(scale) { … }` 的**键是状态本身** → 键一变就重组整个作用域，
 *    连带 `SubcomposeAsyncImage` 重新子组合、图片请求重算。捏合时每帧一次。
 *
 * 正确姿势：状态只在**绘制阶段**（lambda 版 graphicsLayer）和**协程里**
 * （snapshotFlow / 手势回调）被读，组合阶段一次都不读。
 *
 * 断言方式：用 `CompositionTracer` 数 `ZoomableImage` 在**一次完整捏合**期间重组了几次。
 * 修复前是「每帧一次」（十几次），修好后应当接近 0。
 */
class ImageZoomRecompositionTest {
    @get:Rule val compose = createComposeRule()

    @OptIn(InternalComposeTracingApi::class)
    @Test fun pinchDoesNotRecomposeTheZoomableImage() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val loader = ImageLoader.Builder(context).build()
        val compositions = AtomicLong()
        Composer.setTracer(object : CompositionTracer {
            override fun isTraceInProgress() = true
            override fun traceEventEnd() = Unit
            override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
                if (info.contains("ZoomableImage")) compositions.incrementAndGet()
            }
        })
        try {
            compose.setContent {
                HapiTheme {
                    Box(Modifier.fillMaxSize().testTag("zoom-host")) {
                        // URL 指向一个必然失败的地址：我们只关心**重组次数**，不关心图。
                        ZoomableImage(
                            model = "http://127.0.0.1:1/none.png",
                            imageLoader = loader,
                            contentDescription = "probe",
                            onZoomChanged = {},
                            onLongPress = {},
                        )
                    }
                }
            }
            compose.waitForIdle()

            compositions.set(0)
            compose.onNodeWithTag("zoom-host").performTouchInput {
                pinch(
                    start0 = Offset(centerX - 100f, centerY),
                    end0 = Offset(centerX - 350f, centerY),
                    start1 = Offset(centerX + 100f, centerY),
                    end1 = Offset(centerX + 350f, centerY),
                )
            }
            compose.waitForIdle()

            val count = compositions.get()
            android.util.Log.i("ImgZoom", "pinch recompositions=$count")
            assertTrue(
                "捏合期间 ZoomableImage 重组了 $count 次——缩放又走回组合阶段了，" +
                    "捏合时就是每帧一次重组 + 子组合 + 图片请求重算（会很肉）",
                count <= 1,
            )
        } finally {
            Composer.setTracer(null)
        }
    }
}
