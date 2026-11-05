package app.hapi.companion.feature.chat

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.di.LocalChatDisplay
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.components.copyOrExportText
import app.hapi.companion.ui.components.exportFullText
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiCardColor
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.ui.theme.hapiCardBorder
import app.hapi.companion.ui.components.FullTextActionResult
import app.hapi.companion.ui.components.TapProbe
import app.hapi.companion.ui.components.probeBounds
import app.hapi.companion.ui.components.probeShort
import app.hapi.companion.ui.components.probeTouch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

private const val DAY_MS = 86_400_000L

/**
 * 消息外壳的三种形态。
 *
 * - [BUBBLE]：独立消息，自带左右对齐的一级气泡（用户右、Agent 左）。
 * - [INNER]：Agent 大气泡内部的二级气泡（凹陷底色），只包正文。
 * - [NONE]：不画底色，仅承载内容（工具行等）。
 */
enum class MessageChrome { BUBBLE, INNER, NONE }

/**
 * 消息外壳：气泡底色 + 尾部的「复制 + 时间」。
 *
 * **无障碍约定（关键）**：外壳与气泡**不注册任何手势**——没有 `clickable`，
 * 没有 `pointerInput`，也**不使用 Material3 的 `Surface`**（它内部那个空的
 * `pointerInput(Unit) {}` 会截断 TalkBack 触摸探索的悬停命中）。气泡用
 * [PlainSurface] 自绘，容器因此既不产生语义节点也不拦截触摸分发，焦点完全交给
 * 内容本身：markdown 的一个自然段 = 一个焦点。
 *
 * 尾部一行只有两样东西：一个复制 [IconButton]（标准按钮，读屏可触摸、可双击）
 * 和它右侧的时间文字。
 */
@Composable
internal fun MessageFrame(
    /** Plain text used by 复制 (raw markdown for agent messages). */
    text: String,
    isUser: Boolean,
    createdAt: Long,
    modifier: Modifier = Modifier,
    chrome: MessageChrome = MessageChrome.BUBBLE,
    /** Off for nested bubbles: only the outer turn owns 复制 + 时间. */
    showActions: Boolean = true,
    /** D2 诊断：复制按钮归属的行标识（长会话行），仅日志/面板用。 */
    probeId: String? = null,
    /** 尾部「⋯」：打开操作菜单（2026-10-11）。null = 不显示。 */
    onMore: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val display = LocalChatDisplay.current
    val hapi = MaterialTheme.hapi

    val trailing: @Composable ColumnScope.() -> Unit = {
        if (showActions) {
            MessageActions(text = text, createdAt = createdAt, probeId = probeId, onMore = onMore)
        }
    }

    when (chrome) {
        MessageChrome.NONE -> Column(modifier = modifier.fillMaxWidth(), content = content)

        MessageChrome.INNER -> Column(modifier = modifier.fillMaxWidth()) {
            PlainSurface(
                color = hapi.agentBubbleInner,
                contentColor = hapi.onAgentBubble,
                shape = RoundedCornerShape(MaterialTheme.radii.block),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    content = content,
                )
            }
            trailing()
        }

        MessageChrome.BUBBLE -> BoxWithConstraints(modifier.fillMaxWidth()) {
            val maxBubbleWidth = maxWidth * 0.86f
            Row(modifier = Modifier.fillMaxWidth()) {
                if (isUser) Spacer(modifier = Modifier.width(48.dp).weight(1f))
                Column(
                    horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
                    modifier = Modifier.widthIn(max = maxBubbleWidth),
                ) {
                    if (display.bubbles && (isUser || !display.readingMode)) {
                        PlainSurface(
                            color = hapiCardColor(
                                if (isUser) hapi.userBubble else hapi.agentBubble,
                            ),
                            contentColor = if (isUser) hapi.onUserBubble else hapi.onAgentBubble,
                            border = hapiCardBorder(),
                            shape = RoundedCornerShape(
                                topStart = MaterialTheme.radii.bubble,
                                topEnd = MaterialTheme.radii.bubble,
                                bottomStart = if (isUser) MaterialTheme.radii.bubble else MaterialTheme.radii.bubbleTail,
                                bottomEnd = if (isUser) MaterialTheme.radii.bubbleTail else MaterialTheme.radii.bubble,
                            ),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                content = content,
                            )
                        }
                    } else {
                        // Full-width reading mode keeps the original layout.
                        Column(content = content)
                    }
                    trailing()
                }
                if (!isUser) Spacer(modifier = Modifier.width(48.dp).weight(1f))
            }
        }
    }
}

/**
 * 消息尾部：**复制图标 + 「⋯」+ 右侧的确切时间**，同一行。
 *
 * 复制图标和「⋯」都是标准 [IconButton]——能触摸探索到，也能双击激活。
 * 「⋯」打开 [MessageActionSheet]：长按正文能出同一个菜单，但长按在触摸探索里
 * 不可发现，读屏用户只有这一条路（2026-10-10）。
 */
@Composable
internal fun MessageActions(
    text: String,
    createdAt: Long,
    modifier: Modifier = Modifier,
    probeId: String? = null,
    onMore: (() -> Unit)? = null,
) {
    val display = LocalChatDisplay.current
    val context = LocalContext.current
    val showTime = display.showTimestamps && createdAt > 0
    if (text.isBlank() && !showTime && onMore == null) return

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (text.isNotBlank()) {
            val scope = rememberCoroutineScope()
            var busy by remember(text) { mutableStateOf(false) }
            IconButton(
                enabled = !busy,
                onClick = {
                    TapProbe.record("FIRE copy:" + probeShort(probeId))
                    if (text.length > app.hapi.companion.ui.components.CLIPBOARD_TEXT_LIMIT) {
                        busy = true
                        scope.launch {
                            try {
                                exportMessageText(context, text)
                            } catch (cancel: kotlinx.coroutines.CancellationException) {
                                throw cancel
                            } catch (_: Exception) {
                                Toast.makeText(context, context.getString(R.string.chat_export_retry), Toast.LENGTH_SHORT).show()
                            } finally {
                                busy = false
                            }
                        }
                    } else {
                        scope.launch {
                            if (!copyToClipboard(context, text)) {
                                busy = true
                                try {
                                    exportMessageText(context, text)
                                } catch (cancel: kotlinx.coroutines.CancellationException) {
                                    throw cancel
                                } catch (_: Exception) {
                                    Toast.makeText(context, context.getString(R.string.chat_export_retry), Toast.LENGTH_SHORT).show()
                                } finally {
                                    busy = false
                                }
                            } else {
                                Toast.makeText(context, context.getString(R.string.chat_copied), Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                },
                modifier = Modifier
                    .size(34.dp)
                    .probeBounds("copy:" + probeShort(probeId))
                    .probeTouch("copy:" + probeShort(probeId)),
            ) {
                Icon(
                    imageVector = CopyIcon,
                    contentDescription = stringResource(R.string.chat_copy_message),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        if (onMore != null) {
            IconButton(
                onClick = {
                    TapProbe.record("FIRE more:" + probeShort(probeId))
                    onMore()
                },
                modifier = Modifier
                    .size(34.dp)
                    .probeBounds("more:" + probeShort(probeId))
                    .probeTouch("more:" + probeShort(probeId)),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_more_horiz),
                    contentDescription = stringResource(R.string.chat_message_actions),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        if (showTime) {
            Text(
                text = clockLabel(createdAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** HH:mm under a message; older messages carry a day hint. */
@Composable
internal fun MessageClock(createdAt: Long) {
    Text(
        text = clockLabel(createdAt),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
    )
}

@Composable
private fun clockLabel(createdAt: Long): String {
    val now = remember(createdAt / DAY_MS) { System.currentTimeMillis() }
    return formatClock(now, createdAt)
}

internal fun formatClock(nowMs: Long, atMs: Long): String {
    val at = Calendar.getInstance().apply { timeInMillis = atMs }
    val now = Calendar.getInstance().apply { timeInMillis = nowMs }
    val sameDay = at.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
        at.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
    val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(atMs))
    if (sameDay) return time
    val yesterday = Calendar.getInstance().apply {
        timeInMillis = nowMs
        add(Calendar.DAY_OF_YEAR, -1)
    }
    val isYesterday = at.get(Calendar.YEAR) == yesterday.get(Calendar.YEAR) &&
        at.get(Calendar.DAY_OF_YEAR) == yesterday.get(Calendar.DAY_OF_YEAR)
    if (isYesterday) return "昨天 $time"
    return if (at.get(Calendar.YEAR) == now.get(Calendar.YEAR)) {
        SimpleDateFormat("M月d日 HH:mm", Locale.getDefault()).format(Date(atMs))
    } else {
        SimpleDateFormat("yyyy年M月d日 HH:mm", Locale.getDefault()).format(Date(atMs))
    }
}

internal fun absoluteTimeLabel(atMs: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(atMs))

private suspend fun copyToClipboard(context: Context, text: String): Boolean =
    copyOrExportText(context, text) == FullTextActionResult.Copied

private suspend fun exportMessageText(context: Context, text: String) {
    exportFullText(context, text)
}

/**
 * Material 的 ContentCopy 只在 icons-extended 里，这里按 24dp 官方路径自绘，
 * 免得为一个图标引入整包依赖。
 */
internal val CopyIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Copy",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).path(fill = SolidColor(Color.Black)) {
        // 后排小页
        moveTo(16f, 1f)
        horizontalLineTo(4f)
        curveTo(2.9f, 1f, 2f, 1.9f, 2f, 3f)
        verticalLineTo(17f)
        horizontalLineTo(4f)
        verticalLineTo(3f)
        horizontalLineTo(16f)
        verticalLineTo(1f)
        close()
        // 前排大页（描边）
        moveTo(19f, 5f)
        horizontalLineTo(8f)
        curveTo(6.9f, 5f, 6f, 5.9f, 6f, 7f)
        verticalLineTo(21f)
        curveTo(6f, 22.1f, 6.9f, 23f, 8f, 23f)
        horizontalLineTo(19f)
        curveTo(20.1f, 23f, 21f, 22.1f, 21f, 21f)
        verticalLineTo(7f)
        curveTo(21f, 5.9f, 20.1f, 5f, 19f, 5f)
        close()
        moveTo(19f, 21f)
        horizontalLineTo(8f)
        verticalLineTo(7f)
        horizontalLineTo(19f)
        verticalLineTo(21f)
        close()
    }.build()
}
