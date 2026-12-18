package app.hapi.companion.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.HapiGlassBackdrop
import app.hapi.companion.ui.theme.hapiLiquidGlass
import app.hapi.companion.ui.theme.spacing

/**
 * V2.1 悬浮玻璃胶囊顶栏（2026-12-13）。
 *
 * 不再用整块渐变遮罩压住页面，改成三颗独立的第二档交互玻璃：
 * 左侧圆形导航钮、中间标题胶囊、右侧动作胶囊。胶囊之间留缝，
 * 背后的天光、星海能从缝里透出来。滚动内容从胶囊后方穿过，
 * 由 20dp 真模糊化开，不再出现压在文字上的重影。
 *
 * 第一颗胶囊自己带状态栏内边距；页面只把它交给 `HapiOverlayScaffold`
 * 的 `topBar`，内容仍按 scaffold 量的高度避让。
 */
@Composable
fun HapiFloatingTopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    navigation: (@Composable () -> Unit)? = null,
    /**
     * 标题胶囊整体替换（聊天页要保留重连按钮与长按改名的语义）。
     * 传了就忽略 [title]/[subtitle] 的文字排版。
     */
    titleContent: (@Composable () -> Unit)? = null,
    /**
     * 无外框居中舞台插槽（V4 聊天顶栏：居中悬浮吉祥物 + 下方双态玻璃胶囊）。
     * 传了之后不套外层 `TopBarCapsule`，由调用方直接排布居中内容。
     */
    centerContent: (@Composable () -> Unit)? = null,
    /** 隐藏标题胶囊（例如二级过程总览页：焦点留给下方 64dp 吉祥物主舞台）。 */
    hideTitleCapsule: Boolean = false,
    /** 右侧动作胶囊；不传就不画——空胶囊会缩成一条细白竖条。 */
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    val haze = LocalHapiPageHazeState.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (navigation != null) {
            TopBarCapsule(
                modifier = Modifier.size(48.dp),
                shape = CircleShape,
                haze = haze,
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { navigation() }
            }
        }
        when {
            centerContent != null -> {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    centerContent()
                }
            }
            hideTitleCapsule -> {
                Box(Modifier.weight(1f))
            }
            else -> {
                val titleShape = RoundedCornerShape(percent = 50)
                TopBarCapsule(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    shape = titleShape,
                    haze = haze,
                    probeName = "顶栏标题胶囊",
                ) {
                    // 只吃宽度、纵向按内容走：这里用 fillMaxSize 会拿到无界高度，胶囊会被撑满整屏。
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (titleContent != null) {
                            titleContent()
                        } else {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (subtitle != null) {
                                    Text(
                                        text = subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        actions?.let { actionContent ->
            val actionShape = RoundedCornerShape(percent = 50)
            TopBarCapsule(
                modifier = Modifier.heightIn(min = 48.dp),
                shape = actionShape,
                haze = haze,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    content = actionContent,
                )
            }
        }
    }
}

/**
 * 顶栏细玻璃胶囊（V4 居中双态舞台下方 28–30dp 状态胶囊）。
 * 收口在 `ui/components/`，复用顶栏玻璃底板与模糊策略，不触碰 `feature/` 红线。
 */
@Composable
fun HapiTopBarThinCapsule(
    modifier: Modifier = Modifier,
    accentTint: androidx.compose.ui.graphics.Color? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val haze = LocalHapiPageHazeState.current
    val shape = RoundedCornerShape(percent = 50)
    TopBarCapsule(
        modifier = modifier.heightIn(min = 28.dp),
        shape = shape,
        haze = haze,
        probeName = "顶栏双态胶囊",
    ) {
        if (accentTint != null) {
            Box(
                Modifier
                    .matchParentSize()
                    .background(accentTint.copy(alpha = 0.14f), shape)
                    .border(0.75.dp, accentTint.copy(alpha = 0.55f), shape),
            )
        }
        Box(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
            content = content,
        )
    }
}

/**
 * 第二档交互玻璃；纸张家族退回 94% 容器色 + 细描边。
 *
 * 2026-12-14：从「给容器加修饰符」改成「底板 + 内容」两层。修饰符版本会把
 * 折射和模糊一起裹到标题文字上，真机第一版标题直接糊成一片。
 */
@Composable
private fun TopBarCapsule(
    modifier: Modifier = Modifier,
    shape: Shape,
    haze: dev.chrisbanes.haze.HazeState?,
    probeName: String? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val glass = MaterialTheme.hapi.glassSurface
    Box(modifier, contentAlignment = Alignment.Center) {
        if (glass == null) {
            Box(
                Modifier
                    .matchParentSize()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, shape)
                    .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, shape),
            )
        } else {
            val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
            // 深色顶栏压在正文上时太透：白字会从胶囊里透出来，标题和消息打架。
            val topFill = if (dark) glass.copy(alpha = maxOf(glass.alpha, 0.55f)) else glass
            if (!dark) {
                // 浅色白玻璃压在浅页上只有沿口会看丢；补一层 V-14 的轻接触影。
                val fill = topFill.compositeOver(MaterialTheme.colorScheme.background)
                Box(
                    Modifier
                        .matchParentSize()
                        .drawWithCache { softShadowTwoLayer(fill = fill, cornerRadius = 22.dp) },
                )
            }
            HapiGlassBackdrop(
                shape = shape,
                lensRadius = 24.dp,
                lensEdge = 7.dp,
                hazeState = haze,
                blurRadius = 20.dp,
                fillOverride = topFill,
                probeName = probeName,
                refract = true,
            )
        }
        content()
    }
}
