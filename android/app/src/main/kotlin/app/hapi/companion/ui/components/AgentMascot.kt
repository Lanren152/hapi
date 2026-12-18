package app.hapi.companion.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.theme.LocalAmbientMotion
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiSemantic
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlinx.coroutines.delay

/** 吉祥物在工具运行时的动作大类。 */
enum class MascotToolKind {
    /** 读文件 / 搜索 / 检索：放大镜扫视。 */
    ReadSearch,
    /** 改代码 / 写文件 / 跑命令：扳手摆动敲击。 */
    EditCommand,
}

/** 吉祥物 5 态形变状态机（V4 / V4.5）。 */
sealed interface AgentMascotState {
    data object Idle : AgentMascotState
    data object Thinking : AgentMascotState
    data class Working(val toolKind: MascotToolKind) : AgentMascotState
    data object NeedsAttention : AgentMascotState
    data object Done : AgentMascotState
}

/** V4.5 分 Agent 独立微像素动画谱系，思考与工具态仍保留辨识特征。 */
internal enum class MascotSpecies {
    Claude,
    Gemini,
    Codex,
    Agy,
    Generic,
}

/** 30fps 限频间隔：微像素呼吸与形变在 30fps 与 120fps 观感一致，省绘制开销。 */
private const val MASCOT_FRAME_MS = 33L
private const val MIN_DWELL_MS = 650L
private const val DONE_PULSE_MS = 820L
private const val DONE_DURATION_SEC = 0.82f
private const val MORPH_DURATION_SEC = 0.28f
private const val TWO_PI = (2.0 * PI).toFloat()

/**
 * 零重组绘制期时钟：仅在允许动效且页面转场结束后推进，
 * 读数只在 `Canvas` 内消费，绝不触发顶栏重组。
 */
@Composable
private fun rememberMascotClock(running: Boolean): State<Float> {
    val seconds = remember { mutableFloatStateOf(0f) }
    val ambientMotion = LocalAmbientMotion.current
    val pageSettled = LocalPageTransitionSettled.current
    LaunchedEffect(running, ambientMotion, pageSettled) {
        if (!running || !ambientMotion || !pageSettled || !ValueAnimator.areAnimatorsEnabled()) {
            return@LaunchedEffect
        }
        val start = withFrameMillis { it }
        var lastUpdate = Long.MIN_VALUE
        while (true) {
            withFrameMillis { now ->
                val elapsed = now - start
                if (lastUpdate == Long.MIN_VALUE || elapsed - lastUpdate >= MASCOT_FRAME_MS) {
                    lastUpdate = elapsed
                    seconds.floatValue = elapsed / 1000f
                }
            }
        }
    }
    return seconds
}

/**
 * 弹性形变缩放曲线：`1.0 → 0.75 → 1.06 → 1.0`。
 */
internal fun mascotMorphScale(progress: Float): Float {
    val t = progress.coerceIn(0f, 1f)
    return when {
        t < 0.35f -> {
            val u = t / 0.35f
            1f - 0.25f * sin(u * PI.toFloat() * 0.5f)
        }
        t < 0.75f -> {
            val u = (t - 0.35f) / 0.40f
            0.75f + 0.31f * sin(u * PI.toFloat() * 0.5f)
        }
        else -> {
            val u = (t - 0.75f) / 0.25f
            1.06f - 0.06f * u
        }
    }
}

/** 根据 flavor 解析独立动画谱系（供绘制与单元测试校验）。 */
internal fun resolveMascotSpecies(flavor: String?): MascotSpecies =
    when (flavor?.trim()?.lowercase().orEmpty()) {
        "claude" -> MascotSpecies.Claude
        "gemini" -> MascotSpecies.Gemini
        "codex" -> MascotSpecies.Codex
        "agy" -> MascotSpecies.Agy
        else -> MascotSpecies.Generic
    }

/**
 * 16×16 圆角柔光微像素 Agent 吉祥物（V4.5 分 Agent 表达力升级）。
 *
 * - 纯 Compose `Canvas` 绘制，30fps 绘制期时钟，零顶栏重组；
 * - Claude（珊瑚暖橙小精灵）、Gemini（蓝紫青四芒星）、Codex（深石板终端 + 薄荷绿 `>_`）
 *   各自拥有 6 态专属微像素动画谱系，思考与工具调用期间依旧一眼认出是谁在干活；
 * - 内置 650ms 最小驻留防抖（`NeedsAttention` 最高优先级立即打断）与 ~0.82s `Done` 一次性收尾动画；
 * - 严格遵守 `LocalAmbientMotion` 与系统减弱动效。
 */
@Composable
fun AgentMascot(
    flavor: String?,
    state: AgentMascotState,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    /** 非空时在右下角绘制在线（绿）/ 离线（灰）微型状态点；二级大舞台可传 null。 */
    online: Boolean? = null,
) {
    val isDark = MaterialTheme.hapi.isDark
    val semantic = MaterialTheme.hapiSemantic
    val ambientMotion = LocalAmbientMotion.current && ValueAnimator.areAnimatorsEnabled()

    var displayedState by remember { mutableStateOf(state) }
    var lastCommittedAt by remember { mutableLongStateOf(0L) }
    var morphStartSec by remember { mutableFloatStateOf(-10f) }
    val clock = rememberMascotClock(running = true)

    LaunchedEffect(state) {
        if (state == displayedState) return@LaunchedEffect
        val nowMs = System.currentTimeMillis()
        val wasActive = displayedState is AgentMascotState.Thinking ||
            displayedState is AgentMascotState.Working

        when {
            state is AgentMascotState.NeedsAttention -> {
                displayedState = state
                lastCommittedAt = nowMs
                morphStartSec = clock.value
            }
            state is AgentMascotState.Idle && wasActive -> {
                displayedState = AgentMascotState.Done
                lastCommittedAt = nowMs
                morphStartSec = clock.value
                delay(DONE_PULSE_MS)
                displayedState = AgentMascotState.Idle
                lastCommittedAt = System.currentTimeMillis()
                morphStartSec = clock.value
            }
            else -> {
                val elapsed = nowMs - lastCommittedAt
                val wait = (MIN_DWELL_MS - elapsed).coerceAtLeast(0L)
                if (wait > 0L && displayedState !is AgentMascotState.Idle) {
                    delay(wait)
                }
                displayedState = state
                lastCommittedAt = System.currentTimeMillis()
                morphStartSec = clock.value
            }
        }
    }

    val palette = remember(flavor, isDark) { resolveMascotPalette(flavor, isDark) }
    val targetGlow = when (displayedState) {
        is AgentMascotState.NeedsAttention -> semantic.attention
        is AgentMascotState.Done -> if (palette.species == MascotSpecies.Claude) palette.primary else semantic.running
        else -> palette.glowTint
    }
    val glowColor by animateColorAsState(
        targetValue = targetGlow,
        animationSpec = Motion.effects(Motion.Standard),
        label = "mascot-glow-color",
    )
    val onlineColor = semantic.running
    val offlineColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    val dotBorderColor = MaterialTheme.colorScheme.background

    Canvas(
        modifier = modifier
            .size(size)
            .clearAndSetSemantics {},
    ) {
        val t = if (ambientMotion) clock.value else 0f
        val morphProgress = if (ambientMotion) {
            ((t - morphStartSec) / MORPH_DURATION_SEC).coerceIn(0f, 1f)
        } else {
            1f
        }
        val doneProgress = if (ambientMotion && displayedState is AgentMascotState.Done) {
            ((t - morphStartSec) / DONE_DURATION_SEC).coerceIn(0f, 1f)
        } else {
            0.55f
        }
        val morphScale = if (morphProgress < 1f) mascotMorphScale(morphProgress) else 1f

        // 背后径向柔光（NeedsAttention 叠温和琥珀脉冲）
        val baseGlowAlpha = if (isDark) 0.25f else 0.15f
        val glowAlpha = if (displayedState is AgentMascotState.NeedsAttention && ambientMotion) {
            val pulse = 0.5f + 0.5f * sin(t * TWO_PI / 1.3f)
            baseGlowAlpha * (0.85f + 0.70f * pulse)
        } else {
            baseGlowAlpha
        }
        val glowRadius = this.size.minDimension * 0.68f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(glowColor.copy(alpha = glowAlpha), Color.Transparent),
                center = center,
                radius = glowRadius,
            ),
            radius = glowRadius,
            center = center,
        )

        when (palette.species) {
            MascotSpecies.Claude -> drawClaudeMascot(
                state = displayedState,
                palette = palette,
                attentionColor = semantic.attention,
                t = t,
                morphScale = morphScale,
                doneProgress = doneProgress,
                ambientMotion = ambientMotion,
            )
            MascotSpecies.Gemini -> drawGeminiMascot(
                state = displayedState,
                palette = palette,
                attentionColor = semantic.attention,
                t = t,
                morphScale = morphScale,
                doneProgress = doneProgress,
                ambientMotion = ambientMotion,
            )
            MascotSpecies.Codex -> drawCodexMascot(
                state = displayedState,
                palette = palette,
                attentionColor = semantic.attention,
                t = t,
                morphScale = morphScale,
                doneProgress = doneProgress,
                ambientMotion = ambientMotion,
            )
            MascotSpecies.Agy,
            MascotSpecies.Generic -> drawStandardMascot(
                state = displayedState,
                palette = palette,
                attentionColor = semantic.attention,
                runningColor = semantic.running,
                t = t,
                morphScale = morphScale,
                ambientMotion = ambientMotion,
            )
        }

        // 顶栏态右下角在线/离线状态点（绿 = 在线，灰 = 离线）
        if (online != null) {
            val dotRadius = (this.size.minDimension * 0.12f).coerceIn(2.6.dp.toPx(), 4.5.dp.toPx())
            val dotCenter = Offset(
                x = this.size.width - dotRadius - 0.5.dp.toPx(),
                y = this.size.height - dotRadius - 0.5.dp.toPx(),
            )
            drawCircle(
                color = dotBorderColor.copy(alpha = 0.88f),
                radius = dotRadius + 1.2.dp.toPx(),
                center = dotCenter,
            )
            drawCircle(
                color = if (online) onlineColor else offlineColor,
                radius = dotRadius,
                center = dotCenter,
            )
        }
    }
}

// =========================================================== 1. Claude ==

private fun DrawScope.drawClaudeMascot(
    state: AgentMascotState,
    palette: MascotPalette,
    attentionColor: Color,
    t: Float,
    morphScale: Float,
    doneProgress: Float,
    ambientMotion: Boolean,
) {
    when (state) {
        is AgentMascotState.Idle -> {
            val breath = if (ambientMotion) sin(t * TWO_PI / 3.0f) else 0f
            val sx = (1f - 0.024f * breath) * morphScale
            val sy = (1f + 0.030f * breath) * morphScale
            // 不规则双击眨眼
            val blinkCycle = t % 5.4f
            val blink = ambientMotion && (blinkCycle in 4.55f..4.70f || blinkCycle in 4.82f..4.97f)
            // 偶发小脚轻点弹跳
            val tapCycle = t % 4.2f
            val footTap = ambientMotion && tapCycle in 2.0f..2.32f
            val tapLiftY = if (footTap) -this.size.height * 0.025f * sin(((tapCycle - 2.0f) / 0.32f) * PI.toFloat()) else 0f
            translate(top = tapLiftY) {
                scale(scaleX = sx, scaleY = sy, pivot = Offset(center.x, this.size.height * 0.85f)) {
                    drawClaudeBody(palette, blink = blink, eyeShiftX = 0, footTapLeft = footTap)
                }
            }
        }

        is AgentMascotState.Thinking -> {
            // 轻微歪头 ±6° + 2 颗上升像素点汇入右上小思考气泡
            val tilt = if (ambientMotion) sin(t * TWO_PI / 2.6f) * 6f else 4f
            rotate(degrees = tilt, pivot = Offset(center.x, this.size.height * 0.78f)) {
                scale(scale = 0.90f * morphScale, pivot = Offset(center.x * 0.92f, this.size.height * 0.72f)) {
                    drawClaudeBody(palette, blink = false, eyeShiftX = 1, footTapLeft = false)
                }
            }
            // 上升像素点 + 迷你思考泡
            val rise = if (ambientMotion) (t * 1.4f) % 1f else 0.5f
            val dot1Alpha = if (ambientMotion) (0.35f + 0.65f * sin(rise * PI.toFloat())) else 0.85f
            val dot2Alpha = if (ambientMotion) (0.35f + 0.65f * sin(((rise + 0.45f) % 1f) * PI.toFloat())) else 0.85f
            drawCell(11, 5, palette.highlight.copy(alpha = dot1Alpha))
            drawCell(12, 4, palette.highlight.copy(alpha = dot2Alpha))
            // 小思考泡
            for (c in 12..15) {
                drawCell(c, 1, palette.primary)
                drawCell(c, 2, palette.highlight)
            }
            drawCell(13, 0, palette.primary)
            drawCell(14, 0, palette.primary)
            val bubbleDot = if (ambientMotion) ((t * 3f).toInt() % 2) else 0
            drawCell(13 + bubbleDot, 2, palette.eye.copy(alpha = 0.85f))
        }

        is AgentMascotState.Working -> when (state.toolKind) {
            MascotToolKind.ReadSearch -> {
                // 眼睛左右追踪 + 放大镜在侧前方扫视
                val sweep = if (ambientMotion) sin(t * TWO_PI / 1.45f) else 0.35f
                val eyeShift = when {
                    sweep > 0.3f -> 1
                    sweep < -0.3f -> -1
                    else -> 0
                }
                scale(scale = 0.92f * morphScale, pivot = center) {
                    drawClaudeBody(palette, blink = false, eyeShiftX = eyeShift, footTapLeft = false)
                }
                val magX = sweep * (this.size.width * 0.14f)
                translate(left = magX, top = this.size.height * 0.04f) {
                    drawMiniMagnifier(
                        originCol = 9,
                        originRow = 6,
                        rimColor = palette.highlight,
                        glassColor = Color(0xCCFFF4EE),
                        handleColor = palette.secondary,
                    )
                }
            }

            MascotToolKind.EditCommand -> {
                // 轻前倾 + 两拍扳手扭动 + 微像素火花
                val cycle = if (ambientMotion) (t % 1.0f) else 0.25f
                val beat = when {
                    cycle < 0.25f -> sin((cycle / 0.25f) * PI.toFloat())
                    cycle < 0.50f -> sin(((cycle - 0.25f) / 0.25f) * PI.toFloat())
                    else -> 0f
                }
                rotate(degrees = 4.5f + beat * 2.5f, pivot = Offset(center.x, this.size.height * 0.8f)) {
                    scale(scale = 0.90f * morphScale, pivot = center) {
                        drawClaudeBody(palette, blink = false, eyeShiftX = 1, footTapLeft = false)
                    }
                }
                rotate(degrees = -12f + beat * 26f, pivot = Offset(this.size.width * 0.76f, this.size.height * 0.42f)) {
                    drawMiniWrench(
                        originCol = 10,
                        originRow = 3,
                        metal = palette.highlight,
                        shaft = palette.secondary,
                    )
                }
                if (beat > 0.65f) {
                    drawCell(14, 1, Color(0xFFFFE082))
                    drawCell(15, 3, palette.highlight)
                }
            }
        }

        is AgentMascotState.NeedsAttention -> {
            // 双臂快速挥两下后短停 + 琥珀叹号脉冲
            val cycle = if (ambientMotion) (t % 1.6f) else 0.2f
            val waveUp = if (ambientMotion && cycle < 0.72f) {
                ((cycle / 0.18f).toInt() % 2) == 0
            } else {
                true
            }
            val bobY = if (ambientMotion && cycle < 0.72f) -this.size.height * 0.035f else 0f
            translate(top = bobY) {
                scale(scale = morphScale, pivot = center) {
                    drawClaudeBody(palette, blink = false, eyeShiftX = 0, footTapLeft = false)
                    val armRow = if (waveUp) 4 else 6
                    drawCell(1, armRow, palette.primary)
                    drawCell(2, armRow + 1, palette.primary)
                    drawCell(14, armRow, palette.primary)
                    drawCell(13, armRow + 1, palette.primary)
                }
            }
            val pulseAlpha = if (ambientMotion) 0.60f + 0.40f * sin(t * TWO_PI / 0.9f) else 1f
            drawCell(13, 0, attentionColor.copy(alpha = pulseAlpha))
            drawCell(13, 1, attentionColor.copy(alpha = pulseAlpha))
            drawCell(13, 3, attentionColor.copy(alpha = pulseAlpha))
        }

        is AgentMascotState.Done -> {
            // 下蹲蓄力 → 轻跳 → 软落回弹 + 2 颗珊瑚星芒
            val p = doneProgress
            val (sx, sy, offsetY) = when {
                p < 0.22f -> {
                    val u = p / 0.22f
                    Triple(1f + 0.10f * u, 1f - 0.14f * u, this.size.height * 0.04f * u)
                }
                p < 0.64f -> {
                    val u = (p - 0.22f) / 0.42f
                    val arc = sin(u * PI.toFloat())
                    Triple(1f - 0.05f * arc, 1f + 0.08f * arc, -this.size.height * 0.15f * arc)
                }
                else -> {
                    val u = (p - 0.64f) / 0.36f
                    val land = sin(u * PI.toFloat())
                    Triple(1f + 0.08f * land, 1f - 0.09f * land, this.size.height * 0.02f * land)
                }
            }
            translate(top = offsetY) {
                scale(scaleX = sx * morphScale, scaleY = sy * morphScale, pivot = Offset(center.x, this.size.height * 0.85f)) {
                    drawClaudeBody(palette, blink = false, eyeShiftX = 0, footTapLeft = false)
                }
            }
            if (p in 0.25f..0.92f) {
                val sparkAlpha = sin(((p - 0.25f) / 0.67f) * PI.toFloat()).coerceIn(0f, 1f)
                drawCell(2, 2, palette.highlight.copy(alpha = sparkAlpha))
                drawCell(13, 1, palette.primary.copy(alpha = sparkAlpha))
                drawCell(14, 2, palette.highlight.copy(alpha = sparkAlpha * 0.85f))
            }
        }
    }
}

private fun DrawScope.drawClaudeBody(
    palette: MascotPalette,
    blink: Boolean,
    eyeShiftX: Int,
    footTapLeft: Boolean,
) {
    for (r in 0 until 16) {
        val line = GRID_CLAUDE[r]
        for (c in 0 until 16) {
            val ch = line[c]
            if (ch == '.' || ch == 'E') continue
            // 偶发轻点脚：抬起左侧第一条腿的最后一格
            if (footTapLeft && r == 13 && c in 3..4) continue
            val color = when (ch) {
                'P' -> palette.primary
                'S' -> palette.secondary
                'H' -> palette.highlight
                else -> continue
            }
            drawCell(c, r, color)
        }
    }
    // 独立绘制眼睛以支持追踪偏移与眨眼
    val leftEyeCol = (5 + eyeShiftX).coerceIn(4, 6)
    val rightEyeCol = (10 + eyeShiftX).coerceIn(9, 11)
    if (blink) {
        drawCell(leftEyeCol, 7, palette.secondary)
        drawCell(rightEyeCol, 7, palette.secondary)
    } else {
        drawCell(leftEyeCol, 6, palette.eye)
        drawCell(leftEyeCol, 7, palette.eye)
        drawCell(rightEyeCol, 6, palette.eye)
        drawCell(rightEyeCol, 7, palette.eye)
    }
}

// =========================================================== 2. Gemini ==

private val GEMINI_BLUE = Color(0xFF5B9BFF)
private val GEMINI_VIOLET = Color(0xFF9C6BFF)
private val GEMINI_CYAN = Color(0xFF45D8E8)

private fun geminiGradientColor(col: Int, row: Int, flow: Float): Color {
    val pos = (((col + row) / 30f + flow) % 1f + 1f) % 1f
    return when {
        pos < 0.333f -> lerp(GEMINI_BLUE, GEMINI_VIOLET, pos / 0.333f)
        pos < 0.666f -> lerp(GEMINI_VIOLET, GEMINI_CYAN, (pos - 0.333f) / 0.333f)
        else -> lerp(GEMINI_CYAN, GEMINI_BLUE, (pos - 0.666f) / 0.334f)
    }
}

private fun DrawScope.drawGeminiStar(
    flow: Float,
    tintOverride: Color? = null,
    coreAlpha: Float = 0.92f,
) {
    for (r in 0 until 16) {
        val line = GRID_GEMINI[r]
        for (c in 0 until 16) {
            val ch = line[c]
            if (ch == '.') continue
            val color = when (ch) {
                'H', 'E' -> Color.White.copy(alpha = coreAlpha)
                else -> {
                    val base = geminiGradientColor(c, r, flow)
                    if (tintOverride != null) lerp(base, tintOverride, 0.72f) else base
                }
            }
            drawCell(c, r, color)
        }
    }
}

private fun DrawScope.drawGeminiMascot(
    state: AgentMascotState,
    palette: MascotPalette,
    attentionColor: Color,
    t: Float,
    morphScale: Float,
    doneProgress: Float,
    ambientMotion: Boolean,
) {
    val flow = if (ambientMotion) t * 0.22f else 0.15f
    when (state) {
        is AgentMascotState.Idle -> {
            val breath = if (ambientMotion) 0.985f + 0.03f * sin(t * TWO_PI / 3.1f) else 1f
            scale(scale = breath * morphScale, pivot = center) {
                drawGeminiStar(flow = flow)
            }
            // 四角交替微闪星点
            val twinkleA = if (ambientMotion) 0.20f + 0.80f * ((sin(t * TWO_PI / 2.2f) + 1f) * 0.5f) else 0.7f
            val twinkleB = if (ambientMotion) 0.20f + 0.80f * ((sin(t * TWO_PI / 2.2f + PI.toFloat()) + 1f) * 0.5f) else 0.4f
            drawCell(2, 2, GEMINI_CYAN.copy(alpha = twinkleA))
            drawCell(13, 13, GEMINI_VIOLET.copy(alpha = twinkleA))
            drawCell(13, 2, GEMINI_BLUE.copy(alpha = twinkleB))
            drawCell(2, 13, Color.White.copy(alpha = twinkleB * 0.8f))
        }

        is AgentMascotState.Thinking -> {
            // 温和慢旋转 + 2 颗错相环绕/闪烁小星
            val angle = if (ambientMotion) (t * 28f) % 360f else 12f
            rotate(degrees = angle, pivot = center) {
                scale(scale = 0.84f * morphScale, pivot = center) {
                    drawGeminiStar(flow = flow * 1.4f)
                }
            }
            val orbitA = if (ambientMotion) t * 2.1f else 0.5f
            val orbitB = orbitA + PI.toFloat() * 0.85f
            val cell = this.size.minDimension / 16f
            val r = this.size.minDimension * 0.40f
            listOf(orbitA to GEMINI_CYAN, orbitB to GEMINI_VIOLET).forEachIndexed { idx, (theta, col) ->
                val bx = center.x + cos(theta) * r
                val by = center.y + sin(theta) * r
                val blink = if (ambientMotion) 0.35f + 0.65f * ((sin(t * 5.2f + idx * 1.9f) + 1f) * 0.5f) else 0.85f
                drawRoundRect(
                    color = col.copy(alpha = blink),
                    topLeft = Offset(bx - cell * 0.65f, by - cell * 0.65f),
                    size = Size(cell * 1.3f, cell * 1.3f),
                    cornerRadius = CornerRadius(cell * 0.4f, cell * 0.4f),
                )
            }
        }

        is AgentMascotState.Working -> when (state.toolKind) {
            MascotToolKind.ReadSearch -> {
                // 主星微缩居中 + 发光外环弧 + 迷你放大镜沿外轨滑行
                scale(scale = 0.68f * morphScale, pivot = center) {
                    drawGeminiStar(flow = flow * 1.5f)
                }
                val startDeg = if (ambientMotion) (t * 110f) % 360f else -45f
                val arcInset = this.size.minDimension * 0.10f
                drawArc(
                    color = GEMINI_CYAN.copy(alpha = 0.68f),
                    startAngle = startDeg,
                    sweepAngle = 115f,
                    useCenter = false,
                    topLeft = Offset(arcInset, arcInset),
                    size = Size(this.size.width - arcInset * 2f, this.size.height - arcInset * 2f),
                    style = Stroke(width = this.size.minDimension * 0.055f, cap = StrokeCap.Round),
                )
                val theta = Math.toRadians((startDeg + 115f).toDouble()).toFloat()
                val orbitR = this.size.minDimension * 0.25f
                translate(left = cos(theta) * orbitR, top = sin(theta) * orbitR) {
                    drawMiniMagnifier(
                        originCol = 6,
                        originRow = 6,
                        rimColor = Color.White,
                        glassColor = GEMINI_CYAN.copy(alpha = 0.72f),
                        handleColor = GEMINI_VIOLET,
                    )
                }
            }

            MascotToolKind.EditCommand -> {
                // 节拍脉冲 + 步进旋转 + 角落扳手轻击与光点
                val beat = if (ambientMotion) ((sin(t * TWO_PI / 0.85f) + 1f) * 0.5f) else 0.5f
                val stepDeg = if (ambientMotion) floor(t / 0.85f) * 15f % 360f else 15f
                rotate(degrees = stepDeg, pivot = center) {
                    scale(scale = (0.78f + 0.08f * beat) * morphScale, pivot = center) {
                        drawGeminiStar(flow = flow * 1.6f)
                    }
                }
                rotate(degrees = -10f + beat * 22f, pivot = Offset(this.size.width * 0.76f, this.size.height * 0.38f)) {
                    drawMiniWrench(
                        originCol = 10,
                        originRow = 3,
                        metal = Color.White,
                        shaft = GEMINI_VIOLET,
                    )
                }
                if (beat > 0.72f) {
                    drawCell(2, 12, GEMINI_CYAN)
                    drawCell(14, 1, Color.White)
                }
            }
        }

        is AgentMascotState.NeedsAttention -> {
            // 暖琥珀金脉冲 + 快速双抖 + 扩散柔光环波
            val cycle = if (ambientMotion) (t % 1.4f) else 0.2f
            val shiver = if (ambientMotion && cycle < 0.42f) {
                sin(cycle * 48f) * (this.size.width * 0.045f)
            } else {
                0f
            }
            val ringP = if (ambientMotion) (t % 1.2f) / 1.2f else 0.45f
            drawCircle(
                color = attentionColor.copy(alpha = (1f - ringP) * 0.65f),
                radius = this.size.minDimension * (0.28f + 0.24f * ringP),
                center = center,
                style = Stroke(width = this.size.minDimension * 0.05f),
            )
            translate(left = shiver) {
                scale(scale = 0.92f * morphScale, pivot = center) {
                    drawGeminiStar(flow = flow, tintOverride = attentionColor)
                }
            }
        }

        is AgentMascotState.Done -> {
            // 加速 90° 旋转闪耀 + 星芒放射
            val p = doneProgress
            val ease = 1f - (1f - p).pow(3)
            val flare = sin(p * PI.toFloat())
            rotate(degrees = ease * 90f, pivot = center) {
                scale(scale = (1f + 0.12f * flare) * morphScale, pivot = center) {
                    drawGeminiStar(flow = flow + p * 0.5f, coreAlpha = 1f)
                }
            }
            if (flare > 0.2f) {
                val rayAlpha = flare * 0.85f
                drawCell(2, 2, Color.White.copy(alpha = rayAlpha))
                drawCell(13, 2, GEMINI_CYAN.copy(alpha = rayAlpha))
                drawCell(2, 13, GEMINI_VIOLET.copy(alpha = rayAlpha))
                drawCell(13, 13, Color.White.copy(alpha = rayAlpha))
            }
        }
    }
}

// =========================================================== 3. Codex ==

private val CODEX_HOUSING = Color(0xFF2B3440)
private val CODEX_HOUSING_DARK = Color(0xFF1A212A)
private val CODEX_HOUSING_HIGHLIGHT = Color(0xFF536070)
private val CODEX_SCREEN_BG = Color(0xFF101916)
private val CODEX_MINT = Color(0xFF4BE898)
private val CODEX_MINT_DIM = Color(0xFF289660)

private fun DrawScope.drawCodexHousing() {
    // 顶部天线
    drawCell(7, 1, CODEX_MINT)
    drawCell(8, 1, CODEX_MINT)
    drawCell(7, 2, CODEX_HOUSING_HIGHLIGHT)
    drawCell(8, 2, CODEX_HOUSING_HIGHLIGHT)
    // 深石板圆角外壳（col 2..13, row 3..11）
    for (r in 3..11) {
        for (c in 2..13) {
            val isBorder = r == 3 || r == 11 || c == 2 || c == 13
            val color = when {
                r == 3 && c in 4..6 -> CODEX_HOUSING_HIGHLIGHT
                isBorder -> CODEX_HOUSING
                else -> CODEX_SCREEN_BG
            }
            drawCell(c, r, color)
        }
    }
    // 底座小脚
    for (c in 4..11) drawCell(c, 12, CODEX_HOUSING_DARK)
    drawCell(4, 13, CODEX_HOUSING)
    drawCell(5, 13, CODEX_HOUSING)
    drawCell(10, 13, CODEX_HOUSING)
    drawCell(11, 13, CODEX_HOUSING)
}

private fun DrawScope.drawCodexPromptFace(
    showCursor: Boolean,
    relaxedBlink: Boolean,
    mintColor: Color = CODEX_MINT,
) {
    if (relaxedBlink) {
        // 轻松眨眼 `— —`
        drawCell(4, 7, mintColor)
        drawCell(5, 7, mintColor)
        drawCell(6, 7, mintColor)
        drawCell(9, 7, mintColor)
        drawCell(10, 7, mintColor)
        drawCell(11, 7, mintColor)
        return
    }
    // `>` 符号（col 4..6, row 5..9）
    drawCell(4, 5, mintColor)
    drawCell(5, 6, mintColor)
    drawCell(6, 7, mintColor)
    drawCell(5, 8, mintColor)
    drawCell(4, 9, mintColor)
    // `_` 光标（col 8..10, row 9）
    if (showCursor) {
        drawCell(8, 9, mintColor)
        drawCell(9, 9, mintColor)
        drawCell(10, 9, mintColor)
    }
}

private fun DrawScope.drawCodexMascot(
    state: AgentMascotState,
    palette: MascotPalette,
    attentionColor: Color,
    t: Float,
    morphScale: Float,
    doneProgress: Float,
    ambientMotion: Boolean,
) {
    when (state) {
        is AgentMascotState.Idle -> {
            // 温和上下悬浮 + 闪烁 `_` 光标 + 偶发 `— —` 眨眼
            val floatY = if (ambientMotion) sin(t * TWO_PI / 2.6f) * (this.size.height * 0.04f) else 0f
            val showCursor = !ambientMotion || (t % 1.0f) < 0.56f
            val relaxedBlink = ambientMotion && (t % 5.2f) > 4.92f
            translate(top = floatY) {
                scale(scale = morphScale, pivot = center) {
                    drawCodexHousing()
                    drawCodexPromptFace(showCursor = showCursor, relaxedBlink = relaxedBlink)
                }
            }
        }

        is AgentMascotState.Thinking -> {
            // 屏幕内 3 颗滚波像素点 + 细水平扫描线自上而下掠过
            scale(scale = morphScale, pivot = center) {
                drawCodexHousing()
                val scanRow = if (ambientMotion) 4 + ((t * 5f).toInt() % 6) else 6
                for (c in 3..12) {
                    drawCell(c, scanRow, CODEX_MINT_DIM.copy(alpha = 0.28f))
                }
                val phase = if (ambientMotion) t * 5.2f else 0.6f
                intArrayOf(5, 8, 11).forEachIndexed { idx, col ->
                    val wave = (sin(phase - idx * 1.35f) + 1f) * 0.5f
                    val row = if (ambientMotion && wave > 0.72f) 6 else 7
                    drawCell(col, row, CODEX_MINT.copy(alpha = 0.35f + 0.65f * wave))
                }
            }
        }

        is AgentMascotState.Working -> when (state.toolKind) {
            MascotToolKind.ReadSearch -> {
                // 屏幕内快滚短代码条 + 右侧放大镜平扫
                scale(scale = 0.94f * morphScale, pivot = center) {
                    drawCodexHousing()
                    val scrollTick = if (ambientMotion) (t * 6f).toInt() else 0
                    val barLengths = intArrayOf(5, 7, 4, 6, 8, 5)
                    for (r in 4..9) {
                        val len = barLengths[(r + scrollTick) % barLengths.size]
                        for (i in 0 until len) {
                            val alpha = if (i < 2) 0.92f else 0.55f
                            drawCell(4 + i, r, CODEX_MINT.copy(alpha = alpha))
                        }
                    }
                }
                val shiftY = if (ambientMotion) sin(t * TWO_PI / 1.3f) * (this.size.height * 0.08f) else 0f
                translate(top = shiftY) {
                    drawMiniMagnifier(
                        originCol = 10,
                        originRow = 5,
                        rimColor = CODEX_MINT,
                        glassColor = Color(0xAAE8FFF2),
                        handleColor = CODEX_HOUSING_HIGHLIGHT,
                    )
                }
            }

            MascotToolKind.EditCommand -> {
                // 提示符急闪 + 角落扳手轻敲配 1px 后坐震动
                val cycle = if (ambientMotion) (t % 0.72f) else 0.15f
                val tapPeak = cycle < 0.18f
                val recoilX = if (ambientMotion && tapPeak) -this.size.width / 16f else 0f
                val promptFlash = !ambientMotion || ((t * 7f).toInt() % 2 == 0)
                translate(left = recoilX) {
                    scale(scale = 0.94f * morphScale, pivot = center) {
                        drawCodexHousing()
                        drawCodexPromptFace(
                            showCursor = promptFlash,
                            relaxedBlink = false,
                            mintColor = if (promptFlash) Color(0xFFB8FFD8) else CODEX_MINT,
                        )
                    }
                }
                val wrenchDeg = if (tapPeak) 18f else -10f
                rotate(degrees = wrenchDeg, pivot = Offset(this.size.width * 0.78f, this.size.height * 0.36f)) {
                    drawMiniWrench(
                        originCol = 10,
                        originRow = 2,
                        metal = CODEX_MINT,
                        shaft = CODEX_HOUSING_HIGHLIGHT,
                    )
                }
            }
        }

        is AgentMascotState.NeedsAttention -> {
            // 屏幕切为琥珀 `!` 心跳脉冲 + 轻机身轻撞
            val pulse = if (ambientMotion) 0.5f + 0.5f * sin(t * TWO_PI / 0.95f) else 1f
            val nudgeX = if (ambientMotion && (t % 1.4f) < 0.24f) {
                sin((t % 1.4f) / 0.24f * TWO_PI) * (this.size.width * 0.04f)
            } else {
                0f
            }
            translate(left = nudgeX) {
                scale(scale = (0.97f + 0.05f * pulse) * morphScale, pivot = center) {
                    drawCodexHousing()
                    val alert = attentionColor.copy(alpha = 0.65f + 0.35f * pulse)
                    // 居中 `!`
                    drawCell(7, 4, alert)
                    drawCell(8, 4, alert)
                    drawCell(7, 5, alert)
                    drawCell(8, 5, alert)
                    drawCell(7, 6, alert)
                    drawCell(8, 6, alert)
                    drawCell(7, 7, alert)
                    drawCell(8, 7, alert)
                    drawCell(7, 9, alert)
                    drawCell(8, 9, alert)
                }
            }
        }

        is AgentMascotState.Done -> {
            // 屏幕闪出薄荷像素对勾 `✓` + 小跳 + 顶部薄荷圆点弹出
            val p = doneProgress
            val hop = sin(p * PI.toFloat())
            translate(top = -this.size.height * 0.11f * hop) {
                scale(scale = morphScale, pivot = center) {
                    drawCodexHousing()
                    // 屏幕内 `✓`
                    drawCell(5, 7, CODEX_MINT)
                    drawCell(6, 8, CODEX_MINT)
                    drawCell(7, 9, CODEX_MINT)
                    drawCell(8, 8, CODEX_MINT)
                    drawCell(9, 7, CODEX_MINT)
                    drawCell(10, 6, CODEX_MINT)
                    drawCell(11, 5, Color(0xFFD6FFE8))
                }
            }
            if (p in 0.15f..0.85f) {
                val popP = (p - 0.15f) / 0.70f
                val popAlpha = sin(popP * PI.toFloat()).coerceIn(0f, 1f)
                drawCell(4, 0, CODEX_MINT.copy(alpha = popAlpha))
                drawCell(11, 0, Color(0xFFB8FFD8).copy(alpha = popAlpha))
            }
        }
    }
}

// =================================================== 4. Agy & Generic ==

private fun DrawScope.drawStandardMascot(
    state: AgentMascotState,
    palette: MascotPalette,
    attentionColor: Color,
    runningColor: Color,
    t: Float,
    morphScale: Float,
    ambientMotion: Boolean,
) {
    val floatY = if (ambientMotion && palette.floats) {
        sin(t * TWO_PI / 2.6f) * (this.size.height * 0.045f)
    } else {
        0f
    }
    when (state) {
        is AgentMascotState.Idle -> {
            val breath = if (ambientMotion) 0.99f + 0.03f * sin(t * TWO_PI / 3.2f) else 1f
            val blink = ambientMotion && ((t % 4.8f) > 4.62f)
            translate(top = floatY) {
                scale(scale = breath * morphScale, pivot = center) {
                    drawPixelGrid(palette.grid, palette, blink = blink, raisedArms = false)
                }
            }
        }

        is AgentMascotState.Thinking -> {
            translate(top = floatY * 0.7f) {
                scale(scale = morphScale, pivot = center) {
                    drawThoughtBubbleGrid(
                        primary = palette.primary,
                        accent = palette.secondary,
                        dotColor = palette.highlight,
                        seconds = t,
                        ambientMotion = ambientMotion,
                    )
                }
            }
        }

        is AgentMascotState.Working -> {
            translate(top = floatY * 0.6f) {
                scale(scale = morphScale, pivot = center) {
                    when (state.toolKind) {
                        MascotToolKind.ReadSearch -> {
                            val sweepX = if (ambientMotion) {
                                sin(t * TWO_PI / 1.5f) * (this.size.width * 0.07f)
                            } else {
                                0f
                            }
                            translate(left = sweepX) {
                                drawMagnifierGrid(palette.primary, palette.secondary, palette.highlight)
                            }
                        }
                        MascotToolKind.EditCommand -> {
                            val twistDeg = if (ambientMotion) {
                                sin(t * TWO_PI / 0.9f) * 14f
                            } else {
                                0f
                            }
                            rotate(degrees = twistDeg, pivot = center) {
                                drawWrenchGrid(palette.primary, palette.secondary, palette.highlight)
                            }
                        }
                    }
                }
            }
        }

        is AgentMascotState.NeedsAttention -> {
            val bobY = if (ambientMotion) -abs(sin(t * TWO_PI / 1.1f)) * (this.size.height * 0.05f) else 0f
            translate(top = bobY) {
                scale(scale = morphScale, pivot = center) {
                    drawPixelGrid(palette.grid, palette, blink = false, raisedArms = true, attentionAccent = attentionColor)
                }
            }
        }

        is AgentMascotState.Done -> {
            val bounce = if (ambientMotion) 1f + 0.06f * sin(t * TWO_PI / 0.5f) else 1f
            scale(scale = bounce * morphScale, pivot = center) {
                drawCheckmarkGrid(primary = runningColor, highlight = palette.highlight)
            }
        }
    }
}

// =========================================================== Helpers ==

private data class MascotPalette(
    val species: MascotSpecies,
    val primary: Color,
    val secondary: Color,
    val highlight: Color,
    val eye: Color,
    val glowTint: Color,
    val grid: Array<String>,
    val floats: Boolean = false,
)

private fun resolveMascotPalette(flavor: String?, isDark: Boolean): MascotPalette {
    val eyeColor = if (isDark) Color(0xFFFDF8F2) else Color(0xFF1F2329)
    val brightHighlight = Color(0xFFFFFFFF).copy(alpha = if (isDark) 0.90f else 0.78f)
    return when (flavor?.trim()?.lowercase().orEmpty()) {
        "claude" -> MascotPalette(
            species = MascotSpecies.Claude,
            primary = Color(0xFFE07A5F),
            secondary = Color(0xFFC85D43),
            highlight = Color(0xFFF6C2B0),
            eye = Color(0xFF231815),
            glowTint = Color(0xFFE07A5F),
            grid = GRID_CLAUDE,
        )
        "codex" -> MascotPalette(
            species = MascotSpecies.Codex,
            primary = CODEX_MINT,
            secondary = CODEX_HOUSING,
            highlight = Color(0xFF9DEBC0),
            eye = CODEX_MINT,
            glowTint = CODEX_MINT,
            grid = GRID_HELPER,
            floats = true,
        )
        "gemini" -> MascotPalette(
            species = MascotSpecies.Gemini,
            primary = GEMINI_BLUE,
            secondary = GEMINI_VIOLET,
            highlight = brightHighlight,
            eye = brightHighlight,
            glowTint = GEMINI_BLUE,
            grid = GRID_GEMINI,
        )
        "agy" -> MascotPalette(
            species = MascotSpecies.Agy,
            primary = Color(0xFF56CCE0),
            secondary = Color(0xFF8A7CFF),
            highlight = brightHighlight,
            eye = Color(0xFF1A2833),
            glowTint = Color(0xFF56CCE0),
            grid = GRID_AGY,
            floats = true,
        )
        "cursor" -> MascotPalette(
            species = MascotSpecies.Generic,
            primary = if (isDark) Color(0xFF8FB3FF) else Color(0xFF3E6CE0),
            secondary = if (isDark) Color(0xFF5E82CC) else Color(0xFF294CA8),
            highlight = brightHighlight,
            eye = eyeColor,
            glowTint = if (isDark) Color(0xFF8FB3FF) else Color(0xFF3E6CE0),
            grid = GRID_HELPER,
        )
        "grok" -> MascotPalette(
            species = MascotSpecies.Generic,
            primary = if (isDark) Color(0xFFD2D8E0) else Color(0xFF3A414A),
            secondary = if (isDark) Color(0xFF949EAA) else Color(0xFF5C6570),
            highlight = brightHighlight,
            eye = if (isDark) Color(0xFF16191D) else Color(0xFFF7F9FC),
            glowTint = if (isDark) Color(0xFFD2D8E0) else Color(0xFF3A414A),
            grid = GRID_HELPER,
        )
        "kimi" -> MascotPalette(
            species = MascotSpecies.Generic,
            primary = Color(0xFF4A90E2),
            secondary = Color(0xFF2F69B2),
            highlight = brightHighlight,
            eye = eyeColor,
            glowTint = Color(0xFF4A90E2),
            grid = GRID_HELPER,
        )
        "opencode" -> MascotPalette(
            species = MascotSpecies.Generic,
            primary = Color(0xFF4FB3A2),
            secondary = Color(0xFF328275),
            highlight = brightHighlight,
            eye = eyeColor,
            glowTint = Color(0xFF4FB3A2),
            grid = GRID_HELPER,
        )
        "pi" -> MascotPalette(
            species = MascotSpecies.Generic,
            primary = Color(0xFFB37EE5),
            secondary = Color(0xFF8455B8),
            highlight = brightHighlight,
            eye = eyeColor,
            glowTint = Color(0xFFB37EE5),
            grid = GRID_HELPER,
        )
        "copilot" -> MascotPalette(
            species = MascotSpecies.Generic,
            primary = if (isDark) Color(0xFF79C0FF) else Color(0xFF2F6FE4),
            secondary = if (isDark) Color(0xFF4886C4) else Color(0xFF1F4FA8),
            highlight = brightHighlight,
            eye = eyeColor,
            glowTint = if (isDark) Color(0xFF79C0FF) else Color(0xFF2F6FE4),
            grid = GRID_HELPER,
        )
        else -> MascotPalette(
            species = MascotSpecies.Generic,
            primary = if (isDark) Color(0xFF9AA8BA) else Color(0xFF667486),
            secondary = if (isDark) Color(0xFF728091) else Color(0xFF4B5665),
            highlight = brightHighlight,
            eye = eyeColor,
            glowTint = if (isDark) Color(0xFF9AA8BA) else Color(0xFF667486),
            grid = GRID_HELPER,
        )
    }
}

private fun DrawScope.drawCell(col: Int, row: Int, color: Color) {
    if (col !in 0..15 || row !in 0..15) return
    val cell = this.size.minDimension / 16f
    val pad = cell * 0.08f
    val radius = cell * 0.28f
    drawRoundRect(
        color = color,
        topLeft = Offset(col * cell + pad, row * cell + pad),
        size = Size(cell - pad * 2f, cell - pad * 2f),
        cornerRadius = CornerRadius(radius, radius),
    )
}

private fun DrawScope.drawMiniMagnifier(
    originCol: Int,
    originRow: Int,
    rimColor: Color,
    glassColor: Color,
    handleColor: Color,
) {
    drawCell(originCol + 1, originRow, rimColor)
    drawCell(originCol + 2, originRow, rimColor)
    drawCell(originCol, originRow + 1, rimColor)
    drawCell(originCol + 1, originRow + 1, glassColor)
    drawCell(originCol + 2, originRow + 1, glassColor)
    drawCell(originCol + 3, originRow + 1, rimColor)
    drawCell(originCol, originRow + 2, rimColor)
    drawCell(originCol + 1, originRow + 2, glassColor)
    drawCell(originCol + 2, originRow + 2, glassColor)
    drawCell(originCol + 3, originRow + 2, rimColor)
    drawCell(originCol + 1, originRow + 3, rimColor)
    drawCell(originCol + 2, originRow + 3, rimColor)
    drawCell(originCol + 3, originRow + 3, handleColor)
    drawCell(originCol + 4, originRow + 4, handleColor)
    drawCell(originCol + 5, originRow + 5, handleColor)
}

private fun DrawScope.drawMiniWrench(
    originCol: Int,
    originRow: Int,
    metal: Color,
    shaft: Color,
) {
    drawCell(originCol + 2, originRow, metal)
    drawCell(originCol + 4, originRow, metal)
    drawCell(originCol + 2, originRow + 1, metal)
    drawCell(originCol + 3, originRow + 1, metal)
    drawCell(originCol + 4, originRow + 1, metal)
    drawCell(originCol + 2, originRow + 2, shaft)
    drawCell(originCol + 1, originRow + 3, shaft)
    drawCell(originCol, originRow + 4, shaft)
}

private fun DrawScope.drawPixelGrid(
    grid: Array<String>,
    palette: MascotPalette,
    blink: Boolean,
    raisedArms: Boolean,
    attentionAccent: Color? = null,
) {
    for (r in 0 until 16) {
        val line = grid[r]
        for (c in 0 until 16) {
            val ch = line[c]
            if (ch == '.') continue
            val color = when (ch) {
                'P' -> palette.primary
                'S' -> palette.secondary
                'H' -> palette.highlight
                'E' -> if (blink) palette.secondary else palette.eye
                else -> continue
            }
            drawCell(c, r, color)
        }
    }
    if (raisedArms) {
        drawCell(1, 5, palette.primary)
        drawCell(2, 6, palette.primary)
        drawCell(14, 5, palette.primary)
        drawCell(13, 6, palette.primary)
        val accent = attentionAccent ?: palette.highlight
        drawCell(13, 1, accent)
        drawCell(13, 2, accent)
        drawCell(13, 4, accent)
    }
}

private fun DrawScope.drawThoughtBubbleGrid(
    primary: Color,
    accent: Color,
    dotColor: Color,
    seconds: Float,
    ambientMotion: Boolean,
) {
    for (r in 0 until 16) {
        val line = GRID_THOUGHT_BUBBLE[r]
        for (c in 0 until 16) {
            when (line[c]) {
                'P' -> drawCell(c, r, primary)
                'S' -> drawCell(c, r, accent)
            }
        }
    }
    val phase = if (ambientMotion) seconds * 5.2f else 0f
    val dotCols = intArrayOf(5, 8, 11)
    dotCols.forEachIndexed { idx, col ->
        val wave = (sin(phase - idx * 1.4f) + 1f) * 0.5f
        val alpha = 0.30f + 0.70f * wave
        val rowOffset = if (ambientMotion && wave > 0.75f) 6 else 7
        drawCell(col, rowOffset, dotColor.copy(alpha = alpha))
    }
}

private fun DrawScope.drawMagnifierGrid(primary: Color, secondary: Color, highlight: Color) {
    for (r in 0 until 16) {
        val line = GRID_MAGNIFIER[r]
        for (c in 0 until 16) {
            when (line[c]) {
                'P' -> drawCell(c, r, primary)
                'S' -> drawCell(c, r, secondary)
                'H' -> drawCell(c, r, highlight)
            }
        }
    }
}

private fun DrawScope.drawWrenchGrid(primary: Color, secondary: Color, highlight: Color) {
    for (r in 0 until 16) {
        val line = GRID_WRENCH[r]
        for (c in 0 until 16) {
            when (line[c]) {
                'P' -> drawCell(c, r, primary)
                'S' -> drawCell(c, r, secondary)
                'H' -> drawCell(c, r, highlight)
            }
        }
    }
}

private fun DrawScope.drawCheckmarkGrid(primary: Color, highlight: Color) {
    for (r in 0 until 16) {
        val line = GRID_CHECKMARK[r]
        for (c in 0 until 16) {
            when (line[c]) {
                'P' -> drawCell(c, r, primary)
                'H' -> drawCell(c, r, highlight)
            }
        }
    }
}

// ------------------------------------------------------ 16×16 像素点阵 --

private val GRID_CLAUDE = arrayOf(
    "................",
    "................",
    "....PP....PP....",
    "...PPPPPPPPPP...",
    "..PPPHPPPPPPPP..",
    "..PPPPPPPPPPPP..",
    "..PPPEPPPPEPPP..",
    "..PPPEPPPPEPPP..",
    ".PPPPPPPPPPPPPP.",
    ".PPPPPPPPPPPPPP.",
    "..PPPPPPPPPPPP..",
    "...SSSSSSSSSS...",
    "...PP..PP..PP...",
    "...PP..PP..PP...",
    "................",
    "................",
)

private val GRID_GEMINI = arrayOf(
    "................",
    ".......PP.......",
    ".......PP.......",
    "......PPPP......",
    ".....PPSSPP.....",
    "....PPPHHPPP....",
    "...PPPHEEHPPP...",
    ".PPPPPHHHHPSPPP.",
    ".PPPPPHHHHPSPPP.",
    "...PPPSHHSPPP...",
    "....PPSSSSPP....",
    ".....PPSSPP.....",
    "......SSSS......",
    ".......SS.......",
    ".......SS.......",
    "................",
)

private val GRID_AGY = arrayOf(
    "................",
    ".....PPPPPP.....",
    "....PPHHHHPP....",
    "...PPSSSSSSPP...",
    "...PSSEESSEEP...",
    "...PSSSSSSSSP...",
    "....PPPPPPPP....",
    "...SSPPPPPPSS...",
    "..SS.PPPPPP.SS..",
    ".....PPHHPP.....",
    ".....PPPPPP.....",
    ".....PP..PP.....",
    "....SPP..PPS....",
    "................",
    "................",
    "................",
)

private val GRID_HELPER = arrayOf(
    "................",
    "................",
    ".....PPPPPP.....",
    "...PPPHHPPPPP...",
    "..PPPPPPPPPPPP..",
    "..PPPEPPPPEPPP..",
    "..PPPEPPPPEPPP..",
    "..PPPPPPPPPPPP..",
    "...PPPPPPPPPP...",
    "....SSSSSSSS....",
    "...PPPPPPPPPP...",
    "...PP..PP..PP...",
    "....PP....PP....",
    "................",
    "................",
    "................",
)

private val GRID_THOUGHT_BUBBLE = arrayOf(
    "................",
    "................",
    "....PPPPPPPP....",
    "..PPPPPPPPPPPP..",
    ".PPSSSSSSSSSSPP.",
    ".PPSSSSSSSSSSPP.",
    ".PPSSSSSSSSSSPP.",
    ".PPSSSSSSSSSSPP.",
    ".PPSSSSSSSSSSPP.",
    "..PPPPPPPPPPPP..",
    "....PPPPPPPP....",
    ".....PP.........",
    "....PP..........",
    "...P............",
    "................",
    "................",
)

private val GRID_MAGNIFIER = arrayOf(
    "................",
    "....PPPPPP......",
    "...PPHHHHPP.....",
    "..PPH....PPP....",
    "..PP......PP....",
    "..PP......PP....",
    "..PP......PP....",
    "...PP....PP.....",
    "....PPPPPP......",
    "........PSS.....",
    ".........PSS....",
    "..........PSS...",
    "...........PSS..",
    "............SS..",
    "................",
    "................",
)

private val GRID_WRENCH = arrayOf(
    "................",
    ".........PP..PP.",
    "........PPP..PP.",
    "........PPP.PPP.",
    "........PPPHPPP.",
    ".........PPPPP..",
    "........PPPP....",
    ".......PPPP.....",
    "......PPPP......",
    ".....PPPP.......",
    "....PPPP........",
    "...PPSS.........",
    "..PPSS..........",
    "..PSS...........",
    "................",
    "................",
)

private val GRID_CHECKMARK = arrayOf(
    "................",
    "................",
    ".............PP.",
    "............PPP.",
    "...........PPPH.",
    "..........PPPP..",
    "..PP.....PPPP...",
    "..PPP...PPPP....",
    "...PPP.PPPP.....",
    "....PPPPPP......",
    ".....PPPP.......",
    "......PP........",
    "................",
    "................",
    "................",
    "................",
)
