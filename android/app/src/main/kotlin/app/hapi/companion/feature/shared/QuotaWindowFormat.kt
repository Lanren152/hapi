package app.hapi.companion.feature.shared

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.theme.hapi
import app.hapi.protocol.wire.ProviderUsageWindow
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** 配额低于这个百分比转红（其余一律蓝）。 */
internal const val LOW_QUOTA_PERCENT = 15.0

/**
 * 一个额度窗口：名字 + 剩余百分比 + 配额条 + 蓝色时间条 + 距重置时间。
 * 会话配置面板和用量统计共用这一份，避免两处样式慢慢走散。
 * 两条各管一件事：主色条是「还剩多少额度」，等粗的淡蓝条是「距离重置还有多久」。
 * 读屏整行一次读完。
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
                modifier = Modifier.weight(1f),
            )
            Text(
                text = percentText,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (depleted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (percent != null) {
            Spacer(Modifier.height(6.dp))
            // 自绘 6dp 圆角条：不用 LinearProgressIndicator，避免它自带的
            // 端点圆点和轨道读成「第二条进度条」（2026-12-06 曹大人报）。
            QuotaBar(
                fraction = (percent.coerceIn(0.0, 100.0) / 100.0).toFloat(),
                color = quotaColor,
                track = MaterialTheme.hapi.divider,
            )
        }
        if (timeFraction != null) {
            Spacer(Modifier.height(5.dp))
            // 时间和额度等粗（6dp），只靠深浅区分；时间条不画整条轨道，
            // 只剩「还有多久」这一段，不再叠一条满宽的空条。
            QuotaBar(
                fraction = timeFraction,
                color = MaterialTheme.hapi.progress.copy(alpha = 0.45f),
                track = null,
            )
        }
        if (reset != null) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = reset,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.hapi.hint,
            )
        }
    }
}

/** 自绘的 6dp 圆角条，无端点圆点；track 传 null 就只画填充段。 */
@Composable
private fun QuotaBar(fraction: Float, color: Color, track: Color?) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(track ?: Color.Transparent),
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
 * 距离重置还剩多少比例（1 = 刚重置，0 = 马上重置）。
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
