package app.hapi.companion.feature.chat.composer

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.input.TextFieldValue

/** 纯规则：拖拽且文本没变时拒绝 selection；打字/粘贴/点击都接受。 */
internal fun shouldAcceptCursorSelection(
    dragging: Boolean,
    previousText: String,
    nextText: String,
): Boolean = !dragging || previousText != nextText

internal class CursorDragGuardState {
    var enabled by mutableStateOf(true)
        internal set
    var dragging by mutableStateOf(false)
        internal set

    fun filter(previous: TextFieldValue, next: TextFieldValue): TextFieldValue =
        if (shouldAcceptCursorSelection(dragging, previous.text, next.text)) next else previous
}

/**
 * 保护常驻：只过滤指针拖动引起的 selection 变化，不消费事件。
 * TalkBack 的光标/选区无障碍动作没有 dragging 标记，仍按原值通过。
 */
@Composable
internal fun rememberCursorDragGuard(): CursorDragGuardState = remember { CursorDragGuardState() }

/** 只在 Initial 观察手势，不消费事件；Main 里仍由 BasicTextField 正常处理点击/菜单。 */
internal fun Modifier.cursorDragGuard(state: CursorDragGuardState): Modifier =
    if (!state.enabled) this else pointerInput(state.enabled) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            state.dragging = false
            var dragging = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change == null) {
                    state.dragging = false
                    return@awaitEachGesture
                }
                if (!dragging && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                    dragging = true
                    state.dragging = true
                }
                if (change.changedToUpIgnoreConsumed() || !change.pressed) {
                    // 保持 dragging=true 让 BasicTextField 在 Main 收到的最后一次 selection
                    // 变化也被过滤；Final 再复位，下一次点击正常定位。
                    awaitPointerEvent(PointerEventPass.Final)
                    state.dragging = false
                    return@awaitEachGesture
                }
            }
        }
    }
