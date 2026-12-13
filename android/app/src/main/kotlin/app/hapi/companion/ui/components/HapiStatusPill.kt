package app.hapi.companion.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapiSemantic
import app.hapi.companion.ui.theme.spacing

/**
 * 状态胶囊的五档语义（2026-11-25）。
 *
 * 从会话列表的 `StatusPill` 抽出；颜色只从语义色和色彩角色取，
 * 业务代码不再自己拼背景/前景。
 */
enum class HapiTone {
    Success,
    Failure,
    Running,
    Attention,
    Neutral,
}

internal data class HapiStatusPillContent(
    val displayText: String,
    val spokenText: String,
    /** 文本里的第一条数字；没有数字时为 null。 */
    val count: Long?,
)

private val CountPattern = Regex("\\d[\\d,]*")

/** 99 以上压成 99+，读屏文本保持原文；0 作为徽标隐藏信号。 */
internal fun hapiStatusPillContent(text: String): HapiStatusPillContent {
    val match = CountPattern.find(text)
        ?: return HapiStatusPillContent(text, text, null)
    val count = match.value.replace(",", "").toLongOrNull()
        ?: return HapiStatusPillContent(text, text, null)
    val displayNumber = if (count > 99) "99+" else match.value
    return HapiStatusPillContent(
        displayText = text.replaceRange(match.range, displayNumber),
        spokenText = text,
        count = count,
    )
}

/**
 * 一眼可见的状态徽章：999 圆角、labelSmall、最多一行。
 *
 * - [HapiTone.Success] / [HapiTone.Running] 用语义绿 + `onPrimary` 字
 *   （当前所有配色里 success/running 与 primary 同值，见 Theme.kt）；
 * - [HapiTone.Failure] 用唯一的红（`hapiSemantic.danger`）+ `onError` 字；
 * - [HapiTone.Attention] 用唯一的橙 + `onAttention` 字；
 * - [HapiTone.Neutral] 用 `surfaceContainerHigh` + `onSurfaceVariant` 字，
 *   并补 0.5dp 细线——中性面压在页面上没有线立不住（DESIGN §4）。
 *
 * 默认最宽 156dp：工具名再长也不许把旁边的标题挤没。
 * 数字超过 99 显示 99+，读屏仍读原文；计数为 0 时缩放淡出。
 */
@Composable
fun HapiStatusPill(
    text: String,
    tone: HapiTone,
    modifier: Modifier = Modifier,
    maxWidth: Dp = 156.dp,
) {
    val colors = MaterialTheme.colorScheme
    val semantic = MaterialTheme.hapiSemantic
    val motionEnabled = ValueAnimator.areAnimatorsEnabled()
    val content = hapiStatusPillContent(text)
    val visible = content.count != 0L
    val background = when (tone) {
        HapiTone.Success -> semantic.success
        HapiTone.Failure -> semantic.danger
        HapiTone.Running -> semantic.running
        HapiTone.Attention -> semantic.attention
        HapiTone.Neutral -> colors.surfaceContainerHigh
    }
    val foreground = when (tone) {
        HapiTone.Success, HapiTone.Running -> colors.onPrimary
        HapiTone.Failure -> colors.onError
        HapiTone.Attention -> semantic.onAttention
        HapiTone.Neutral -> colors.onSurfaceVariant
    }
    val border = if (tone == HapiTone.Neutral) {
        BorderStroke(0.5.dp, colors.outlineVariant)
    } else {
        null
    }

    val pill: @Composable (Modifier) -> Unit = { pillModifier ->
        PillSurface(
            content = content,
            background = background,
            foreground = foreground,
            border = border,
            maxWidth = maxWidth,
            motionEnabled = motionEnabled,
            modifier = pillModifier,
        )
    }

    if (!motionEnabled) {
        if (visible) pill(modifier)
    } else {
        AnimatedVisibility(
            visible = visible,
            modifier = modifier,
            enter = fadeIn(tween(Motion.Quick, easing = Motion.Effects)) +
                scaleIn(
                    animationSpec = Motion.Springs.snappy<Float>(),
                    initialScale = 0.88f,
                ),
            exit = fadeOut(tween(Motion.Quick, easing = Motion.Effects)) +
                scaleOut(
                    animationSpec = Motion.Springs.snappy<Float>(),
                    targetScale = 0.82f,
                ),
        ) {
            pill(Modifier)
        }
    }
}

@Composable
private fun PillSurface(
    content: HapiStatusPillContent,
    background: Color,
    foreground: Color,
    border: BorderStroke?,
    maxWidth: Dp,
    motionEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    PlainSurface(
        color = background,
        contentColor = foreground,
        shape = RoundedCornerShape(999.dp),
        border = border,
        modifier = modifier
            .widthIn(max = maxWidth)
            .animateContentSize(
                animationSpec = if (motionEnabled) {
                    // V2：胶囊伸缩不再用 MediumBouncy，临界之前不做果冻回弹。
                    Motion.Springs.smooth<IntSize>()
                } else {
                    snap<IntSize>()
                },
            ),
    ) {
        // V2 §P1.6：文案切换用 120ms 纯透明度交叉淡化，不再硬跳。
        AnimatedContent(
                targetState = content.displayText,
                transitionSpec = {
                    fadeIn(tween(120)) togetherWith fadeOut(tween(120))
                },
                modifier = Modifier
                    .padding(horizontal = MaterialTheme.spacing.md, vertical = MaterialTheme.spacing.xxs)
                    .clearAndSetSemantics { contentDescription = content.spokenText },
                label = "status-pill-text",
            ) { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
    }
}

/**
 * 语义档位的「点」色：日历任务点、图例等纯色指示用。
 *
 * 中性档返回 `onSurfaceVariant`；它不在 [HapiStatusPill] 里当背景，
 * 因为中性胶囊需要面色而不是文字色。
 */
@Composable
internal fun HapiTone.indicatorColor(): Color {
    val colors = MaterialTheme.colorScheme
    val semantic = MaterialTheme.hapiSemantic
    return when (this) {
        HapiTone.Success -> semantic.success
        HapiTone.Failure -> semantic.danger
        HapiTone.Running -> semantic.running
        HapiTone.Attention -> semantic.attention
        HapiTone.Neutral -> colors.onSurfaceVariant
    }
}
