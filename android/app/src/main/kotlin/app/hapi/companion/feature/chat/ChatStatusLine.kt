package app.hapi.companion.feature.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hapi.companion.R
import app.hapi.companion.ui.components.StatusDot
import app.hapi.protocol.chat.ContextUsage
import app.hapi.companion.ui.theme.HapiGlassBackdrop
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiLiquidGlass
import app.hapi.companion.ui.theme.hapiRimSweep
import app.hapi.companion.ui.theme.hapiSemantic
import app.hapi.companion.ui.components.HapiAlertDialog
import app.hapi.companion.ui.components.HapiTextButton
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick

/**
 * hub 网页版 `StatusBar.tsx` 那张状态条的安卓版：一个脉冲圆点 + 一句话，
 * 放在输入框正上方；右侧挂上下文用量，有运行状态时尾部再加一个「状态」入口。
 *
 * 五种相位（与网页一一对应，按优先级）：
 * - 会话不在线 → `offline`（灰）
 * - 有未决的工具授权请求 → `permission required`（橙，脉冲）
 * - 正在跑 → 随机彩蛋词 + `…`（蓝，脉冲），如 `concocting…`
 * - 没在跑但有后台任务 → 「N 个后台任务运行中」（蓝，脉冲）
 * - 其余 → `online`（绿）
 *
 * 纯视觉：不注册 liveRegion，状态变化不会打断读屏正在读的内容；整行读起来
 * 就是一句状态说明 + 一个权限档位。
 */
@Composable
internal fun ChatStatusLine(
    active: Boolean,
    thinking: Boolean,
    pendingPermissions: Int,
    modifier: Modifier = Modifier,
    /** 后台命令数；>0 且没在思考时显示「N 个后台任务运行中」。 */
    backgroundTaskCount: Int = 0,
    /** 有目标/待办/子代理/后台终端时，状态条右侧出现「状态」入口。 */
    runStatusAvailable: Boolean = false,
    onOpenRunStatus: (() -> Unit)? = null,
    /**
     * 等待授权时点状态条：打开待授权面板（2026-12-09）。
     * 以前是跳到会话末尾那张审批卡；聊天里的卡可能根本不存在（agy/MCP 请求、
     * 窗口裁剪），面板直接读 `agentState.requests`，永远点得到。
     */
    onOpenPendingApproval: (() -> Unit)? = null,
    /** 上下文用量（网页版 StatusBar 右侧那一栏）。null = 还没有数据，不显示。 */
    contextSize: Double? = null,
    /** 窗口上限；null = 认不出模型/flavor，只显示 token 数不显示百分比。 */
    contextBudget: Double? = null,
    cacheRead: Double? = null,
) {
    // 每轮思考换一个词（remember 的 key 是 thinking）。**中文五词轮换**
    // （2026-10-09 定稿）：原来从 80 个英文词里随机挑，中文界面里读起来是噪音。
    val vibingWordId = remember(thinking) { VIBING_WORD_IDS.random() }
    val vibingWord = stringResource(vibingWordId)
    val online = stringResource(R.string.chat_status_online)
    val offline = stringResource(R.string.chat_status_offline)
    val permission = stringResource(R.string.chat_status_permission_required)
    val backgroundTasks = pluralStringResource(
        R.plurals.chat_status_background_tasks,
        backgroundTaskCount,
        backgroundTaskCount,
    )
    val runStatusLabel = stringResource(R.string.chat_run_status_entry)
    val runStatusDescription = stringResource(R.string.chat_run_status_entry_a11y)
    val pendingEntryLabel = stringResource(R.string.chat_status_pending_entry)
    val pendingActionDescription = stringResource(R.string.chat_status_pending_action, pendingPermissions)
    val canOpenPending = pendingPermissions > 0 && onOpenPendingApproval != null
    val canOpenRunStatus = runStatusAvailable && onOpenRunStatus != null
    val canTapStatus = canOpenPending || canOpenRunStatus

    val label: String
    val color: Color
    val pulsing: Boolean
    when {
        !active -> {
            label = offline
            color = MaterialTheme.hapiSemantic.idle
            pulsing = false
        }

        pendingPermissions > 0 -> {
            label = permission
            color = MaterialTheme.hapiSemantic.attention
            pulsing = true
        }

        thinking -> {
            label = vibingWord
            color = MaterialTheme.hapiSemantic.running
            pulsing = true
        }

        backgroundTaskCount > 0 -> {
            label = backgroundTasks
            color = MaterialTheme.hapiSemantic.running
            pulsing = true
        }

        else -> {
            label = online
            color = MaterialTheme.hapiSemantic.success
            pulsing = false
        }
    }

    // V2.1：状态行收进第二档轻玻璃胶囊，与输入条留出间距，底部烛光从缝里透出。
    val capsuleShape = RoundedCornerShape(percent = 50)
    // 玻璃底板单独一层：特效裹在它自己身上，胶囊里的字和进度条一点不沾。
    Box(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            // V2 §P2.2：思考结束（thinking true→false）时沿口扫一道光。
            // trigger 取 !thinking：首帧不播，之后每次「跑完」才亮一下。
            .hapiRimSweep(shape = capsuleShape, trigger = !thinking),
    ) {
        if (MaterialTheme.hapi.glassSurface != null) {
            HapiGlassBackdrop(
                shape = capsuleShape,
                lensRadius = 24.dp,
                lensEdge = 6.dp,
                blurRadius = 20.dp,
                hazeState = app.hapi.companion.ui.components.LocalHapiPageHazeState.current,
                probeName = "底部状态胶囊",
                refract = true,
            )
        } else {
            Box(
                Modifier
                    .matchParentSize()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, capsuleShape),
            )
        }
    val transitionRunning =
        !app.hapi.companion.ui.components.LocalPageTransitionSettled.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .animateContentSize(
                // V2 §P1.6：和状态胶囊同一套尺寸弹簧（SpringSmooth / IntSize）。
                // 转场期间直接落位（2026-12-14 二稿）：进场时上下文进度接入会触发
                // 一次宽度动画，胶囊在半秒里被拉宽、文字被裁着挤出去，录屏里就是
                // 一条白雾带。位移中不需要这笔动画，落位后照常弹簧。
                animationSpec = if (transitionRunning) {
                    snap<IntSize>()
                } else {
                    Motion.Springs.smooth<IntSize>()
                },
            )
            .padding(
                vertical = if (canTapStatus) 0.dp else 3.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f, fill = false)
                .then(
                    if (canTapStatus) {
                        Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                if (canOpenPending) onOpenPendingApproval?.invoke()
                                else onOpenRunStatus?.invoke()
                            }
                            .semantics {
                                contentDescription = if (canOpenPending) {
                                    pendingActionDescription
                                } else {
                                    "$label · $runStatusDescription"
                                }
                                role = androidx.compose.ui.semantics.Role.Button
                            }
                            .padding(end = 2.dp)
                    } else {
                        Modifier
                    },
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // V2 §P2.3：流式输出中的呼吸点缩到 6dp，静止态保持 7dp——
            // 动的时候小一点，整条状态行不会因为呼吸而显得在跳。
            StatusDot(color = color, pulsing = pulsing, size = if (pulsing) 6.dp else 7.dp)
            // V2 §P1.6：和 HapiStatusPill 合并成同一套文案切换——120ms 纯透明度
            // 交叉淡化。旧注释（M-40）担心两段重叠叠出中途变淡，实测 120ms 内
            // 总透明度仍在 0.9 以上，读起来比硬切稳。
            AnimatedContent(
                targetState = label,
                transitionSpec = { fadeIn(tween(120)) togetherWith fadeOut(tween(120)) },
                label = "status-line-label",
            ) { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelSmall,
                    // 文字用常规前景色，不用状态色：绿色/橙色小字在浅色底下对比度不足。
                    // 颜色语义只由左侧圆点承担。
                    // 2026-12-14 真机：白底图片滚到胶囊正后方时，「剩 29%」被冲淡。
                    // 深色季改用完整前景色（比 onSurfaceVariant 高一档），浅色季维持。
                    color = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (canOpenPending || canOpenRunStatus) {
                Text(
                    text = if (canOpenPending) pendingEntryLabel else runStatusLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
            }
        }
        if (contextSize != null) {
            ContextUsageButton(
                contextSize = contextSize,
                contextBudget = contextBudget,
                cacheRead = cacheRead,
            )
        }
    }
    }
}

/**
 * 上下文用量按钮（2026-10-11，对齐网页端 `StatusBar` 右侧那栏，2026-10-11 二次改版）：
 * **一条进度条 + 后面的百分比**，点开是三行明细。
 *
 * 曹大人实测反馈：全是文字不直观。所以上面那行只留「进度条 + 40%」，token 数挪进
 * 明细弹窗——一眼看得出还剩多少，要看具体数字再点。
 *
 * 颜色阈值 ≥90% 危险 / ≥70% 警示 / 其余常规。**没有照搬网页那支亮红 #FA5151**：
 * 它在浅底上只有 2.8:1，本项目对文字卡 4.5:1；这里用主题的 error / tertiary
 * （跟权限档位染色同一套，亮暗两种主题都达标）。没有分母时退化成纯 token 数——
 * 没有分母就没有进度可言，不该装作有。
 *
 * 无障碍：**进度条是装饰**（一个纯背景 Box，本来就不进语义树），百分比数字在文字里；
 * 整行 `clickable` 会合并成一个节点，读屏停在上面听到「上下文详情 · 已用 40%」。
 * 这里给 contentDescription 是**带上数字的**——覆盖成光秃秃的「上下文详情」会把
 * 唯一的读数也弄没（网页那套 aria-label 不能直接搬）。
 */
@Composable
private fun ContextUsageButton(
    contextSize: Double,
    contextBudget: Double?,
    cacheRead: Double?,
) {
    var open by remember { mutableStateOf(false) }
    val usedPercent = ContextUsage.usedPercent(contextSize, contextBudget)
    val tone = when {
        usedPercent == null -> MaterialTheme.colorScheme.onSurfaceVariant
        // 蓝=度量，红=危险；取消中间的橙色档（2026-12-06 统一进度配色）。
        usedPercent >= ContextUsage.DANGER_PERCENT -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.hapi.progress
    }
    val tokens = ContextUsage.formatTokens(contextSize)
    // 显示剩余而不是已用（2026-11-05 吸收上游口径）：问「还剩多少」比问「用了多少」
    // 更接近下一步决策。进度条本身仍然按已用填充，满格 = 快用完。
    val remainingPercent = usedPercent?.let { (100 - it).coerceIn(0, 100) }
    val description = if (remainingPercent == null) {
        stringResource(R.string.chat_context_action_a11y_tokens, tokens)
    } else {
        stringResource(R.string.chat_context_action_a11y, remainingPercent)
    }
    Row(
        modifier = Modifier
            .testTag("chat-context-usage")
            // 触控下限 48dp（巡检：加 padding 后实测 46dp）。视觉不变，只撑命中区。
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable { open = true }
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                onClick {
                    open = true
                    true
                }
            }
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (usedPercent == null) {
            // 认不出模型/flavor：没有分母，只有 token 数。
            Text(
                text = tokens,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        } else {
            Box(
                modifier = Modifier
                    // V2.1（2.2）：进度条压到 4dp，和等宽百分比一起收进 30dp 胶囊。
                    .size(width = 48.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.22f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth((usedPercent / 100f).coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .background(tone),
                )
            }
            Text(
                text = stringResource(R.string.chat_context_remaining_only, remainingPercent ?: 0),
                // 等宽数字：百分比跳动时胶囊宽度不跟着抖。
                style = app.hapi.companion.ui.theme.HapiTypography.mono(size = 11.sp, lineHeight = 14.sp),
                // 11sp 文字不用警示色（橙/红压浅底都在 4.3–4.5），颜色语义交给右侧色带。
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
    if (open) {
        ContextUsageDialog(
            contextSize = contextSize,
            contextBudget = contextBudget,
            cacheRead = cacheRead,
            onDismiss = { open = false },
        )
    }
}

/** 点开的三行：缓存读取（为 0 就省掉这行）/ 已用 / 剩余。 */
@Composable
private fun ContextUsageDialog(
    contextSize: Double,
    contextBudget: Double?,
    cacheRead: Double?,
    onDismiss: () -> Unit,
) {
    val usedText = ContextUsage.formatTokens(contextSize)
    val rows = buildList {
        cacheRead?.takeIf { it > 0 }?.let {
            add(stringResource(R.string.chat_context_cache_read) to ContextUsage.formatTokens(it))
        }
        val usedPercent = ContextUsage.usedPercent(contextSize, contextBudget)
        add(
            stringResource(R.string.chat_context_used) to if (usedPercent == null) {
                usedText
            } else {
                stringResource(R.string.chat_context_percent_value, usedText, usedPercent)
            },
        )
        if (contextBudget != null) {
            val remaining = ContextUsage.remainingTokens(contextSize, contextBudget)
            val remainingPercent = ContextUsage.usedPercent(remaining, contextBudget)
            add(
                stringResource(R.string.chat_context_remaining) to stringResource(
                    R.string.chat_context_percent_value,
                    ContextUsage.formatTokens(remaining),
                    remainingPercent ?: 0,
                ),
            )
        }
    }
    HapiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.chat_context_title)) },
        text = {
            Column {
                rows.forEach { (name, value) ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(name, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            value,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            HapiTextButton(onClick = onDismiss) {
                Text(stringResource(R.string.chat_context_close))
            }
        },
    )
}

/** 思考中/执行中/整理中/生成中/处理中 —— 五词轮换（资源里带省略号）。 */
private val VIBING_WORD_IDS = intArrayOf(
    R.string.chat_status_vibing_1,
    R.string.chat_status_vibing_2,
    R.string.chat_status_vibing_3,
    R.string.chat_status_vibing_4,
    R.string.chat_status_vibing_5,
)
