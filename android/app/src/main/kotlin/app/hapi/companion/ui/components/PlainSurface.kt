package app.hapi.companion.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiGlassRim
import app.hapi.companion.ui.theme.hapiGlassSheen

/**
 * 无障碍安全的「表面」——用来替代 Material3 的 `Surface`。
 *
 * **为什么要替代**：M3 `Surface`（不带 onClick 的那个重载）内部会给容器挂上
 * `Modifier.semantics { isContainer = true }` 和 `Modifier.pointerInput(Unit) {}`。
 * 那个空的手势节点会参与指针/悬停事件的命中链，在 TalkBack 的「触摸探索」下把
 * 悬停事件截在容器这一层，容器里的文字段落于是摸不到、点不着——症状就是「对话
 * 界面部分焦点无法用触摸浏览到」。
 *
 * **为什么不用 `Modifier.clip(shape)`**（2026-10-08 实测）：`clip` 会建立一个
 * 带裁剪路径的 graphicsLayer，而**超大的裁剪层（内容高度约 8000px 以上）会让层
 * 内子节点的命中测试整体失效**——层里的按钮收不到任何指针事件（普通触摸也点不动，
 * 与读屏无关），读屏的节点收集同样走这条路径，于是长消息里的复制按钮直接从语义树
 * 上消失。实测：同样内容 2600 字可点、6000 字不可点；关掉气泡（无裁剪层）后
 * 12000 字也可点。
 *
 * 所以这里只做三件事：按形状**填充**底色（`background(color, shape)`，画出来一样
 * 是圆角，但不建立裁剪层）、按形状描边、把 content color 传给子内容。子内容都有
 * 自己的内边距（≥8dp），不会被圆角切到。容器本身既不注册手势，也不产生语义节点，
 * 焦点因此完全交给内容（markdown 的一个自然段 = 一个焦点）。
 */
@Composable
fun PlainSurface(
    color: Color,
    contentColor: Color = LocalContentColor.current,
    shape: Shape = RectangleShape,
    modifier: Modifier = Modifier,
    border: BorderStroke? = null,
    content: @Composable () -> Unit,
) {
    val glass = MaterialTheme.hapi.glassSurface != null
    // 琉璃深色：底色之上再压一层上下反光罩，沿口默认用玻璃高光边。
    // 仍只走 background/border 的路径绘制，不建裁剪层，不影响命中测试。
    val effectiveBorder = border ?: if (glass) hapiGlassRim() else null
    CompositionLocalProvider(LocalContentColor provides contentColor) {
        Box(
            modifier = modifier
                .background(color, shape)
                .hapiGlassSheen(shape)
                .then(if (effectiveBorder != null) Modifier.border(effectiveBorder, shape) else Modifier),
            propagateMinConstraints = true,
        ) {
            content()
        }
    }
}
