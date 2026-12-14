package app.hapi.companion.feature.chat.composer

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.ui.components.ChoiceRow
import app.hapi.companion.ui.components.HapiModalBottomSheet
import app.hapi.companion.ui.components.HapiTimePickerDialog
import app.hapi.companion.ui.components.HapiTextButton
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * 「定时发送」（2026-11-05，吸收上游 #2156 的内核，界面按我们自己的规范重做）。
 *
 * 三件事在这版里定死：
 * 1. **只能选将来**：日期从今天起，选今天时过去的时间不可提交；对话框内即时提示。
 * 2. **预设**：相对时间（10 分钟 / 30 分钟 / 1 小时）+ 今晚 22:00 + 明早 08:00。
 *    相对时间对「等会儿发」更直觉，固定钟点对「明早再说」更直觉，两种都留着。
 * 3. **时间选择与全 App 统一**（212）：HapiTimePickerDialog（表盘 + 输入），
 *    日期仍是 M3 DatePickerDialog（会话筛选用的同款）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ScheduleSendSheet(
    onDismiss: () -> Unit,
    onPick: (Long) -> Unit,
) {
    val now = remember { LocalDateTime.now() }
    val zone = ZoneId.systemDefault()
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var pickedDate by remember { mutableStateOf<LocalDate?>(null) }

    HapiModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(
                text = stringResource(R.string.chat_schedule_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
            )
            val presets = listOf(
                stringResource(R.string.chat_schedule_in_10m) to now.plusMinutes(10),
                stringResource(R.string.chat_schedule_in_30m) to now.plusMinutes(30),
                stringResource(R.string.chat_schedule_in_1h) to now.plusHours(1),
                stringResource(R.string.chat_schedule_tonight) to tonight(now),
                stringResource(R.string.chat_schedule_tomorrow) to tomorrowMorning(now),
            )
            presets.forEach { (label, at) ->
                ChoiceRow(
                    label = label,
                    selected = false,
                    onClick = {
                        onPick(at.atZone(zone).toInstant().toEpochMilli())
                        onDismiss()
                    },
                )
            }
            ChoiceRow(
                label = stringResource(R.string.chat_schedule_custom),
                selected = false,
                onClick = { showDatePicker = true },
            )
        }
    }

    if (showDatePicker) {
        val today = LocalDate.now(zone)
        // 只留今天、明天、后天共 3 个自然日（2026-11-05）：定时发送是短桥，
        // 长期排程走提示词那套；范围收窄也顺手消灭了误选到下周的可能。
        // DatePicker 用 UTC 零点毫秒表示日期，别拿本地时区的毫秒去比——会差一天。
        val firstEpochDay = today.toEpochDay()
        val lastEpochDay = firstEpochDay + 2
        val dateState = androidx.compose.material3.rememberDatePickerState(
            initialSelectedDateMillis = firstEpochDay * 86_400_000L,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                    (utcTimeMillis / 86_400_000L) in firstEpochDay..lastEpochDay
            },
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                HapiTextButton(onClick = {
                    val millis = dateState.selectedDateMillis
                    if (millis != null) {
                        pickedDate = Instant.ofEpochMilli(millis).atZone(ZoneId.of("UTC")).toLocalDate()
                    }
                    showDatePicker = false
                }) { Text(stringResource(R.string.chat_schedule_confirm)) }
            },
            dismissButton = {
                HapiTextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        ) {
            DatePicker(state = dateState)
        }
    }

    pickedDate?.let { date ->
        // 212：时间选择统一走 HapiTimePickerDialog；仍只允许将来。
        val isToday = date == now.toLocalDate()
        val initialTime = if (isToday) now.toLocalTime() else LocalTime.of(9, 0)
        val pastError = stringResource(R.string.chat_schedule_in_past)
        HapiTimePickerDialog(
            initialHour = initialTime.hour,
            initialMinute = initialTime.minute,
            title = stringResource(R.string.chat_schedule_time),
            onDismiss = { pickedDate = null },
            onConfirm = { hour, minute ->
                val at = LocalDateTime.of(date, LocalTime.of(hour, minute))
                onPick(at.atZone(zone).toInstant().toEpochMilli())
                pickedDate = null
                onDismiss()
            },
            confirmLabel = stringResource(R.string.chat_schedule_confirm),
            cancelLabel = stringResource(android.R.string.cancel),
            validate = { hour, minute ->
                val at = LocalDateTime.of(date, LocalTime.of(hour, minute))
                if (at.isAfter(now)) null else pastError
            },
        )
    }
}

/** 今晚 22:00；已经过了就顺延到明天 22:00。 */
private fun tonight(now: LocalDateTime): LocalDateTime {
    val tonight = now.toLocalDate().atTime(22, 0)
    return if (tonight.isAfter(now)) tonight else tonight.plusDays(1)
}

/** 明早 08:00。 */
private fun tomorrowMorning(now: LocalDateTime): LocalDateTime =
    now.toLocalDate().plusDays(1).atTime(8, 0)
