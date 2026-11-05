package app.hapi.companion.ui.components

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * D2 点击诊断（临时工具，随设置里的「点击诊断」开关启停）。
 *
 * 背景：真机上部分消息行的复制/工具按钮点击无反应，且**重启 App、关闭读屏都不
 * 恢复**——说明损坏在每次进会话时被确定性重建，而不是运行时的语义树失同步。
 * 为了在真机上（无 adb）直接看到「指尖坐标 → 注册边界 → 点击是否触发」的三方
 * 对照，把三类证据都记进一个屏幕小面板：
 *
 * 1. **TAP**：容器在 [PointerEventPass.Initial]（下潜阶段，先于所有子节点）
 *    观察到的一次轻点，坐标换算为窗口根坐标系，并列出命中的已注册区域；
 * 2. **区域**：消息行、复制按钮、工具摘要行在布局时用 onGloballyPositioned
 *    上报自己的根坐标边界（`probeBounds`）；
 * 3. **FIRE**：复制/工具行的 onClick 真正执行时打点。
 *
 * 判读：
 * - TAP 命中 `copy:xxx` 但没有对应 FIRE → 点击被 LayoutNode 命中测试吞掉
 *   （像素与输入分叉的实锤）；
 * - TAP 命中 `none` 或别的区域 → 指尖坐标与注册边界本身就错位；
 * - 有 FIRE 但界面没反馈 → 问题在剪贴板/系统层，不在命中测试。
 *
 * 面板不注册任何手势，也不进读屏树（invisibleToUser），不会干扰正常操作。
 */
object TapProbe {
    /** 由设置页开关驱动（MainActivity 里同步）。 */
    var enabled: Boolean by mutableStateOf(false)

    /** 屏幕面板展示的最近事件（环形，最多 7 行）。 */
    val lines = mutableStateListOf<String>()

    /** region id -> 根坐标边界。只在主线程读写。 */
    private val regions = HashMap<String, Rect>()

    private val stamp = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    /** 注册一个区域边界（每帧去重，避免无谓写表）。 */
    fun register(id: String, coordinates: LayoutCoordinates) {
        val bounds = coordinates.boundsInRoot()
        if (regions[id] != bounds) regions[id] = bounds
    }

    /** 行集合变化时清空重建（可见节点会在下一次布局时重新上报）。 */
    fun resetRegions() {
        regions.clear()
    }

    /** 命中的区域 id 列表（稳定排序）。 */
    private fun describe(x: Float, y: Float): String {
        val point = Offset(x, y)
        return regions.filterValues { it.contains(point) }.keys.sorted().joinToString(",")
    }

    /**
     * 记录一次轻点。坐标是轻点观察器所在容器（`viewport` 区域）的本地坐标，
     * 用容器自己的根边界换算回根坐标系（Compose 1.8 没有
     * PointerInputChange.positionInRoot）。viewport 缺失时仍用本地坐标近似
     * 做命中标注（仅顶部一条状态栏的误差），不让证据丢失。
     */
    fun recordTap(localX: Float, localY: Float) {
        val viewport = regions["viewport"]
        val (x, y, tag) = if (viewport != null) {
            Triple(viewport.left + localX, viewport.top + localY, "")
        } else {
            Triple(localX, localY, " novp")
        }
        record("TAP(${x.toInt()},${y.toInt()})$tag hit=[${describe(x, y)}]")
    }

    fun record(text: String) {
        val line = "${stamp.format(Date())} $text"
        Log.d("HapiTapProbe", line)
        lines.add(line)
        while (lines.size > 7) lines.removeAt(0)
    }
}

/** 长标识截短，日志/面板可读。 */
internal fun probeShort(id: String?): String =
    id?.takeLast(6) ?: "null"

/** 布局时把自身边界注册进诊断表。开关关闭时零开销。 */
@Composable
fun Modifier.probeBounds(id: String): Modifier {
    if (!TapProbe.enabled) return this
    return onGloballyPositioned { TapProbe.register(id, it) }
}

/**
 * 节点级触摸探针：只有当 Compose 输入管线把事件**命中**到这个节点时才会
 * 收到 down——所以 `TOUCH <id> down` 的有无直接回答「这个按钮在不在命中
 * 路径里」，与任何坐标对照无关。Initial 阶段观察、绝不消费。
 */
@Composable
fun Modifier.probeTouch(id: String): Modifier {
    if (!TapProbe.enabled) return this
    return pointerInput(id) {
        awaitEachGesture {
            val down = awaitPointerEvent(PointerEventPass.Initial)
                .changes.firstOrNull() ?: return@awaitEachGesture
            TapProbe.record("TOUCH $id down")
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull() ?: break
                if (change.changedToUp()) {
                    TapProbe.record("TOUCH $id up")
                    break
                }
            }
        }
    }
}

/** 容器级轻点观察器：Initial 阶段看一眼、绝不消费，不影响任何手势。 */
@Composable
fun Modifier.tapProbeListener(): Modifier {
    if (!TapProbe.enabled) return this
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitPointerEvent(PointerEventPass.Initial)
                .changes.firstOrNull() ?: return@awaitEachGesture
            val downPos = down.position
            var moved = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull() ?: break
                if (!moved && (change.position - downPos).getDistance() >
                    viewConfiguration.touchSlop
                ) {
                    moved = true
                }
                if (change.changedToUp()) {
                    if (!moved) {
                        TapProbe.recordTap(change.position.x, change.position.y)
                    }
                    break
                }
            }
        }
    }
}

/** 诊断小面板：半透明、只读、不注册手势、不进读屏树。 */
@Composable
fun TapProbeOverlay(modifier: Modifier = Modifier) {
    if (!TapProbe.enabled || TapProbe.lines.isEmpty()) return
    Column(
        modifier = modifier
            .semantics { invisibleToUser() }
            .background(Color(0xCC141414), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        TapProbe.lines.forEach { line ->
            Text(
                text = line,
                color = Color(0xFFB9F6CA),
                fontSize = 9.sp,
                lineHeight = 12.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}
