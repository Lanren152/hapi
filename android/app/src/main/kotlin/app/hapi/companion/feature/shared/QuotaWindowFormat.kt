package app.hapi.companion.feature.shared

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.spacing
import app.hapi.protocol.wire.ProviderUsageWindow
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** 配额低于这个百分比转红（其余一律蓝）。 */
internal const val LOW_QUOTA_PERCENT = 15.0

/**
 * 一个额度窗口：名字 + 距重置时间同排，下面一条配额条，百分比靠右。
 * 会话配置面板和用量统计共用这一份，避免两处样式慢慢走散。
 *
 * 2026-12-12 去掉了第二条绿色的「距离重置」时间条：三条窗口乘三张卡就是十八条
 * 彩色条，一屏读成两道互相矛盾的进度。时间改由倒计时前面的小表盘表示（曹大人
 * 提的圆环）：形状和配额条分开，颜色也不抢——蓝条=额度，灰环=时间。
 * 当天再按曹大人的排法收成两行：标题后面空一格跟倒计时，进度条垫底。
 * 每个窗口少一行，卡片短一截，读的顺序也顺：是什么 → 什么时候重置 → 还剩多少。
 */
@Composable
internal fun QuotaWindowProgress(
    window: ProviderUsageWindow,
    modifier: Modifier = Modifier,
) {
    val percent = window.remainingPercent
    val now = rememberMinuteClock()
    val reset = resetCountdown(window.resetsAt, now)
    val timeFraction = resetTimeFraction(window.id, window.resetsAt, now)
    val depleted = percent != null && percent < LOW_QUOTA_PERCENT
    val quotaColor = if (depleted) MaterialTheme.colorScheme.error else MaterialTheme.hapi.progress
    val percentText = percent?.let { "${it.roundToInt()}%" } ?: window.remainingText ?: "—"
    val spoken = buildList {
        add(window.label)
        add(if (percent != null) "剩余 $percentText" else percentText)
        reset?.let(::add)
    }.joinToString("，")
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clearAndSetSemantics { contentDescription = spoken },
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = window.label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (reset != null) {
                Spacer(Modifier.width(MaterialTheme.spacing.lg))
                if (timeFraction != null) {
                    ResetDial(fraction = timeFraction)
                    Spacer(Modifier.width(5.dp))
                }
                Text(
                    text = reset,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.hapi.hint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = percentText,
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = if (depleted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (percent != null) {
            Spacer(Modifier.height(7.dp))
            // 自绘 6dp 圆角条：不用 LinearProgressIndicator，避免它自带的
            // 端点圆点和轨道读成「第二条进度条」（2026-12-06 曹大人报）。
            // 只画已用进度，不铺底轨容器。
            val fraction = (percent.coerceIn(0.0, 100.0) / 100.0).toFloat()
            QuotaBar(
                fraction = fraction,
                color = quotaColor,
                // 0% 没有填充段，留一条浅红槽，别让这一行看起来像少画了一条。
                trackColor = if (fraction <= 0f) MaterialTheme.colorScheme.errorContainer else null,
            )
            // 条是窗口的底边：给下一个窗口的标题留出比条内间距更大的空隙。
            Spacer(Modifier.height(MaterialTheme.spacing.sm))
        }
    }
}

/**
 * 距重置的小表盘：环满 = 刚重置，环空 = 马上重置。16dp、1.5dp 描边，
 * 只做形状提示，读屏不念（整行由父级 clearAndSetSemantics 一次读完）。
 */
@Composable
private fun ResetDial(fraction: Float) {
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    val arc = MaterialTheme.hapi.hint
    Canvas(modifier = Modifier.size(16.dp)) {
        val stroke = 1.5.dp.toPx()
        val inset = stroke / 2f
        val arcSize = Size(size.width - stroke, size.height - stroke)
        drawArc(
            color = track,
            startAngle = -90f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = stroke),
        )
        val sweep = 360f * fraction.coerceIn(0f, 1f)
        if (sweep > 0f) {
            drawArc(
                color = arc,
                startAngle = -90f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
    }
}

/** 自绘的 6dp 圆角条，只画填充段；trackColor 只在空槽（0%）时铺。 */
@Composable
private fun QuotaBar(fraction: Float, color: Color, trackColor: Color? = null) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .then(if (trackColor != null) Modifier.background(trackColor) else Modifier),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .fillMaxHeight()
                .background(color),
        )
    }
}

/** 额度面板里每 30 秒走一次，重置倒计时不会停在打开那一刻。 */
@Composable
internal fun rememberMinuteClock(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }
    return now
}

private fun parseResetInstant(resetsAt: String?): java.time.Instant? {
    val iso = resetsAt?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return runCatching { java.time.Instant.parse(iso) }
        .recoverCatching { java.time.OffsetDateTime.parse(iso).toInstant() }
        .getOrNull()
}

/** `resetsAt` 是 ISO 时间；解析不了就不显示，别猜。 */
internal fun resetCountdown(resetsAt: String?, now: Long): String? {
    val instant = parseResetInstant(resetsAt) ?: return null
    val minutes = (instant.toEpochMilli() - now) / 60_000
    if (minutes <= 0) return "即将重置"
    if (minutes < 60) return "$minutes 分钟后重置"
    val hours = minutes / 60
    if (hours < 24) {
        val rest = minutes % 60
        return if (rest == 0L) "$hours 小时后重置" else "$hours 小时 $rest 分钟后重置"
    }
    val days = hours / 24
    val restHours = hours % 24
    return if (restHours == 0L) "$days 天后重置" else "$days 天 $restHours 小时后重置"
}

/**
 * 距离重置还剩多少比例（1 = 刚重置，0 = 马上重置），喂给倒计时前的小表盘。
 * provider 只给重置时刻，窗口长度按类型反推：rolling/5h 五小时、weekly 七天、
 * monthly 三十天滚动。类型不认识或时间解析失败就返回 null，宁可不画。
 */
internal fun resetTimeFraction(windowId: String, resetsAt: String?, now: Long): Float? {
    val period = when (windowId.substringAfterLast(':')) {
        "rolling", "5h" -> 5 * 60 * 60_000L
        "weekly" -> 7 * 24 * 60 * 60_000L
        "monthly" -> 30 * 24 * 60 * 60_000L
        else -> return null
    }
    val resetAt = parseResetInstant(resetsAt)?.toEpochMilli() ?: return null
    val remaining = (resetAt - now).coerceIn(0L, period)
    return remaining.toFloat() / period.toFloat()
}
