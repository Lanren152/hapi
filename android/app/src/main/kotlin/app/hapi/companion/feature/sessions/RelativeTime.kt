package app.hapi.companion.feature.sessions

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.hapi.companion.R

/**
 * Compact relative-age label for list rows ("now", "5m", "3h", "2d").
 * Minute granularity is deliberate: it is why sub-minute `activeAt` churn can
 * be dropped as render-irrelevant (`sse.md#keep-alive-noise`).
 *
 * The unit suffixes (m/h/d/w/mo/y) deliberately stay Latin across locales —
 * timestamp-style shorthand, like the web's compact ages; only the sub-minute
 * "now" word localizes (via [localizedRelativeAge]).
 */
fun formatRelativeAge(nowMs: Long, thenMs: Long): String {
    val delta = nowMs - thenMs
    if (delta < 60_000) return "now"
    val minutes = delta / 60_000
    if (minutes < 60) return "${minutes}m"
    val hours = minutes / 60
    if (hours < 24) return "${hours}h"
    val days = hours / 24
    if (days < 7) return "${days}d"
    val weeks = days / 7
    if (weeks < 5) return "${weeks}w"
    val months = days / 30
    if (months < 12) return "${months}mo"
    return "${days / 365}y"
}

/** [formatRelativeAge] against the current clock, with "now" localized. */
@Composable
fun localizedRelativeAge(thenMs: Long): String {
    val raw = formatRelativeAge(System.currentTimeMillis(), thenMs)
    return if (raw == "now") stringResource(R.string.sessions_age_now) else raw
}

/**
 * 读屏用的相对时间（2026-11-10）：视觉上是 `10m` / `3h` 这种紧凑写法，
 * 读屏会念成「十 M」。这里换成完整说法，只在语义里用，视觉不变。
 */
@Composable
fun spokenRelativeAge(thenMs: Long): String {
    val delta = System.currentTimeMillis() - thenMs
    if (delta < 60_000) return stringResource(R.string.sessions_age_now)
    val minutes = delta / 60_000
    return when {
        minutes < 60 -> stringResource(R.string.sessions_age_minutes, minutes)
        minutes < 24 * 60 -> stringResource(R.string.sessions_age_hours, minutes / 60)
        minutes < 7 * 24 * 60 -> {
            val days = (minutes / (24 * 60)).toInt()
            pluralStringResource(R.plurals.sessions_age_days, days, days)
        }
        minutes < 5 * 7 * 24 * 60 ->
            stringResource(R.string.sessions_age_weeks, minutes / (7 * 24 * 60))
        minutes < 365L * 24 * 60 ->
            stringResource(R.string.sessions_age_months, (minutes / (30 * 24 * 60)).coerceAtLeast(1))
        else ->
            stringResource(R.string.sessions_age_years, (minutes / (365L * 24 * 60)).coerceAtLeast(1))
    }
}
