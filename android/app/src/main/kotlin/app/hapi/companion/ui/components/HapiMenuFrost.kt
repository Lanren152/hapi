package app.hapi.companion.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.Rect as AndroidRect
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.PixelCopy
import android.graphics.RenderNode
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.theme.hapiGrainBrush
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * 菜单面板自己的磨砂玻璃（2026-12-07）。
 *
 * 菜单是独立 Popup 窗口，Compose 的 Haze 采样不到同窗页面，所以打开时用
 * PixelCopy 抓主窗口、只裁菜单矩形（多留一圈给模糊扩散），再用 RenderNode
 * 的 RenderEffect 做真高斯模糊；API 31 以下退回多级缩小近似。页面其余部分
 * 保持清晰。抓图、裁切、缩放全在后台线程，避免和入场动画抢主线程。
 */
@Composable
fun Modifier.hapiMenuFrost(
    radius: Dp,
    tint: Color,
    dark: Boolean,
): Modifier {
    val view = LocalView.current
    val density = LocalDensity.current
    val radiusPx = with(density) { radius.toPx() }
    val padPx = (radiusPx * 2f + with(density) { 8.dp.toPx() }).toInt()

    var backdrop by remember { mutableStateOf<FrostBackdrop?>(null) }
    var screenRect by remember { mutableStateOf<AndroidRect?>(null) }
    var captured by remember { mutableStateOf<AndroidRect?>(null) }

    val worker = remember { HandlerThread("hapi-menu-frost").apply { start() } }
    val workerHandler = remember(worker) { Handler(worker.looper) }
    DisposableEffect(worker) { onDispose { worker.quitSafely() } }

    val positioner = Modifier.onGloballyPositioned { coords ->
        // positionOnScreen 已包含 Popup 窗口位移，和 PixelCopy 的屏幕像素对齐。
        val origin = coords.positionOnScreen()
        screenRect = AndroidRect(
            origin.x.roundToInt(),
            origin.y.roundToInt(),
            (origin.x + coords.size.width).roundToInt(),
            (origin.y + coords.size.height).roundToInt(),
        )
    }

    LaunchedEffect(screenRect, view) {
        val rect = screenRect ?: return@LaunchedEffect
        if (backdrop != null || captured == rect) return@LaunchedEffect
        // 入场动画期间窗口位置还在变；模糊半径大，几十像素的位移看不出来，
        // 早一点抓，磨砂底尽量在第一帧入场时就到位。
        delay(40)
        if (screenRect != rect) return@LaunchedEffect
        val window = view.context.findActivity()?.window ?: return@LaunchedEffect
        val decor = window.decorView
        val width = decor.width
        val height = decor.height
        if (width <= 0 || height <= 0) return@LaunchedEffect

        workerHandler.post {
            val full = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            PixelCopy.request(
                window,
                full,
                { result ->
                    if (result == PixelCopy.SUCCESS) {
                        val built = if (Build.VERSION.SDK_INT >= 31) {
                            val inflated = AndroidRect(
                                rect.left - padPx,
                                rect.top - padPx,
                                rect.right + padPx,
                                rect.bottom + padPx,
                            ).apply { intersect(0, 0, width, height) }
                            val padLeft = (rect.left - inflated.left).coerceAtLeast(0)
                            val padTop = (rect.top - inflated.top).coerceAtLeast(0)
                            val crop = Bitmap.createBitmap(
                                full,
                                inflated.left,
                                inflated.top,
                                inflated.width(),
                                inflated.height(),
                            )
                            val node = buildBlurredNode(crop, radiusPx)
                            crop.recycle()
                            node
                                ?.copy(offsetX = padLeft, offsetY = padTop)
                        } else {
                            val crop = Bitmap.createBitmap(
                                full,
                                rect.left,
                                rect.top,
                                rect.width(),
                                rect.height(),
                            )
                            buildScaledFallback(crop)
                        }
                        if (built != null) {
                            Handler(Looper.getMainLooper()).post {
                                backdrop = built
                                captured = rect
                            }
                        }
                    }
                    full.recycle()
                },
                workerHandler,
            )
        }
    }

    val rim = if (dark) {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.55f),
                Color.White.copy(alpha = 0.22f),
                Color.White.copy(alpha = 0.10f),
            ),
        )
    } else {
        Brush.verticalGradient(
            listOf(
                Color.White,
                Color.White.copy(alpha = 0.60f),
                Color.Black.copy(alpha = 0.08f),
            ),
        )
    }

    return this
        .clip(RoundedCornerShape(radius))
        .then(positioner)
        .drawBehind {
            when (val frost = backdrop) {
                is FrostBackdrop.Node -> {
                    drawIntoCanvas { canvas ->
                        canvas.nativeCanvas.save()
                        canvas.nativeCanvas.translate(
                            -frost.offsetX.toFloat(),
                            -frost.offsetY.toFloat(),
                        )
                        canvas.nativeCanvas.drawRenderNode(frost.node)
                        canvas.nativeCanvas.restore()
                    }
                }
                is FrostBackdrop.Image -> {
                    drawImage(
                        image = frost.image,
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                        filterQuality = FilterQuality.Medium,
                    )
                }
                null -> Unit
            }
            drawRect(color = tint)
            val sheenHeight = 56.dp.toPx()
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (dark) 0.10f else 0.40f),
                        Color.Transparent,
                    ),
                    startY = 0f,
                    endY = sheenHeight,
                ),
                size = Size(size.width, sheenHeight),
            )
            drawRect(brush = hapiGrainBrush(), alpha = 0.03f)
            val strokeWidth = 0.8.dp.toPx()
            val corner = radius.toPx()
            drawRoundRect(
                brush = rim,
                topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f),
                size = Size(size.width - strokeWidth, size.height - strokeWidth),
                cornerRadius = CornerRadius(corner, corner),
                style = Stroke(width = strokeWidth),
            )
        }
}

/** 已经准备好的磨砂底：真模糊节点或降级位图。 */
private sealed interface FrostBackdrop {
    val offsetX: Int
    val offsetY: Int

    fun copy(offsetX: Int, offsetY: Int): FrostBackdrop

    class Node(
        val node: RenderNode,
        override val offsetX: Int,
        override val offsetY: Int,
    ) : FrostBackdrop {
        override fun copy(offsetX: Int, offsetY: Int): FrostBackdrop =
            Node(node, offsetX, offsetY)
    }

    class Image(
        val image: ImageBitmap,
        override val offsetX: Int,
        override val offsetY: Int,
    ) : FrostBackdrop {
        override fun copy(offsetX: Int, offsetY: Int): FrostBackdrop =
            Image(image, offsetX, offsetY)
    }
}

@androidx.annotation.RequiresApi(31)
private fun buildBlurredNode(bitmap: Bitmap, radiusPx: Float): FrostBackdrop.Node {
    val node = RenderNode("hapi-menu-frost")
    node.setPosition(0, 0, bitmap.width, bitmap.height)
    val canvas = node.beginRecording(bitmap.width, bitmap.height)
    canvas.drawBitmap(bitmap, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
    node.endRecording()
    node.setRenderEffect(
        RenderEffect.createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP),
    )
    return FrostBackdrop.Node(node, 0, 0)
}

private fun buildScaledFallback(bitmap: Bitmap): FrostBackdrop.Image {
    // API 31 以下没有 RenderEffect：分三级缩小再放大，比一次 1/10 平滑。
    var current = bitmap
    repeat(3) {
        val next = Bitmap.createScaledBitmap(
            current,
            max(1, current.width / 2),
            max(1, current.height / 2),
            true,
        )
        if (next !== current) current.recycle()
        current = next
    }
    return FrostBackdrop.Image(current.asImageBitmap(), 0, 0)
}

internal fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}
