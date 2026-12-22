package app.hapi.companion.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.ui.theme.hapi
import java.text.DateFormatSymbols
import java.util.Calendar
import java.util.Locale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role

/** 日历里的一天。[hasMessages] 为假时画成灰暗的、不可点。 */
internal data class CalendarDay(
    val dayOfMonth: Int,
    val dayKey: String,
    val count: Int,
    val isToday: Boolean,
) {
    val hasMessages: Boolean get() = count > 0
}

/** 一个月的格子：`weeks` 每行 7 格，月首/月末的空位是 null。 */
internal data class CalendarMonth(
    val year: Int,
    val month: Int,
    val weeks: List<List<CalendarDay?>>,
) {
    val header: String get() = "$year 年 $month 月"
}

/**
 * 拼一个月的格子（2026-10-18，按微信「按日期查找」的做法）。
 *
 * 一周从**周日**起（与参考截图一致），首日前的空位补 null，末尾补到整周。
 */
internal fun buildMonth(
    year: Int,
    month: Int,
    counts: Map<String, Int>,
    todayKey: String,
): CalendarMonth {
    val cal = Calendar.getInstance().apply {
        clear()
        set(year, month - 1, 1)
    }
    val leading = cal.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY
    val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    val cells = mutableListOf<CalendarDay?>()
    repeat(leading) { cells += null }
    for (day in 1..daysInMonth) {
        val key = dayKeyOf(year, month, day)
        cells += CalendarDay(
            dayOfMonth = day,
            dayKey = key,
            count = counts[key] ?: 0,
            isToday = key == todayKey,
        )
    }
    while (cells.size % 7 != 0) cells += null
    return CalendarMonth(year = year, month = month, weeks = cells.chunked(7))
}

/** `yyyy-MM-dd`，与 [dayKeyOf] 同一口径。 */
internal fun dayKeyOf(year: Int, month: Int, day: Int): String =
    String.format(Locale.ROOT, "%04d-%02d-%02d", year, month, day)

/**
 * 从最早一条消息的月份排到本月（老的在上，跟参考截图一致）。
 * 没有消息的月份不铺——翻历史不需要路过空白月。
 */
internal fun calendarMonths(
    counts: Map<String, Int>,
    nowMs: Long = System.currentTimeMillis(),
): List<CalendarMonth> {
    val todayKey = dayKeyOf(nowMs)
    val now = Calendar.getInstance().apply { timeInMillis = nowMs }
    val oldest = counts.keys.minOrNull() ?: return emptyList()
    val parts = oldest.split('-')
    if (parts.size != 3) return emptyList()
    var year = parts[0].toIntOrNull() ?: return emptyList()
    var month = parts[1].toIntOrNull() ?: return emptyList()
    val endYear = now.get(Calendar.YEAR)
    val endMonth = now.get(Calendar.MONTH) + 1
    val out = mutableListOf<CalendarMonth>()
    while (year < endYear || (year == endYear && month <= endMonth)) {
        out += buildMonth(year, month, counts, todayKey)
        month += 1
        if (month > 12) {
            month = 1
            year += 1
        }
    }
    return out
}

/** 「今天」的绿圈：微信那个绿。 */

/**
 * 按日期翻聊天记录：一个月一块，有消息的日子亮着、没有的灰着，今天套个绿圈。
 *
 * 打开就停在**本月**——翻历史绝大多数是找最近的事，不该让人从最早的月份一路滑下来。
 */
@Composable
internal fun ChatHistoryCalendar(
    records: List<ChatHistoryRecord>,
    onJump: (blockId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val index = remember(records) {
        chatDateIndexFromRecords(records).associateBy { it.dayKey }
    }
    val months = remember(index) { calendarMonths(index.mapValues { it.value.count }) }
    if (months.isEmpty()) {
        Text(
            text = stringResource(R.string.chat_search_date_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.hapi.hint,
            modifier = modifier.padding(horizontal = 16.dp, vertical = 20.dp),
        )
        return
    }
    val todayMonth = months.indexOfLast { it.year == currentYear() && it.month == currentMonth() }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = todayMonth.coerceAtLeast(0),
    )
    LazyColumn(state = listState, modifier = modifier.fillMaxWidth()) {
        items(count = months.size, key = { "${months[it].year}-${months[it].month}" }) { i ->
            MonthBlock(
                month = months[i],
                index = index,
                onJump = onJump,
            )
        }
    }
}

@Composable
private fun MonthBlock(
    month: CalendarMonth,
    index: Map<String, ChatDateHit>,
    onJump: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Text(
            text = month.header,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.hapi.hint,
            modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 6.dp),
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            WeekdayLabels().forEach { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.hapi.hint,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        month.weeks.forEach { week ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                week.forEach { day ->
                    if (day == null) {
                        Box(Modifier.weight(1f).height(CELL_HEIGHT))
                    } else {
                        DayCell(day = day, hit = index[day.dayKey], onJump = onJump)
                    }
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.DayCell(day: CalendarDay, hit: ChatDateHit?, onJump: (String) -> Unit) {
    val dayLabel = stringResource(R.string.chat_history_day, day.dayOfMonth)
    val label = when {
        day.hasMessages -> stringResource(R.string.chat_history_day_count, dayLabel, day.count)
        else -> stringResource(R.string.chat_history_day_empty, dayLabel)
    }
    val clickable = day.hasMessages && hit != null
    Box(
        modifier = Modifier
            .weight(1f)
            .height(CELL_HEIGHT)
            .then(if (clickable) Modifier.clickable { onJump(hit!!.blockId) } else Modifier)
            // 一格一个焦点，标签里把「几号 + 有没有记录」一次说完，读屏不用去猜颜色。
            .clearAndSetSemantics {
                contentDescription = label
                if (clickable) {
                    role = Role.Button
                    onClick {
                        onJump(hit!!.blockId)
                        true
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .then(
                        if (day.isToday) Modifier.background(MaterialTheme.colorScheme.primary, CircleShape) else Modifier,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = day.dayOfMonth.toString(),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (day.hasMessages || day.isToday) FontWeight.SemiBold else FontWeight.Normal,
                    color = when {
                        // 今天压在实心主色圆上，用 onPrimary（深色主题是深绿字），
                        // 白色在深色主题的 #46B87A 上只有约 2.5:1（2026-11-06）。
                        day.isToday -> MaterialTheme.colorScheme.onPrimary
                        // 有记录 = 亮；没记录 = 灰（不是靠颜色单独承载信息，标签里也说了）。
                        day.hasMessages -> MaterialTheme.colorScheme.onSurface
                        else -> MaterialTheme.hapi.hint.copy(alpha = 0.45f)
                    },
                )
            }
            if (day.isToday) {
                Text(
                    text = stringResource(R.string.chat_history_today),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

/** 周日打头的一周短名，跟着系统语言走。 */
@Composable
private fun WeekdayLabels(): List<String> {
    val locale = Locale.getDefault()
    return remember(locale) {
        val symbols = DateFormatSymbols.getInstance(locale)
        (Calendar.SUNDAY..Calendar.SATURDAY).map { symbols.shortWeekdays[it] }
    }
}

private val CELL_HEIGHT = 48.dp

private fun currentYear(): Int = Calendar.getInstance().get(Calendar.YEAR)

private fun currentMonth(): Int = Calendar.getInstance().get(Calendar.MONTH) + 1

/** `yyyy-MM-dd`（当前时区）。 */
internal fun dayKeyOf(atMs: Long): String {
    val cal = Calendar.getInstance().apply { timeInMillis = atMs }
    return dayKeyOf(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
}
