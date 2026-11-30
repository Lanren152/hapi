package app.hapi.companion.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/**
 * 212：日期 / 时间选择器统一。
 *
 * 全 App 的时间、星期、每月日期都用这里的三个组件，选中态统一为
 * 「主色实心圆 + onPrimary 字」，不再出现 FilterChip 或裸输入框。
 * 纯函数（[parsePickerTime] / [formatPickerTime] / [weekdayToggled] /
 * [isValidMonthDay]）留给单测。
 */

/** 时间选择结果（纯逻辑）。 */
internal data class PickerTime(val hour: Int, val minute: Int)

/** `"HH:MM"` → 时分；非法或空按 09:00。新建表单与修改时间弹层共用。 */
internal fun parsePickerTime(text: String?): PickerTime {
    val match = Regex("^([01]\\d|2[0-3]):([0-5]\\d)$").find(text?.trim().orEmpty())
    return if (match == null) {
        PickerTime(hour = 9, minute = 0)
    } else {
        PickerTime(
            hour = match.groupValues[1].toInt(),
            minute = match.groupValues[2].toInt(),
        )
    }
}

/** 时分 → 两位 `"HH:MM"`；越界按边界收。 */
internal fun formatPickerTime(hour: Int, minute: Int): String = String.format(
    Locale.ROOT,
    "%02d:%02d",
    hour.coerceIn(0, 23),
    minute.coerceIn(0, 59),
)

/** 星期多选：点一下加入，再点一下移除。 */
internal fun weekdayToggled(selected: Set<Int>, day: Int): Set<Int> =
    if (day in selected) selected - day else selected + day

/** 每月日期只接受 1–31。 */
internal fun isValidMonthDay(day: Int?): Boolean = day != null && day in 1..31

/**
 * 时间选择对话框：M3 [TimePicker]（24 小时制）+ 表盘 / 输入两种模式。
 * 标题、确定、取消都用 [HapiTextButton]；[validate] 返回非空时留在对话框内提示。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HapiTimePickerDialog(
    initialHour: Int,
    initialMinute: Int,
    title: String,
    onDismiss: () -> Unit,
    onConfirm: (hour: Int, minute: Int) -> Unit,
    confirmLabel: String = stringResource(android.R.string.ok),
    cancelLabel: String = stringResource(android.R.string.cancel),
    validate: ((hour: Int, minute: Int) -> String?)? = null,
) {
    val state = rememberTimePickerState(
        initialHour = initialHour.coerceIn(0, 23),
        initialMinute = initialMinute.coerceIn(0, 59),
        is24Hour = true,
    )
    var inputMode by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HapiSegmentedControl(
                    options = listOf(
                        stringResource(R.string.hapi_time_dial),
                        stringResource(R.string.hapi_time_input),
                    ),
                    selectedIndex = if (inputMode) 1 else 0,
                    onSelect = { index ->
                        inputMode = index == 1
                        error = null
                    },
                    itemMinHeight = 36.dp,
                    itemTouchHeight = 48.dp,
                    itemVerticalPadding = 0.dp,
                    labelStyle = MaterialTheme.typography.labelMedium,
                )
                if (inputMode) {
                    TimeInput(
                        state = state,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    TimePicker(state = state)
                }
                error?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            HapiTextButton(
                text = confirmLabel,
                onClick = {
                    val failure = validate?.invoke(state.hour, state.minute)
                    if (failure != null) {
                        error = failure
                    } else {
                        onConfirm(state.hour, state.minute)
                    }
                },
            )
        },
        dismissButton = {
            HapiTextButton(text = cancelLabel, onClick = onDismiss)
        },
    )
}

/**
 * 星期多选：7 个等宽圆形单元，40dp 圆 + 48dp 触点。
 * 选中 = 主色实心圆 + onPrimary 字；读屏念完整星期名并带选中态。
 */
@Composable
fun HapiWeekdayPicker(
    selected: Set<Int>,
    onToggle: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        (1..7).forEach { day ->
            val isSelected = day in selected
            val fullName = DayOfWeek.of(day)
                .getDisplayName(TextStyle.FULL, Locale.getDefault())
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .selectable(
                        selected = isSelected,
                        role = Role.Checkbox,
                        onClick = { onToggle(day) },
                    )
                    .semantics { contentDescription = fullName },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                Color.Transparent
                            },
                        )
                        .then(
                            if (isSelected) {
                                Modifier
                            } else {
                                Modifier.border(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant,
                                    CircleShape,
                                )
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        DayOfWeek.of(day).getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
            }
        }
    }
}

/**
 * 每月日期：1–31 的 7 列日历式格，40dp 圆 + 48dp 触点，
 * 与 M3 DatePicker 日格一致；选中 = 主色实心圆 + onPrimary 字。
 */
@Composable
fun HapiMonthDayPicker(
    selected: Int?,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        (0 until 5).forEach { week ->
            Row(modifier = Modifier.fillMaxWidth()) {
                (1..7).forEach { column ->
                    val day = week * 7 + column
                    if (day <= 31) {
                        val isSelected = selected == day
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .selectable(
                                    selected = isSelected,
                                    role = Role.RadioButton,
                                    onClick = { onSelect(day) },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            Color.Transparent
                                        },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    day.toString(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                            }
                        }
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
