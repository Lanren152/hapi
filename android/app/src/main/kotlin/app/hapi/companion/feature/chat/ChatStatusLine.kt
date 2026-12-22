package app.hapi.companion.feature.chat

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hapi.companion.R
import app.hapi.companion.ui.components.HapiAlertDialog
import app.hapi.companion.ui.components.HapiTextButton
import app.hapi.companion.ui.components.StatusDot
import app.hapi.companion.ui.theme.HapiGlassBackdrop
import app.hapi.companion.ui.theme.LocalAmbientMotion
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiRimSweep
import app.hapi.companion.ui.theme.hapiSemantic
import app.hapi.protocol.chat.ContextUsage
import kotlin.math.PI
import kotlin.math.sin

/** 会话状态栏五态水意象（V2，2026-12-14）。 */
private enum class StatusPhase {
    /** 冻结：离线，无动画，空心灰点。 */
    Offline,
    /** 停住：等待授权，琥珀柔呼吸（非高频双闪），无外发光。 */
    PendingApproval,
    /** 流动：思考中，胶囊内裁切轻蓝波（3s 循环），无外发光。 */
    Thinking,
    /** 暗流：后台任务运行中，贴底轻蓝暗流波。 */
    BackgroundTasks,
    /** 静水：在线待命，无动画。 */
    Online,
}

/** 30fps 限频间隔（毫秒）：慢速水波/呼吸在 30fps 与 120fps 肉眼无差，省绘制开销。 */
private const val STATUS_ANIM_FRAME_MS = 33L

/**
 * 零重组时钟：仅在需要播放水波/呼吸且未处于页面转场时推进，
 * 读数只在 `drawBehind` 阶段消费，绝不触发 `ChatStatusLine` 重组。
 */
@Composable
private fun rememberStatusPhaseClock(active: Boolean): State<Float> {
    val seconds = remember { mutableFloatStateOf(0f) }
    val ambientMotion = LocalAmbientMotion.current
    LaunchedEffect(active, ambientMotion) {
        if (!active || !ambientMotion || !ValueAnimator.areAnimatorsEnabled()) {
            seconds.floatValue = 0f
            return@LaunchedEffect
        }
        val start = withFrameMillis { it }
        var lastUpdate = Long.MIN_VALUE
        while (true) {
            withFrameMillis { now ->
                val elapsed = now - start
                if (lastUpdate == Long.MIN_VALUE || elapsed - lastUpdate >= STATUS_ANIM_FRAME_MS) {
                    lastUpdate = elapsed
                    seconds.floatValue = elapsed / 1000f
                }
            }
        }
    }
    return seconds
}

/**
 * hub 网页版 `StatusBar.tsx` 那张状态条的安卓版：一个脉冲圆点 + 一句话，
 * 放在输入框正上方；右侧挂上下文用量，有运行状态时尾部再加一个「状态」入口。
 *
 * 五种相位（与网页一一对应，按优先级）：
 * - 会话不在线 → `offline`（灰，空心圆点，冻结）
 * - 有未决的工具授权请求 → `permission required`（橙，柔和呼吸）
 * - 正在跑 → 随机彩蛋词 + `…`（蓝，内部轻蓝波）
 * - 没在跑但有后台任务 → 「N 个后台任务运行中」（蓝，底部暗流波）
 * - 其余 → `online`（绿，静水）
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

    val phase: StatusPhase
    val label: String
    val color: Color
    val pulsing: Boolean
    when {
        !active -> {
            phase = StatusPhase.Offline
            label = offline
            color = MaterialTheme.hapiSemantic.idle
            pulsing = false
        }

        pendingPermissions > 0 -> {
            phase = StatusPhase.PendingApproval
            label = permission
            color = MaterialTheme.hapiSemantic.attention
            pulsing = true
        }

        thinking -> {
            phase = StatusPhase.Thinking
            label = vibingWord
            color = MaterialTheme.hapiSemantic.running
            pulsing = true
        }

        backgroundTaskCount > 0 -> {
            phase = StatusPhase.BackgroundTasks
            label = backgroundTasks
            color = MaterialTheme.hapiSemantic.running
            pulsing = true
        }

        else -> {
            phase = StatusPhase.Online
            label = online
            color = MaterialTheme.hapiSemantic.success
            pulsing = false
        }
    }

    val transitionRunning =
        !app.hapi.companion.ui.components.LocalPageTransitionSettled.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val needsAnimation = phase == StatusPhase.Thinking ||
        phase == StatusPhase.PendingApproval ||
        phase == StatusPhase.BackgroundTasks
    val phaseClock = rememberStatusPhaseClock(active = needsAnimation && !transitionRunning)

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
                blurRadius = 12.dp,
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
        // V2 水态氛围层：画在玻璃底板之上、文字内容之下，严格裁切在胶囊内部，无外发光。
        if (needsAnimation) {
            val waveTint = color
            Box(
                Modifier
                    .matchParentSize()
                    .clip(capsuleShape)
                    .drawBehind {
                        drawStatusWaterAtmosphere(
                            phase = phase,
                            seconds = phaseClock.value,
                            tint = waveTint,
                            isDark = isDark,
                        )
                    },
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // 右端 6dp：用量按钮自带 6dp 触控内边距，12dp 外距会让文字右缘
                // 离胶囊边 18dp，收 6dp 后和左侧圆点同为 12dp。
                .padding(start = 12.dp, end = 6.dp)
                // 2026-12-14：锁死胶囊内容最小高度。右侧上下文百分比首次挂载时
                // 会把 Row 撑高半行，垂直方向抖一下；下限钉在 32dp 后接入不再改高度。
                .heightIn(min = 32.dp)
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
                    // 填满中间空位，把右侧用量按钮顶到胶囊右端（左右两端锚定）。
                    .weight(1f)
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
                                    role = Role.Button
                                }
                                .padding(end = 2.dp)
                        } else {
                            Modifier
                        },
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (phase == StatusPhase.Offline) {
                    // V2 冻结态：空心灰圆点，一眼区分离线与在线。
                    Canvas(Modifier.size(7.dp)) {
                        drawCircle(
                            color = color,
                            radius = size.minDimension / 2f - 0.7.dp.toPx(),
                            style = Stroke(width = 1.4.dp.toPx()),
                        )
                    }
                } else {
                    // V2 §P2.3：流式输出中的呼吸点缩到 6dp，静止态保持 7dp——
                    // 动的时候小一点，整条状态行不会因为呼吸而显得在跳。
                    StatusDot(color = color, pulsing = pulsing, size = if (pulsing) 6.dp else 7.dp)
                }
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
                        // 文字用高对比前景色，不用状态色；浅色下加深一档防滚过白图冲淡。
                        color = when {
                            isDark -> MaterialTheme.colorScheme.onSurface
                            phase == StatusPhase.Offline -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
                            else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f)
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
 * 胶囊内部水态氛围绘制（纯 Canvas，严格裁切在胶囊内，无外发光与离屏 saveLayer）。
 */
private fun DrawScope.drawStatusWaterAtmosphere(
    phase: StatusPhase,
    seconds: Float,
    tint: Color,
    isDark: Boolean,
) {
    val w = size.width
    val h = size.height
    if (w <= 1f || h <= 1f) return
    val corner = CornerRadius(h / 2f, h / 2f)
    when (phase) {
        StatusPhase.Thinking -> {
            // 3.0s 柔和蓝波自左向右循环流过，透明度克制在 12%–18%（深色略高保证可见）。
            val progress = (seconds % 3.0f) / 3.0f
            val baseAlpha = if (isDark) 0.22f else 0.16f
            val waveCenter = w * (progress * 1.4f - 0.2f)
            val span = w * 0.55f
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        tint.copy(alpha = baseAlpha * 0.35f),
                        tint.copy(alpha = baseAlpha),
                        tint.copy(alpha = baseAlpha * 0.35f),
                    ),
                    startX = waveCenter - span,
                    endX = waveCenter + span,
                ),
            )
            // 内部克制微亮沿口，替代外发光。
            drawRoundRect(
                color = tint.copy(alpha = if (isDark) 0.42f else 0.32f),
                cornerRadius = corner,
                style = Stroke(width = 1.dp.toPx()),
            )
        }

        StatusPhase.PendingApproval -> {
            // 2.6s 柔和正弦呼吸（非高频双闪），左侧径向琥珀晕染，右侧保持玻璃通透。
            val breath = 0.5f + 0.5f * sin(seconds / 2.6f * 2f * PI.toFloat())
            val alpha = (if (isDark) 0.18f else 0.14f) + (if (isDark) 0.08f else 0.08f) * breath
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to tint.copy(alpha = alpha),
                    0.55f to tint.copy(alpha = alpha * 0.55f),
                    1f to tint.copy(alpha = alpha * 0.18f),
                ),
            )
            drawRoundRect(
                color = tint.copy(alpha = (if (isDark) 0.38f else 0.32f) + 0.20f * breath),
                cornerRadius = corner,
                style = Stroke(width = 1.dp.toPx()),
            )
        }

        StatusPhase.BackgroundTasks -> {
            // 贴底暗流：只占底部约 26% 高度，3.6s 缓慢平缓波动，不打扰正文。
            val phaseRad = (seconds % 3.6f) / 3.6f * 2f * PI.toFloat()
            val baseLine = h * 0.78f
            val amp = (h * 0.07f).coerceAtMost(2.5.dp.toPx())
            val path = Path().apply {
                moveTo(0f, h)
                lineTo(0f, baseLine)
                val steps = 12
                for (i in 1..steps) {
                    val x = w * i / steps
                    val y = baseLine + sin(phaseRad + i * 0.85f) * amp
                    lineTo(x, y)
                }
                lineTo(w, h)
                close()
            }
            drawPath(
                path = path,
                color = tint.copy(alpha = if (isDark) 0.20f else 0.14f),
            )
            drawRoundRect(
                color = tint.copy(alpha = if (isDark) 0.26f else 0.18f),
                cornerRadius = corner,
                style = Stroke(width = 0.8.dp.toPx()),
            )
        }

        StatusPhase.Online, StatusPhase.Offline -> Unit
    }
}

/**
 * 上下文用量按钮（2026-10-11，对齐网页端 `StatusBar` 右侧那栏，2026-10-11 二次改版）：
 * **一条进度条 + 后面的百分比**，点开是三行明细。
 *
 * 曹大人实测反馈：全是文字不直观。所以上面那行只留「进度条 + 40%」，token 数挪进
 * 明细弹窗——一眼看得出还剩多少，要看具体数字再点。
 *
 * 颜色阈值 ≥90% 危险（余量 ≤10%）/ 其余常规。V2（2026-12-14）：进度条填充长度
 * 与「剩 X%」文案同向（剩余多则条长，剩 8% 缩为小红点），与左侧会话状态完全解耦。
 *
 * 无障碍：**进度条是装饰**（一个纯背景 Box，本来就不进语义树），百分比数字在文字里；
 * 整行 `clickable` 会合并成一个节点，读屏停在上面听到「上下文详情 · 剩余 60%」。
 */
@Composable
private fun ContextUsageButton(
    contextSize: Double,
    contextBudget: Double?,
    cacheRead: Double?,
) {
    var open by remember { mutableStateOf(false) }
    val usedPercent = ContextUsage.usedPercent(contextSize, contextBudget)
    val isDanger = usedPercent != null && usedPercent >= ContextUsage.DANGER_PERCENT
    val tone = when {
        usedPercent == null -> MaterialTheme.colorScheme.onSurfaceVariant
        // 蓝=度量，红=危险；取消中间的橙色档（2026-12-06 统一进度配色）。
        isDanger -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.hapi.progress
    }
    val tokens = ContextUsage.formatTokens(contextSize)
    // 显示剩余而不是已用（2026-11-05 吸收上游口径）：问「还剩多少」比问「用了多少」
    // 更接近下一步决策。V2 起进度条本身同样按剩余比例填充，与数字方向一致。
    val remainingPercent = usedPercent?.let { (100 - it).coerceIn(0, 100) }
    val description = if (remainingPercent == null) {
        stringResource(R.string.chat_context_action_a11y_tokens, tokens)
    } else {
        stringResource(R.string.chat_context_action_a11y, remainingPercent)
    }
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val percentTextColor = when {
        isDanger -> MaterialTheme.colorScheme.error
        isDark -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f)
        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.74f)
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
                color = percentTextColor,
                maxLines = 1,
            )
        } else {
            val fillFraction = when (val rem = remainingPercent ?: 0) {
                0 -> 0f
                else -> (rem / 100f).coerceIn(0.08f, 1f)
            }
            Box(
                modifier = Modifier
                    // V2.1（2.2）：进度条压到 4dp，和等宽百分比一起收进胶囊。
                    .size(width = 48.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.22f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fillFraction)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(tone),
                )
            }
            Text(
                text = stringResource(R.string.chat_context_remaining_only, remainingPercent ?: 0),
                // 等宽数字：百分比跳动时胶囊宽度不跟着抖。
                style = app.hapi.companion.ui.theme.HapiTypography.mono(size = 11.sp, lineHeight = 14.sp),
                color = percentTextColor,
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

/** 点开的上下文用量详情：进度条 + 已用 / 剩余 / 缓存读取（不含账号额度，额度归属模型与权限入口）。 */
@Composable
internal fun ContextUsageDialog(
    contextSize: Double,
    contextBudget: Double?,
    cacheRead: Double?,
    onDismiss: () -> Unit,
    quotaDescription: String? = null,
    onOpenModelConfig: (() -> Unit)? = null,
    runStatusAvailable: Boolean = false,
    onOpenRunStatus: (() -> Unit)? = null,
    pendingPermissions: Int = 0,
    onOpenPendingApproval: (() -> Unit)? = null,
) {
    val usedText = ContextUsage.formatTokens(contextSize)
    val usedPercent = ContextUsage.usedPercent(contextSize, contextBudget)
    val isDanger = usedPercent != null && usedPercent >= ContextUsage.DANGER_PERCENT
    val barColor = if (isDanger) MaterialTheme.colorScheme.error else MaterialTheme.hapi.progress
    val rows = buildList {
        add(
            stringResource(R.string.chat_context_used) to when {
                usedPercent == null -> usedText
                contextBudget != null -> "${stringResource(R.string.chat_context_percent_value, usedText, usedPercent)} / ${ContextUsage.formatTokens(contextBudget)}"
                else -> stringResource(R.string.chat_context_percent_value, usedText, usedPercent)
            },
        )
        if (contextBudget != null) {
            val remaining = ContextUsage.remainingTokens(contextSize, contextBudget)
            val remainingPercent = (100 - (usedPercent ?: 0)).coerceIn(0, 100)
            add(
                stringResource(R.string.chat_context_remaining) to stringResource(
                    R.string.chat_context_percent_value,
                    ContextUsage.formatTokens(remaining),
                    remainingPercent,
                ),
            )
        }
        cacheRead?.takeIf { it > 0 }?.let {
            add(stringResource(R.string.chat_context_cache_read) to ContextUsage.formatTokens(it))
        }
    }
    HapiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.chat_context_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (usedPercent != null) {
                    val usedFraction = (usedPercent / 100f).coerceIn(0.02f, 1f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.18f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(usedFraction)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(barColor),
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                if (pendingPermissions > 0 && onOpenPendingApproval != null) {
                    HapiTextButton(
                        onClick = {
                            onDismiss()
                            onOpenPendingApproval()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.mascot_status_attention, pendingPermissions))
                    }
                }
                if (runStatusAvailable && onOpenRunStatus != null) {
                    HapiTextButton(
                        onClick = {
                            onDismiss()
                            onOpenRunStatus()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.chat_run_status_title))
                    }
                }
            }
        },
        dismissButton = if (onOpenModelConfig != null) {
            {
                HapiTextButton(
                    onClick = {
                        onDismiss()
                        onOpenModelConfig()
                    },
                ) {
                    Text(stringResource(R.string.chat_config_entry))
                }
            }
        } else {
            null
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
