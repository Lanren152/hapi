package app.hapi.companion.feature.chat

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.di.LocalChatDisplay
import app.hapi.companion.ui.components.FullTextCopyIcon
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.components.rememberFullTextCopy
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiCardColor
import app.hapi.companion.ui.theme.hapiLiquidGlass
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.ui.components.TapProbe
import app.hapi.companion.ui.components.probeBounds
import app.hapi.companion.ui.components.probeShort
import app.hapi.companion.ui.components.probeTouch
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.Locale

/**
 * 消息外壳的三种形态。
 *
 * - [BUBBLE]：用户消息的气泡（右对齐，尾巴在右下）；Agent 消息不套气泡。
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
    val hapi = MaterialTheme.hapi

    val trailing: @Composable ColumnScope.() -> Unit = {
        if (showActions) {
            MessageActions(
                text = text,
                createdAt = createdAt,
                probeId = probeId,
                onMore = onMore,
                // Agent 回复常驻复制（A7）；用户消息沿用 2026-11-06 的定稿：
                // 有「⋯」菜单时不重复露复制键，没有菜单时保留它作为唯一路径。
                showCopy = !isUser || onMore == null,
            )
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

        MessageChrome.BUBBLE -> Box(
            modifier = modifier.fillMaxWidth(),
            contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            // 改用无子组合的 fillMaxWidth(0.86f) 包裹容器，与原 BoxWithConstraints(maxWidth * 0.86f)
            // 视觉等价，但消除长列表快速甩动时每条气泡的 Subcomposition 开销（P2-8，2026-12-14）。
            Box(
                modifier = Modifier.fillMaxWidth(0.86f),
                contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                Column(
                    horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
                ) {
                    if (isUser) {
                        val bubbleShape = RoundedCornerShape(
                            topStart = MaterialTheme.radii.bubble,
                            topEnd = MaterialTheme.radii.bubble,
                            bottomStart = MaterialTheme.radii.bubble,
                            bottomEnd = MaterialTheme.radii.bubbleTail,
                        )
                        // 自己的气泡改成液态玻璃（2026-12-13 曹大人）：玉色只做
                        // 填充，沿口、顶沿薄雾、底沿内阴影、颗粒交给 hapiLiquidGlass。
                        // 半透之后底下的光从气泡里透出来；玉色底罩仍有 62%，正文
                        // 对比度保持 9:1 以上。纸张家族没有玻璃，保留纸面气泡。
                        if (MaterialTheme.hapi.glassSurface != null) {
                            Box(
                                modifier = Modifier.hapiLiquidGlass(
                                    shape = bubbleShape,
                                    fillOverride = hapi.userBubble.copy(
                                        alpha = if (hapi.isDark) 0.62f else 0.72f,
                                    ),
                                    // 气泡不接真折射（2026-12-13 曹大人）：透镜带会
                                    // 采样气泡外侧的画面，压到第一行字上时把字洗掉半截，
                                    // 看起来就是「一条光把文字折弯了」。气泡保留玉色
                                    // 玻璃的填充、沿口、薄雾和颗粒，不再登记透镜矩形。
                                ),
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    content = content,
                                )
                            }
                        } else {
                            PlainSurface(
                                color = hapiCardColor(hapi.userBubble),
                                contentColor = hapi.onUserBubble,
                                // 气泡的边界用主色细线，和 fill 同色相；中性描边在浅玉底上
                                // 几乎看不见（2026-12-12 真机比对）。
                                border = BorderStroke(
                                    0.5.dp,
                                    MaterialTheme.colorScheme.primary.copy(
                                        alpha = if (hapi.isDark) 0.24f else 0.16f,
                                    ),
                                ),
                                shape = bubbleShape,
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    content = content,
                                )
                            }
                        }
                    } else {
                        // Agent 消息直接铺在画布上（2026-12-10 起唯一排版）。
                        Column(content = content)
                    }
                    trailing()
                }
            }
        }
    }
}

/**
 * 消息尾部的常驻动作行：**复制 → 「⋯」→ 时间**（2026-11-23）。
 *
 * - 复制：一段连续 Agent 回复的最后一块下方常驻，复制的是这一回合的**正文**
 *   （推理/工具/终端噪声不在内；由 [TurnPieceItem.copyText] 拼好）。
 *   走和代码块头同一套 `rememberFullTextCopy`：超长或剪贴板失败自动转导出，
 *   复制成功后短暂显示对勾（48dp 触点不变）。
 * - 「⋯」打开 [MessageActionSheet]：长按正文能出同一个菜单，但长按在触摸探索里
 *   不可发现，读屏用户只有这一条路（2026-10-10）。「查看回复详情」也收在菜单里，
 *   不再占一个常驻按钮（2026-11-23）。
 */
@Composable
internal fun MessageActions(
    text: String,
    createdAt: Long,
    modifier: Modifier = Modifier,
    probeId: String? = null,
    onMore: (() -> Unit)? = null,
    /**
     * 常驻复制键。Agent 回复的尾部要有（A7）；用户消息仍按本地 2026-11-06
     * 的定稿走「⋯」菜单，不在尾巴上多一个按钮。
     */
    showCopy: Boolean = true,
    /**
     * V2.1（2.6）：尾部一行占满可用宽度，复制/更多靠左、时间戳压到右下角。
     * Agent 回复铺在整条画布上，用 true；用户气泡宽度是包出来的，仍然贴边。
     */
    alignTimeEnd: Boolean = false,
    /** V4：单轮过程步骤数与直达回调（>0 且非空时显示轻量 `过程 · N 步` 入口）。 */
    processStepCount: Int = 0,
    onOpenProcess: (() -> Unit)? = null,
) {
    val display = LocalChatDisplay.current
    val showTime = display.showTimestamps && createdAt > 0
    val showProcess = processStepCount > 0 && onOpenProcess != null
    if (text.isBlank() && !showTime && onMore == null && !showProcess) return
    val copy = if (showCopy && text.isNotBlank()) rememberFullTextCopy(text, revertAfterMs = 1_500) else null

    Row(
        modifier = if (alignTimeEnd) modifier.fillMaxWidth() else modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (showProcess && onOpenProcess != null) {
            app.hapi.companion.ui.components.HapiTextButton(
                onClick = onOpenProcess,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("chat-turn-process-" + probeShort(probeId)),
            ) {
                Text(
                    text = stringResource(R.string.process_tail_steps, processStepCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
        }
        if (copy != null) {
            IconButton(
                enabled = !copy.busy,
                onClick = {
                    TapProbe.record("FIRE copy:" + probeShort(probeId))
                    copy.invoke()
                },
                modifier = Modifier
                    // 设计审查要求 48dp；34dp 的图标按钮容易漏触。
                    .size(48.dp)
                    .probeBounds("copy:" + probeShort(probeId))
                    .probeTouch("copy:" + probeShort(probeId)),
            ) {
                FullTextCopyIcon(copy, 16.dp)
            }
        }
        if (onMore != null) {
            IconButton(
                onClick = {
                    TapProbe.record("FIRE more:" + probeShort(probeId))
                    onMore()
                },
                modifier = Modifier
                    .size(48.dp)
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
            // 有左侧动作时把时间推到行尾（V2.1 两端对齐）；时间独占一行时不动。
            if (alignTimeEnd && (copy != null || onMore != null || showProcess)) {
                Spacer(Modifier.weight(1f))
            }
            Text(
                text = rememberMessageTimestamp(createdAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** Which date fields a message timestamp shows (web `formatMessageTimestamp`). */
internal enum class MessageTimestampSkeleton(val skeleton: String) {
    /** Same calendar day: time only. */
    TIME("HHmm"),

    /** Same year: month, day and time. */
    MONTH_DAY("MMMdHHmm"),

    /** Older: the full date. */
    FULL("yMMMdHHmm"),
}

internal fun messageTimestampSkeleton(epochMs: Long, nowMs: Long, zone: ZoneId): MessageTimestampSkeleton {
    val date = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
    return when {
        date == today -> MessageTimestampSkeleton.TIME
        date.year == today.year -> MessageTimestampSkeleton.MONTH_DAY
        else -> MessageTimestampSkeleton.FULL
    }
}

/**
 * 消息时间（2026-11-23）：同日只给时刻、同年给月日 + 时刻、跨年带年份；
 * 字段顺序跟 locale 走，固定 24 小时制（web `hourCycle: 'h23'`）。
 *
 * 聊天尾行、搜索命中、媒体卡统一用这一处——旧的硬编码中文实现已经删除，
 * ru/en 界面不会再混中文。
 */
private val messageTimestampFormatCache =
    java.util.concurrent.ConcurrentHashMap<Pair<Locale, String>, ThreadLocal<SimpleDateFormat>>()

private fun cachedTimestampFormat(locale: Locale, skeleton: String): SimpleDateFormat {
    val tl = messageTimestampFormatCache.getOrPut(locale to skeleton) {
        val pattern = DateFormat.getBestDateTimePattern(locale, skeleton)
        object : ThreadLocal<SimpleDateFormat>() {
            override fun initialValue(): SimpleDateFormat = SimpleDateFormat(pattern, locale)
        }
    }
    return tl.get()!!
}

@Composable
internal fun rememberMessageTimestamp(epochMs: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(epochMs, locale) {
        val skeleton = messageTimestampSkeleton(epochMs, System.currentTimeMillis(), ZoneId.systemDefault())
        cachedTimestampFormat(locale, skeleton.skeleton).format(Date(epochMs))
    }
}
