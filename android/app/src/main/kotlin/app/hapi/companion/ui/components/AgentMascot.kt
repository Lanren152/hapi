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
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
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

/** 吉祥物 5 态形变状态机（V4 / V4.5 / V6 玻璃拟态矢量）。 */
sealed interface AgentMascotState {
    data object Idle : AgentMascotState
    data object Thinking : AgentMascotState
    data class Working(val toolKind: MascotToolKind) : AgentMascotState
    data object NeedsAttention : AgentMascotState
    data object Done : AgentMascotState
}

/** 分 Agent 独立动画谱系，思考与工具态仍保留辨识特征。 */
internal enum class MascotSpecies {
    Claude,
    Gemini,
    Codex,
    Agy,
    Generic,
}

/**
 * 纯待机低动态节流间隔（~60fps）；活跃态（Thinking / Working / NeedsAttention / Done）
 * 与形变窗口直接对齐屏幕原生刷新率（含 120Hz），零硬编码 30fps 阶梯感。
 */
private const val MASCOT_IDLE_FRAME_MS = 16L
private const val MIN_DWELL_MS = 650L
private const val DONE_PULSE_MS = 820L
private const val DONE_DURATION_SEC = 0.82f
private const val MORPH_DURATION_SEC = 0.28f
private const val TWO_PI = (2.0 * PI).toFloat()

// =========================================================== Color Palette ==

private val CLAUDE_HIGHLIGHT = Color(0xFFEE9B7B)
private val CLAUDE_BODY = Color(0xFFD97757)
private val CLAUDE_DEPTH = Color(0xFFB85A3D)
private val CLAUDE_EYE = Color(0xFF231815)

private val GEMINI_PERIWINKLE = Color(0xFF5B7CFA)
private val GEMINI_VIOLET = Color(0xFFA678F5)
private val GEMINI_CYAN = Color(0xFF56C8E8)

private val CODEX_DARK = Color(0xFF1E293B)
private val CODEX_LIGHT = Color(0xFF334155)
private val CODEX_MINT_CYAN = Color(0xFF5EEAD4)
private val CODEX_MINT_GLOW = Color(0xFF4BE898)
private val CODEX_DOT_RED = Color(0xFFF87171)
private val CODEX_DOT_AMBER = Color(0xFFFBBF24)
private val CODEX_DOT_GREEN = Color(0xFF4ADE80)
private val CODEX_BAR_PRIMARY = Color(0xFF94A3B8)
private val CODEX_BAR_SECONDARY = Color(0xFF64748B)

private val OFFLINE_SLATE = Color(0xFF94A3B8)
private val OFFLINE_SLATE_SOFT = Color(0xFFCBD5E1)

/** 返回各家吉祥物对应的羽化地面阴影色调（64dp 舞台模式使用）。 */
internal fun resolveMascotShadowTint(flavor: String?): Color =
    when (resolveMascotSpecies(flavor)) {
        MascotSpecies.Claude -> CLAUDE_BODY
        MascotSpecies.Gemini, MascotSpecies.Agy -> Color(0xFF6E7EF8)
        MascotSpecies.Codex -> CODEX_LIGHT
        MascotSpecies.Generic -> Color(0xFF64748B)
    }

/**
 * 绘制期零分配矢量缓存：所有 `Path` 与静态 `Brush` 仅在尺寸/色板变更时重建，
 * 保证 120Hz 连续呼吸、眨眼、星芒环绕与光标闪烁全程零逐帧内存分配。
 */
private class MascotVectorCache {
    private var cachedGlowSize: Size = Size.Unspecified
    private var cachedGlowColor: Color = Color.Unspecified
    private var cachedGlowBrush: Brush? = null

    private var cachedSize: Size = Size.Unspecified
    private var cachedIsDark: Boolean = false

    // Claude cached brushes & paths
    var claudeBodyBrush: Brush? = null
    var claudeLegBrush: Brush? = null
    var claudeArmBrush: Brush? = null
    var claudeSheenBrush: Brush? = null
    var claudeOfflineFillBrush: Brush? = null
    var claudeSmilePath = Path()
    var claudeSleepLeftPath = Path()
    var claudeSleepRightPath = Path()

    // Gemini cached paths & brushes
    var geminiStarPath = Path()
    var geminiSparkleLargePath = Path()
    var geminiSparkleSmallPath = Path()
    var geminiStarBrush: Brush? = null
    var geminiStarBrushAlt: Brush? = null
    var geminiSheenBrush: Brush? = null
    var geminiAuraBrush: Brush? = null

    // Codex cached paths & brushes
    var codexCardBrush: Brush? = null
    var codexRimBrush: Brush? = null
    var codexSheenBrush: Brush? = null
    var codexOfflineFillBrush: Brush? = null
    var codexOfflineRimBrush: Brush? = null
    var codexCardClipPath = Path()
    var codexSheenPath = Path()
    var codexPromptPath = Path()
    var codexCheckPath = Path()

    // Generic cached brushes
    private var cachedGenericPrimary: Color = Color.Unspecified
    private var cachedGenericSecondary: Color = Color.Unspecified
    var genericBodyBrush: Brush? = null
    var genericSheenBrush: Brush? = null

    fun glowBrush(size: Size, color: Color, center: Offset, radius: Float): Brush {
        val current = cachedGlowBrush
        if (current != null && cachedGlowSize == size && cachedGlowColor == color) {
            return current
        }
        val created = Brush.radialGradient(
            colors = listOf(color, Color.Transparent),
            center = center,
            radius = radius,
        )
        cachedGlowSize = size
        cachedGlowColor = color
        cachedGlowBrush = created
        return created
    }

    fun ensureSize(size: Size, isDark: Boolean) {
        if (cachedSize == size && cachedIsDark == isDark) return
        cachedSize = size
        cachedIsDark = isDark
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f

        // --- Claude (boxy squircle coral-terracotta buddy) ---
        val bodyTop = h * 0.22f
        val bodyBottom = h * 0.70f
        val bodyLeft = w * 0.19f
        val bodyRight = w * 0.81f
        claudeBodyBrush = Brush.linearGradient(
            colors = listOf(CLAUDE_HIGHLIGHT, CLAUDE_BODY, CLAUDE_DEPTH),
            start = Offset(bodyLeft, bodyTop),
            end = Offset(bodyRight, bodyBottom),
        )
        claudeLegBrush = Brush.verticalGradient(
            colors = listOf(CLAUDE_BODY, CLAUDE_DEPTH),
            startY = bodyBottom - h * 0.04f,
            endY = h * 0.86f,
        )
        claudeArmBrush = Brush.verticalGradient(
            colors = listOf(CLAUDE_HIGHLIGHT, CLAUDE_BODY),
            startY = h * 0.42f,
            endY = h * 0.56f,
        )
        claudeSheenBrush = Brush.verticalGradient(
            colors = listOf(Color.White.copy(alpha = 0.36f), Color.White.copy(alpha = 0.02f), Color.Transparent),
            startY = bodyTop,
            endY = bodyTop + (bodyBottom - bodyTop) * 0.42f,
        )
        claudeOfflineFillBrush = Brush.verticalGradient(
            colors = listOf(
                CLAUDE_HIGHLIGHT.copy(alpha = if (isDark) 0.26f else 0.34f),
                CLAUDE_BODY.copy(alpha = if (isDark) 0.16f else 0.20f),
            ),
            startY = bodyTop,
            endY = h * 0.84f,
        )
        claudeSmilePath.reset()
        claudeSmilePath.moveTo(cx - w * 0.075f, h * 0.545f)
        claudeSmilePath.quadraticTo(cx, h * 0.605f, cx + w * 0.075f, h * 0.545f)

        claudeSleepLeftPath.reset()
        claudeSleepLeftPath.moveTo(w * 0.33f, h * 0.455f)
        claudeSleepLeftPath.quadraticTo(w * 0.39f, h * 0.50f, w * 0.45f, h * 0.455f)

        claudeSleepRightPath.reset()
        claudeSleepRightPath.moveTo(w * 0.55f, h * 0.455f)
        claudeSleepRightPath.quadraticTo(w * 0.61f, h * 0.50f, w * 0.67f, h * 0.455f)

        // --- Gemini / Antigravity (silky curved 4-point star) ---
        buildFourPointStar(geminiStarPath, cx, cy, outerR = w * 0.42f, innerK = 0.24f)
        buildFourPointStar(geminiSparkleLargePath, 0f, 0f, outerR = w * 0.078f, innerK = 0.28f)
        buildFourPointStar(geminiSparkleSmallPath, 0f, 0f, outerR = w * 0.056f, innerK = 0.28f)

        geminiStarBrush = Brush.linearGradient(
            colors = listOf(GEMINI_PERIWINKLE, GEMINI_VIOLET, GEMINI_CYAN),
            start = Offset(w * 0.10f, h * 0.10f),
            end = Offset(w * 0.90f, h * 0.90f),
        )
        geminiStarBrushAlt = Brush.linearGradient(
            colors = listOf(GEMINI_CYAN, GEMINI_PERIWINKLE, GEMINI_VIOLET),
            start = Offset(w * 0.12f, h * 0.12f),
            end = Offset(w * 0.88f, h * 0.88f),
        )
        geminiSheenBrush = Brush.radialGradient(
            colors = listOf(Color.White.copy(alpha = 0.46f), Color.White.copy(alpha = 0.08f), Color.Transparent),
            center = Offset(cx - w * 0.08f, cy - h * 0.12f),
            radius = w * 0.28f,
        )
        geminiAuraBrush = Brush.radialGradient(
            colors = listOf(
                GEMINI_VIOLET.copy(alpha = if (isDark) 0.34f else 0.22f),
                GEMINI_CYAN.copy(alpha = if (isDark) 0.14f else 0.08f),
                Color.Transparent,
            ),
            center = Offset(cx, cy),
            radius = w * 0.50f,
        )

        // --- Codex (chamfered rounded-square glass mini terminal card) ---
        val cardLeft = w * 0.11f
        val cardTop = h * 0.16f
        val cardW = w * 0.78f
        val cardH = h * 0.68f
        val cardR = w * 0.19f
        codexCardBrush = Brush.linearGradient(
            colors = listOf(CODEX_LIGHT, CODEX_DARK),
            start = Offset(cardLeft, cardTop),
            end = Offset(cardLeft + cardW, cardTop + cardH),
        )
        codexRimBrush = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.62f),
                Color(0xFF94A3B8).copy(alpha = 0.24f),
                Color.White.copy(alpha = 0.18f),
            ),
            start = Offset(cardLeft, cardTop),
            end = Offset(cardLeft + cardW, cardTop + cardH),
        )
        codexSheenBrush = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.20f),
                Color.White.copy(alpha = 0.05f),
                Color.Transparent,
            ),
            start = Offset(cardLeft, cardTop),
            end = Offset(cardLeft + cardW * 0.68f, cardTop + cardH * 0.62f),
        )
        codexOfflineFillBrush = Brush.linearGradient(
            colors = listOf(
                OFFLINE_SLATE_SOFT.copy(alpha = if (isDark) 0.16f else 0.34f),
                OFFLINE_SLATE.copy(alpha = if (isDark) 0.08f else 0.18f),
            ),
            start = Offset(cardLeft, cardTop),
            end = Offset(cardLeft + cardW, cardTop + cardH),
        )
        codexOfflineRimBrush = Brush.linearGradient(
            colors = listOf(
                OFFLINE_SLATE_SOFT.copy(alpha = if (isDark) 0.48f else 0.78f),
                OFFLINE_SLATE.copy(alpha = if (isDark) 0.28f else 0.52f),
            ),
            start = Offset(cardLeft, cardTop),
            end = Offset(cardLeft + cardW, cardTop + cardH),
        )
        codexCardClipPath.reset()
        codexCardClipPath.addRoundRect(
            RoundRect(
                left = cardLeft,
                top = cardTop,
                right = cardLeft + cardW,
                bottom = cardTop + cardH,
                cornerRadius = CornerRadius(cardR, cardR),
            ),
        )
        codexSheenPath.reset()
        codexSheenPath.moveTo(cardLeft, cardTop)
        codexSheenPath.lineTo(cardLeft + cardW * 0.62f, cardTop)
        codexSheenPath.lineTo(cardLeft + cardW * 0.28f, cardTop + cardH)
        codexSheenPath.lineTo(cardLeft, cardTop + cardH)
        codexSheenPath.close()

        codexPromptPath.reset()
        codexPromptPath.moveTo(w * 0.26f, h * 0.44f)
        codexPromptPath.lineTo(w * 0.36f, h * 0.51f)
        codexPromptPath.lineTo(w * 0.26f, h * 0.58f)

        codexCheckPath.reset()
        codexCheckPath.moveTo(w * 0.30f, h * 0.54f)
        codexCheckPath.lineTo(w * 0.44f, h * 0.67f)
        codexCheckPath.lineTo(w * 0.70f, h * 0.41f)
    }

    fun ensureGenericBrushes(size: Size, primary: Color, secondary: Color) {
        if (genericBodyBrush != null &&
            cachedSize == size &&
            cachedGenericPrimary == primary &&
            cachedGenericSecondary == secondary
        ) {
            return
        }
        cachedGenericPrimary = primary
        cachedGenericSecondary = secondary
        genericBodyBrush = Brush.linearGradient(
            colors = listOf(lerp(primary, Color.White, 0.24f), primary, secondary),
            start = Offset(size.width * 0.2f, size.height * 0.2f),
            end = Offset(size.width * 0.8f, size.height * 0.82f),
        )
        genericSheenBrush = Brush.verticalGradient(
            colors = listOf(Color.White.copy(alpha = 0.38f), Color.Transparent),
            startY = size.height * 0.20f,
            endY = size.height * 0.46f,
        )
    }
}

private fun buildFourPointStar(
    path: Path,
    cx: Float,
    cy: Float,
    outerR: Float,
    innerK: Float,
) {
    val c = outerR * innerK
    path.reset()
    path.moveTo(cx, cy - outerR)
    path.cubicTo(cx, cy - c, cx + c, cy, cx + outerR, cy)
    path.cubicTo(cx + c, cy, cx, cy + c, cx, cy + outerR)
    path.cubicTo(cx, cy + c, cx - c, cy, cx - outerR, cy)
    path.cubicTo(cx - c, cy, cx, cy - c, cx, cy - outerR)
    path.close()
}

/**
 * 零重组绘制期时钟：仅在允许动效且页面转场结束后推进，
 * 读数只在 `Canvas` 内消费，绝不触发顶栏重组。
 */
@Composable
private fun rememberMascotClock(
    running: Boolean,
    nativeRefreshRate: Boolean,
): State<Float> {
    val seconds = remember { mutableFloatStateOf(0f) }
    val ambientMotion = LocalAmbientMotion.current
    val pageSettled = LocalPageTransitionSettled.current
    val highRefresh = remember { mutableStateOf(nativeRefreshRate) }
    highRefresh.value = nativeRefreshRate
    LaunchedEffect(running, ambientMotion, pageSettled) {
        if (!running || !ambientMotion || !pageSettled || !ValueAnimator.areAnimatorsEnabled()) {
            return@LaunchedEffect
        }
        val baseSeconds = seconds.floatValue
        val start = withFrameMillis { it }
        var lastUpdate = Long.MIN_VALUE
        while (true) {
            withFrameMillis { now ->
                val elapsed = now - start
                if (highRefresh.value || lastUpdate == Long.MIN_VALUE || elapsed - lastUpdate >= MASCOT_IDLE_FRAME_MS) {
                    lastUpdate = elapsed
                    seconds.floatValue = baseSeconds + elapsed / 1000f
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
 * 超顺滑玻璃拟态矢量 Agent 吉祥物（V6）。
 *
 * - 纯 Compose `Canvas` + `MascotVectorCache` 缓存路径与渐变，无像素网格、无在线绿点、零逐帧分配；
 * - Claude：方头方脸珊瑚陶土小精灵（`#EE9B7B → #D97757`、缎面高光、两侧短手臂、小短腿、高光大眼睛与微笑）；
 * - Gemini / Antigravity：柔顺蓝紫青渐变四芒星（`#5B7CFA → #A678F5 → #56C8E8`）与两颗环绕小星芒；
 * - Codex：倒角圆角玻璃迷你终端卡片（`#1E293B → #334155`、银白内描边、左上三点、发光薄荷青 `>_` 与短代码条）；
 * - 顶栏 32dp 非舞台模式在运行/注意/完成态保留通用大图标变身；64dp `stageMode == true` 舞台全程展示原生角色。
 */
@Composable
fun AgentMascot(
    flavor: String?,
    state: AgentMascotState,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    /** 非空且为 false 时切换为安静休眠态（无角标）。 */
    online: Boolean? = null,
    /** true = 64dp 二级大舞台模式，全程保留各家原生角色动作表演，不用通用动作大图标顶掉主角。 */
    stageMode: Boolean = false,
) {
    val isDark = MaterialTheme.hapi.isDark
    val semantic = MaterialTheme.hapiSemantic
    val ambientMotion = LocalAmbientMotion.current && ValueAnimator.areAnimatorsEnabled()

    var displayedState by remember { mutableStateOf(state) }
    var lastCommittedAt by remember { mutableLongStateOf(0L) }
    var morphStartSec by remember { mutableFloatStateOf(-10f) }
    var morphActive by remember { mutableStateOf(false) }
    val nativeRefresh = displayedState !is AgentMascotState.Idle || morphActive
    val clock = rememberMascotClock(running = true, nativeRefreshRate = nativeRefresh)
    val vectorCache = remember { MascotVectorCache() }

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
                morphActive = true
            }
            state is AgentMascotState.Idle && wasActive -> {
                displayedState = AgentMascotState.Done
                lastCommittedAt = nowMs
                morphStartSec = clock.value
                morphActive = true
                delay(DONE_PULSE_MS)
                displayedState = AgentMascotState.Idle
                lastCommittedAt = System.currentTimeMillis()
                morphStartSec = clock.value
                morphActive = true
                delay((MORPH_DURATION_SEC * 1000f).toLong() + 40L)
                morphActive = false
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
                morphActive = true
                if (state is AgentMascotState.Idle) {
                    delay((MORPH_DURATION_SEC * 1000f).toLong() + 40L)
                    morphActive = false
                }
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

    Canvas(
        modifier = modifier
            .size(size)
            .clearAndSetSemantics {},
    ) {
        vectorCache.ensureSize(this.size, isDark)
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

        // 背后柔和径向环境光（离线时大幅减弱，保持通透休眠感）
        val baseGlowAlpha = when {
            online == false -> if (isDark) 0.08f else 0.05f
            isDark -> 0.24f
            else -> 0.14f
        }
        val glowAlpha = if (online != false && displayedState is AgentMascotState.NeedsAttention && ambientMotion) {
            val pulse = 0.5f + 0.5f * sin(t * TWO_PI / 1.3f)
            baseGlowAlpha * (0.85f + 0.75f * pulse)
        } else {
            baseGlowAlpha
        }
        val glowRadius = this.size.minDimension * 0.66f
        drawCircle(
            brush = vectorCache.glowBrush(
                size = this.size,
                color = glowColor,
                center = center,
                radius = glowRadius,
            ),
            radius = glowRadius,
            center = center,
            alpha = glowAlpha.coerceIn(0f, 1f),
        )

        when {
            online == false -> drawOfflineMascot(
                species = palette.species,
                palette = palette,
                cache = vectorCache,
                morphScale = morphScale,
            )
            !stageMode && displayedState is AgentMascotState.Thinking -> drawHeroThinkingLightbulb(
                t = t,
                morphScale = morphScale,
                ambientMotion = ambientMotion,
            )
            !stageMode && displayedState is AgentMascotState.Working &&
                (displayedState as AgentMascotState.Working).toolKind == MascotToolKind.ReadSearch ->
                drawHeroReadingBook(
                    t = t,
                    morphScale = morphScale,
                    ambientMotion = ambientMotion,
                )
            !stageMode && displayedState is AgentMascotState.Working &&
                (displayedState as AgentMascotState.Working).toolKind == MascotToolKind.EditCommand ->
                drawHeroCodingPencil(
                    t = t,
                    morphScale = morphScale,
                    ambientMotion = ambientMotion,
                )
            !stageMode && displayedState is AgentMascotState.NeedsAttention -> drawHeroAttentionBell(
                attentionColor = semantic.attention,
                t = t,
                morphScale = morphScale,
                ambientMotion = ambientMotion,
            )
            !stageMode && displayedState is AgentMascotState.Done -> drawHeroDoneBadge(
                doneProgress = doneProgress,
                morphScale = morphScale,
                ambientMotion = ambientMotion,
            )
            palette.species == MascotSpecies.Claude -> drawClaudeMascot(
                state = displayedState,
                cache = vectorCache,
                attentionColor = semantic.attention,
                t = t,
                morphScale = morphScale,
                doneProgress = doneProgress,
                ambientMotion = ambientMotion,
            )
            palette.species == MascotSpecies.Gemini || palette.species == MascotSpecies.Agy -> drawGeminiMascot(
                state = displayedState,
                cache = vectorCache,
                attentionColor = semantic.attention,
                t = t,
                morphScale = morphScale,
                doneProgress = doneProgress,
                ambientMotion = ambientMotion,
            )
            palette.species == MascotSpecies.Codex -> drawCodexMascot(
                state = displayedState,
                cache = vectorCache,
                attentionColor = semantic.attention,
                t = t,
                morphScale = morphScale,
                doneProgress = doneProgress,
                ambientMotion = ambientMotion,
            )
            else -> drawGenericMascot(
                state = displayedState,
                palette = palette,
                cache = vectorCache,
                attentionColor = semantic.attention,
                runningColor = semantic.running,
                t = t,
                morphScale = morphScale,
                doneProgress = doneProgress,
                ambientMotion = ambientMotion,
            )
        }
    }
}

// =========================================================== 1. Claude ==

private fun DrawScope.drawClaudeMascot(
    state: AgentMascotState,
    cache: MascotVectorCache,
    attentionColor: Color,
    t: Float,
    morphScale: Float,
    doneProgress: Float,
    ambientMotion: Boolean,
) {
    val w = size.width
    val h = size.height
    when (state) {
        is AgentMascotState.Idle -> {
            val breath = if (ambientMotion) sin(t * TWO_PI / 3.0f) else 0f
            val sx = (1f - 0.025f * breath) * morphScale
            val sy = (1f + 0.032f * breath) * morphScale
            val bobY = if (ambientMotion) -h * 0.014f * breath else 0f
            val tilt = if (ambientMotion) sin(t * TWO_PI / 4.8f) * 2.2f else 0f
            val blinkScale = computeBlinkScale(t, ambientMotion)
            val tapCycle = t % 4.6f
            val footTapLeft = ambientMotion && tapCycle in 2.2f..2.52f
            val footTapLift = if (footTapLeft) sin(((tapCycle - 2.2f) / 0.32f) * PI.toFloat()) else 0f

            translate(top = bobY) {
                rotate(degrees = tilt, pivot = Offset(center.x, h * 0.82f)) {
                    scale(scaleX = sx, scaleY = sy, pivot = Offset(center.x, h * 0.84f)) {
                        drawClaudeBody(
                            cache = cache,
                            eyeOpenRatio = blinkScale,
                            eyeShiftX = 0f,
                            eyeShiftY = 0f,
                            armAngleDeg = 0f,
                            footTapLift = footTapLift,
                        )
                    }
                }
            }
        }

        is AgentMascotState.Thinking -> {
            val tilt = if (ambientMotion) sin(t * TWO_PI / 2.5f) * 6.5f else 4f
            val bobY = if (ambientMotion) -h * 0.018f * abs(sin(t * TWO_PI / 2.5f)) else 0f
            translate(top = bobY) {
                rotate(degrees = tilt, pivot = Offset(center.x, h * 0.78f)) {
                    scale(scale = 0.90f * morphScale, pivot = Offset(w * 0.46f, h * 0.72f)) {
                        drawClaudeBody(
                            cache = cache,
                            eyeOpenRatio = 1f,
                            eyeShiftX = 0.025f,
                            eyeShiftY = -0.02f,
                            armAngleDeg = -8f,
                            footTapLift = 0f,
                        )
                    }
                }
            }
            // 上升小思考泡
            val rise = if (ambientMotion) (t * 0.85f) % 1f else 0.5f
            val d1 = 0.35f + 0.65f * sin(rise * PI.toFloat())
            val d2 = 0.35f + 0.65f * sin(((rise + 0.42f) % 1f) * PI.toFloat())
            drawCircle(
                color = CLAUDE_HIGHLIGHT.copy(alpha = d1),
                radius = w * 0.036f,
                center = Offset(w * 0.77f, h * 0.25f - rise * h * 0.03f),
            )
            drawCircle(
                color = CLAUDE_BODY.copy(alpha = d2),
                radius = w * 0.056f,
                center = Offset(w * 0.86f, h * 0.14f - ((rise + 0.3f) % 1f) * h * 0.02f),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.75f * d2),
                radius = w * 0.020f,
                center = Offset(w * 0.845f, h * 0.125f - ((rise + 0.3f) % 1f) * h * 0.02f),
            )
        }

        is AgentMascotState.Working -> when (state.toolKind) {
            MascotToolKind.ReadSearch -> {
                val sweep = if (ambientMotion) sin(t * TWO_PI / 1.5f) else 0.3f
                scale(scale = 0.92f * morphScale, pivot = center) {
                    drawClaudeBody(
                        cache = cache,
                        eyeOpenRatio = 1f,
                        eyeShiftX = sweep * 0.035f,
                        eyeShiftY = 0.01f,
                        armAngleDeg = 0f,
                        footTapLift = 0f,
                    )
                }
                val lx = center.x + sweep * w * 0.16f
                val ly = h * 0.56f + if (ambientMotion) cos(t * TWO_PI / 1.5f) * h * 0.03f else 0f
                drawVectorMagnifier(
                    center = Offset(lx, ly),
                    radius = w * 0.12f,
                    rimColor = CLAUDE_HIGHLIGHT,
                    glassColor = Color(0xCCFFF6F0),
                    handleColor = CLAUDE_DEPTH,
                )
            }

            MascotToolKind.EditCommand -> {
                val cycle = if (ambientMotion) (t % 0.95f) else 0.25f
                val beat = when {
                    cycle < 0.25f -> sin((cycle / 0.25f) * PI.toFloat())
                    cycle < 0.50f -> sin(((cycle - 0.25f) / 0.25f) * PI.toFloat())
                    else -> 0f
                }
                rotate(degrees = 4f + beat * 2.5f, pivot = Offset(center.x, h * 0.82f)) {
                    scale(scale = 0.90f * morphScale, pivot = center) {
                        drawClaudeBody(
                            cache = cache,
                            eyeOpenRatio = 1f,
                            eyeShiftX = 0.025f,
                            eyeShiftY = 0f,
                            armAngleDeg = -14f * beat,
                            footTapLift = 0f,
                        )
                    }
                }
                drawVectorWrench(
                    pivot = Offset(w * 0.78f, h * 0.42f),
                    scaleSize = w * 0.28f,
                    angleDeg = -22f + beat * 30f,
                    metalColor = CLAUDE_HIGHLIGHT,
                    shaftColor = CLAUDE_DEPTH,
                )
                if (beat > 0.65f) {
                    drawCircle(color = Color(0xFFFFE082), radius = w * 0.03f, center = Offset(w * 0.87f, h * 0.20f))
                    drawCircle(color = Color.White, radius = w * 0.02f, center = Offset(w * 0.91f, h * 0.28f))
                }
            }
        }

        is AgentMascotState.NeedsAttention -> {
            val cycle = if (ambientMotion) (t % 1.4f) else 0.2f
            val waveDeg = if (ambientMotion && cycle < 0.78f) {
                sin(cycle * 18f) * 28f
            } else {
                18f
            }
            val bobY = if (ambientMotion && cycle < 0.78f) -abs(sin(cycle * 9f)) * h * 0.04f else 0f
            translate(top = bobY) {
                scale(scale = morphScale, pivot = center) {
                    drawClaudeBody(
                        cache = cache,
                        eyeOpenRatio = 1.08f,
                        eyeShiftX = 0f,
                        eyeShiftY = -0.01f,
                        armAngleDeg = -22f + waveDeg,
                        footTapLift = 0f,
                    )
                }
            }
            val pulseAlpha = if (ambientMotion) 0.65f + 0.35f * sin(t * TWO_PI / 0.9f) else 1f
            drawAttentionBadge(
                center = Offset(w * 0.82f, h * 0.18f),
                radius = w * 0.11f,
                color = attentionColor,
                alpha = pulseAlpha,
            )
        }

        is AgentMascotState.Done -> {
            val p = doneProgress
            val (sx, sy, offsetY) = when {
                p < 0.22f -> {
                    val u = p / 0.22f
                    Triple(1f + 0.10f * u, 1f - 0.14f * u, h * 0.045f * u)
                }
                p < 0.64f -> {
                    val u = (p - 0.22f) / 0.42f
                    val arc = sin(u * PI.toFloat())
                    Triple(1f - 0.05f * arc, 1f + 0.09f * arc, -h * 0.14f * arc)
                }
                else -> {
                    val u = (p - 0.64f) / 0.36f
                    val land = sin(u * PI.toFloat())
                    Triple(1f + 0.07f * land, 1f - 0.08f * land, h * 0.02f * land)
                }
            }
            translate(top = offsetY) {
                scale(scaleX = sx * morphScale, scaleY = sy * morphScale, pivot = Offset(center.x, h * 0.84f)) {
                    drawClaudeBody(
                        cache = cache,
                        eyeOpenRatio = 0.85f,
                        eyeShiftX = 0f,
                        eyeShiftY = 0f,
                        armAngleDeg = -20f,
                        footTapLift = 0f,
                    )
                }
            }
            if (p in 0.22f..0.92f) {
                val sparkAlpha = sin(((p - 0.22f) / 0.70f) * PI.toFloat()).coerceIn(0f, 1f)
                translate(left = w * 0.16f, top = h * 0.18f) {
                    drawPath(cache.geminiSparkleSmallPath, color = CLAUDE_HIGHLIGHT.copy(alpha = sparkAlpha))
                }
                translate(left = w * 0.84f, top = h * 0.16f) {
                    drawPath(cache.geminiSparkleLargePath, color = CLAUDE_BODY.copy(alpha = sparkAlpha))
                }
            }
        }
    }
}

private fun DrawScope.drawClaudeBody(
    cache: MascotVectorCache,
    eyeOpenRatio: Float,
    eyeShiftX: Float,
    eyeShiftY: Float,
    armAngleDeg: Float,
    footTapLift: Float,
) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f

    val bodyLeft = w * 0.19f
    val bodyTop = h * 0.22f
    val bodyW = w * 0.62f
    val bodyH = h * 0.48f
    val cornerR = w * 0.115f

    val legBrush = cache.claudeLegBrush ?: return
    val armBrush = cache.claudeArmBrush ?: return
    val bodyBrush = cache.claudeBodyBrush ?: return
    val sheenBrush = cache.claudeSheenBrush ?: return

    // 1. Short sturdy legs underneath (4 classic blocky-cute legs in two pairs)
    val legW = w * 0.088f
    val legH = h * 0.185f
    val legTop = h * 0.665f
    val legR = CornerRadius(w * 0.036f, w * 0.036f)
    val leftLegLift = footTapLift * h * 0.042f
    drawRoundRect(legBrush, Offset(w * 0.245f, legTop - leftLegLift), Size(legW, legH), legR)
    drawRoundRect(legBrush, Offset(w * 0.365f, legTop), Size(legW, legH), legR)
    drawRoundRect(legBrush, Offset(w * 0.547f, legTop), Size(legW, legH), legR)
    drawRoundRect(legBrush, Offset(w * 0.667f, legTop), Size(legW, legH), legR)

    // 2. Tiny stubby side arms on the middle of the boxy sides
    val armW = w * 0.115f
    val armH = h * 0.105f
    val armY = h * 0.435f
    val armR = CornerRadius(w * 0.052f, w * 0.052f)
    rotate(degrees = armAngleDeg, pivot = Offset(bodyLeft, armY + armH * 0.5f)) {
        drawRoundRect(armBrush, Offset(bodyLeft - armW * 0.68f, armY), Size(armW, armH), armR)
    }
    rotate(degrees = -armAngleDeg, pivot = Offset(bodyLeft + bodyW, armY + armH * 0.5f)) {
        drawRoundRect(armBrush, Offset(bodyLeft + bodyW - armW * 0.32f, armY), Size(armW, armH), armR)
    }

    // 3. Classic boxy / square-headed squircle body with terracotta gradient
    drawRoundRect(
        brush = bodyBrush,
        topLeft = Offset(bodyLeft, bodyTop),
        size = Size(bodyW, bodyH),
        cornerRadius = CornerRadius(cornerR, cornerR),
    )

    // 4. Subtle satin specular sheen along the top edge
    drawRoundRect(
        brush = sheenBrush,
        topLeft = Offset(bodyLeft + w * 0.025f, bodyTop + h * 0.015f),
        size = Size(bodyW - w * 0.05f, bodyH * 0.42f),
        cornerRadius = CornerRadius(cornerR * 0.85f, cornerR * 0.85f),
    )

    // 5. Crisp faint inner glass rim
    drawRoundRect(
        color = Color.White.copy(alpha = 0.24f),
        topLeft = Offset(bodyLeft + w * 0.008f, bodyTop + h * 0.008f),
        size = Size(bodyW - w * 0.016f, bodyH - h * 0.016f),
        cornerRadius = CornerRadius(cornerR, cornerR),
        style = Stroke(width = w * 0.016f),
    )

    // 6. Expressive dark glossy eyes with tiny white catchlights
    val eyeCenterY = h * (0.445f + eyeShiftY)
    val leftEyeX = w * (0.39f + eyeShiftX)
    val rightEyeX = w * (0.61f + eyeShiftX)
    if (eyeOpenRatio < 0.18f) {
        drawPath(
            path = cache.claudeSleepLeftPath,
            color = CLAUDE_EYE,
            style = Stroke(width = w * 0.036f, cap = StrokeCap.Round),
        )
        drawPath(
            path = cache.claudeSleepRightPath,
            color = CLAUDE_EYE,
            style = Stroke(width = w * 0.036f, cap = StrokeCap.Round),
        )
    } else {
        val eyeW = w * 0.080f
        val eyeH = (h * 0.115f * eyeOpenRatio).coerceAtLeast(w * 0.022f)
        val eyeR = CornerRadius(eyeW * 0.5f, eyeW * 0.5f)
        drawRoundRect(CLAUDE_EYE, Offset(leftEyeX - eyeW * 0.5f, eyeCenterY - eyeH * 0.5f), Size(eyeW, eyeH), eyeR)
        drawRoundRect(CLAUDE_EYE, Offset(rightEyeX - eyeW * 0.5f, eyeCenterY - eyeH * 0.5f), Size(eyeW, eyeH), eyeR)
        // Tiny white catchlights
        if (eyeOpenRatio > 0.45f) {
            val catchR = w * 0.017f
            drawCircle(Color.White.copy(alpha = 0.92f), catchR, Offset(leftEyeX - eyeW * 0.16f, eyeCenterY - eyeH * 0.18f))
            drawCircle(Color.White.copy(alpha = 0.92f), catchR, Offset(rightEyeX - eyeW * 0.16f, eyeCenterY - eyeH * 0.18f))
        }
    }

    // 7. Gentle warm smile
    drawPath(
        path = cache.claudeSmilePath,
        color = CLAUDE_EYE.copy(alpha = 0.85f),
        style = Stroke(width = w * 0.030f, cap = StrokeCap.Round),
    )

    // Subtle warm cheek blush hints
    drawCircle(Color(0xFFFFB4A2).copy(alpha = 0.28f), w * 0.042f, Offset(cx - w * 0.185f, h * 0.525f))
    drawCircle(Color(0xFFFFB4A2).copy(alpha = 0.28f), w * 0.042f, Offset(cx + w * 0.185f, h * 0.525f))
}

private fun computeBlinkScale(t: Float, ambientMotion: Boolean): Float {
    if (!ambientMotion) return 1f
    val cycle = t % 5.4f
    val blink1 = blinkPulse(cycle, start = 4.55f, duration = 0.17f)
    val blink2 = blinkPulse(cycle, start = 4.86f, duration = 0.17f)
    return minOf(blink1, blink2)
}

private fun blinkPulse(cycle: Float, start: Float, duration: Float): Float {
    if (cycle !in start..(start + duration)) return 1f
    val u = (cycle - start) / duration
    return (1f - sin(u * PI.toFloat()) * 0.92f).coerceIn(0.08f, 1f)
}

// =========================================================== 2. Gemini ==

private fun DrawScope.drawGeminiMascot(
    state: AgentMascotState,
    cache: MascotVectorCache,
    attentionColor: Color,
    t: Float,
    morphScale: Float,
    doneProgress: Float,
    ambientMotion: Boolean,
) {
    val w = size.width
    val h = size.height
    val starBrush = cache.geminiStarBrush ?: return
    val starBrushAlt = cache.geminiStarBrushAlt ?: starBrush
    val sheenBrush = cache.geminiSheenBrush ?: return
    val auraBrush = cache.geminiAuraBrush ?: return

    when (state) {
        is AgentMascotState.Idle -> {
            val breath = if (ambientMotion) 0.975f + 0.040f * sin(t * TWO_PI / 3.1f) else 1f
            val shimmer = if (ambientMotion) 0.5f + 0.5f * sin(t * TWO_PI / 4.2f) else 0.2f

            // Soft ambient radial aura glow
            drawCircle(auraBrush, radius = w * 0.50f, center = center, alpha = 0.85f + 0.15f * shimmer)

            scale(scale = breath * morphScale, pivot = center) {
                drawPath(cache.geminiStarPath, brush = starBrush)
                drawPath(cache.geminiStarPath, brush = starBrushAlt, alpha = shimmer * 0.52f)
                drawPath(cache.geminiStarPath, brush = sheenBrush)
                drawPath(
                    cache.geminiStarPath,
                    color = Color.White.copy(alpha = 0.34f),
                    style = Stroke(width = w * 0.016f, join = StrokeJoin.Round),
                )
            }

            // 2 tiny four-point orbiting sparkle dots
            val angleA = if (ambientMotion) t * 0.95f - 0.7f else -0.7f
            val angleB = angleA + PI.toFloat() * 0.92f
            val orbitRx = w * 0.36f
            val orbitRy = w * 0.31f
            val twinkleA = if (ambientMotion) 0.55f + 0.45f * sin(t * TWO_PI / 1.9f) else 0.9f
            val twinkleB = if (ambientMotion) 0.45f + 0.55f * sin(t * TWO_PI / 2.3f + 1.8f) else 0.8f

            translate(left = center.x + cos(angleA) * orbitRx, top = center.y + sin(angleA) * orbitRy) {
                scale(scale = 0.82f + 0.28f * twinkleA, pivot = Offset.Zero) {
                    drawPath(cache.geminiSparkleLargePath, color = GEMINI_CYAN.copy(alpha = 0.65f + 0.35f * twinkleA))
                    drawPath(cache.geminiSparkleSmallPath, color = Color.White.copy(alpha = 0.75f * twinkleA))
                }
            }
            translate(left = center.x + cos(angleB) * orbitRx * 0.92f, top = center.y + sin(angleB) * orbitRy * 0.96f) {
                scale(scale = 0.78f + 0.30f * twinkleB, pivot = Offset.Zero) {
                    drawPath(cache.geminiSparkleSmallPath, color = GEMINI_VIOLET.copy(alpha = 0.60f + 0.40f * twinkleB))
                }
            }
        }

        is AgentMascotState.Thinking -> {
            val angle = if (ambientMotion) (t * 28f) % 360f else 12f
            drawCircle(auraBrush, radius = w * 0.48f, center = center, alpha = 1f)
            rotate(degrees = angle, pivot = center) {
                scale(scale = 0.84f * morphScale, pivot = center) {
                    drawPath(cache.geminiStarPath, brush = starBrush)
                    drawPath(cache.geminiStarPath, brush = sheenBrush)
                }
            }
            val orbitA = if (ambientMotion) t * 2.2f else 0.5f
            val orbitB = orbitA + PI.toFloat() * 0.88f
            val r = w * 0.40f
            translate(left = center.x + cos(orbitA) * r, top = center.y + sin(orbitA) * r) {
                drawPath(cache.geminiSparkleLargePath, color = GEMINI_CYAN)
            }
            translate(left = center.x + cos(orbitB) * r, top = center.y + sin(orbitB) * r) {
                drawPath(cache.geminiSparkleSmallPath, color = GEMINI_VIOLET)
            }
        }

        is AgentMascotState.Working -> when (state.toolKind) {
            MascotToolKind.ReadSearch -> {
                drawCircle(auraBrush, radius = w * 0.46f, center = center, alpha = 0.85f)
                scale(scale = 0.72f * morphScale, pivot = center) {
                    drawPath(cache.geminiStarPath, brush = starBrush)
                    drawPath(cache.geminiStarPath, brush = sheenBrush)
                }
                val startDeg = if (ambientMotion) (t * 115f) % 360f else -45f
                val arcInset = w * 0.11f
                drawArc(
                    color = GEMINI_CYAN.copy(alpha = 0.75f),
                    startAngle = startDeg,
                    sweepAngle = 115f,
                    useCenter = false,
                    topLeft = Offset(arcInset, arcInset),
                    size = Size(size.width - arcInset * 2f, size.height - arcInset * 2f),
                    style = Stroke(width = w * 0.048f, cap = StrokeCap.Round),
                )
                val theta = Math.toRadians((startDeg + 115f).toDouble()).toFloat()
                val orbitR = w * 0.25f
                drawVectorMagnifier(
                    center = Offset(center.x + cos(theta) * orbitR, center.y + sin(theta) * orbitR),
                    radius = w * 0.105f,
                    rimColor = Color.White,
                    glassColor = GEMINI_CYAN.copy(alpha = 0.65f),
                    handleColor = GEMINI_VIOLET,
                )
            }

            MascotToolKind.EditCommand -> {
                val beat = if (ambientMotion) ((sin(t * TWO_PI / 0.85f) + 1f) * 0.5f) else 0.5f
                val stepDeg = if (ambientMotion) floor(t / 0.85f) * 15f % 360f else 15f
                drawCircle(auraBrush, radius = w * 0.46f, center = center, alpha = 0.85f + 0.15f * beat)
                rotate(degrees = stepDeg, pivot = center) {
                    scale(scale = (0.78f + 0.08f * beat) * morphScale, pivot = center) {
                        drawPath(cache.geminiStarPath, brush = starBrush)
                        drawPath(cache.geminiStarPath, brush = sheenBrush)
                    }
                }
                drawVectorWrench(
                    pivot = Offset(w * 0.78f, h * 0.36f),
                    scaleSize = w * 0.26f,
                    angleDeg = -18f + beat * 28f,
                    metalColor = Color.White,
                    shaftColor = GEMINI_VIOLET,
                )
                if (beat > 0.7f) {
                    translate(left = w * 0.18f, top = h * 0.78f) {
                        drawPath(cache.geminiSparkleSmallPath, color = GEMINI_CYAN)
                    }
                }
            }
        }

        is AgentMascotState.NeedsAttention -> {
            val cycle = if (ambientMotion) (t % 1.4f) else 0.2f
            val shiver = if (ambientMotion && cycle < 0.42f) {
                sin(cycle * 48f) * (w * 0.04f)
            } else {
                0f
            }
            val ringP = if (ambientMotion) (t % 1.2f) / 1.2f else 0.45f
            drawCircle(
                color = attentionColor.copy(alpha = (1f - ringP) * 0.65f),
                radius = w * (0.28f + 0.22f * ringP),
                center = center,
                style = Stroke(width = w * 0.045f),
            )
            translate(left = shiver) {
                scale(scale = 0.90f * morphScale, pivot = center) {
                    drawPath(cache.geminiStarPath, brush = starBrush)
                    drawPath(cache.geminiStarPath, color = attentionColor.copy(alpha = 0.58f))
                    drawPath(cache.geminiStarPath, brush = sheenBrush)
                }
            }
        }

        is AgentMascotState.Done -> {
            val p = doneProgress
            val ease = 1f - (1f - p).pow(3)
            val flare = sin(p * PI.toFloat())
            drawCircle(auraBrush, radius = w * 0.50f, center = center, alpha = 0.7f + 0.3f * flare)
            rotate(degrees = ease * 90f, pivot = center) {
                scale(scale = (1f + 0.12f * flare) * morphScale, pivot = center) {
                    drawPath(cache.geminiStarPath, brush = starBrushAlt)
                    drawPath(cache.geminiStarPath, brush = sheenBrush)
                }
            }
            if (flare > 0.2f) {
                translate(left = w * 0.80f, top = h * 0.20f) {
                    drawPath(cache.geminiSparkleLargePath, color = Color.White.copy(alpha = flare))
                }
                translate(left = w * 0.20f, top = h * 0.78f) {
                    drawPath(cache.geminiSparkleSmallPath, color = GEMINI_CYAN.copy(alpha = flare))
                }
            }
        }
    }
}

// =========================================================== 3. Codex ==

private fun DrawScope.drawCodexMascot(
    state: AgentMascotState,
    cache: MascotVectorCache,
    attentionColor: Color,
    t: Float,
    morphScale: Float,
    doneProgress: Float,
    ambientMotion: Boolean,
) {
    val w = size.width
    val h = size.height

    when (state) {
        is AgentMascotState.Idle -> {
            val floatY = if (ambientMotion) sin(t * TWO_PI / 2.8f) * (h * 0.032f) else 0f
            val showCursor = !ambientMotion || (t % 1.05f) < 0.58f
            val pulseGlow = if (ambientMotion) 0.5f + 0.5f * sin(t * TWO_PI / 2.4f) else 0.7f
            translate(top = floatY) {
                scale(scale = morphScale, pivot = center) {
                    drawCodexGlassCard(cache = cache, offline = false)
                    drawCodexContent(
                        cache = cache,
                        offline = false,
                        showCursor = showCursor,
                        promptGlowAlpha = 0.22f + 0.18f * pulseGlow,
                        barShift = 0f,
                    )
                }
            }
        }

        is AgentMascotState.Thinking -> {
            val scanProgress = if (ambientMotion) (t * 0.9f) % 1f else 0.5f
            scale(scale = morphScale, pivot = center) {
                drawCodexGlassCard(cache = cache, offline = false)
                // Soft sweeping scanline inside card
                clipPath(cache.codexCardClipPath) {
                    val scanY = h * (0.20f + scanProgress * 0.62f)
                    drawRect(
                        color = CODEX_MINT_CYAN.copy(alpha = 0.14f),
                        topLeft = Offset(w * 0.11f, scanY),
                        size = Size(w * 0.78f, h * 0.09f),
                    )
                }
                // 3 gentle mint-cyan wave dots
                val phase = if (ambientMotion) t * 5.2f else 0.6f
                for (i in 0..2) {
                    val wave = (sin(phase - i * 1.25f) + 1f) * 0.5f
                    drawCircle(
                        color = CODEX_MINT_CYAN.copy(alpha = 0.35f + 0.65f * wave),
                        radius = w * (0.038f + 0.012f * wave),
                        center = Offset(w * (0.34f + i * 0.16f), h * (0.55f - wave * 0.05f)),
                    )
                }
            }
        }

        is AgentMascotState.Working -> when (state.toolKind) {
            MascotToolKind.ReadSearch -> {
                val scroll = if (ambientMotion) (t * 2.2f) % 1f else 0f
                scale(scale = 0.94f * morphScale, pivot = center) {
                    drawCodexGlassCard(cache = cache, offline = false)
                    drawCodexContent(
                        cache = cache,
                        offline = false,
                        showCursor = false,
                        promptGlowAlpha = 0.30f,
                        barShift = sin(scroll * TWO_PI) * 0.06f,
                    )
                }
                val shiftY = if (ambientMotion) sin(t * TWO_PI / 1.35f) * (h * 0.07f) else 0f
                drawVectorMagnifier(
                    center = Offset(w * 0.76f, h * 0.54f + shiftY),
                    radius = w * 0.115f,
                    rimColor = CODEX_MINT_CYAN,
                    glassColor = Color(0xAACCFBF1),
                    handleColor = CODEX_LIGHT,
                )
            }

            MascotToolKind.EditCommand -> {
                val cycle = if (ambientMotion) (t % 0.78f) else 0.15f
                val tapPeak = cycle < 0.20f
                val recoilX = if (ambientMotion && tapPeak) -w * 0.025f else 0f
                val promptFlash = !ambientMotion || ((t * 7f).toInt() % 2 == 0)
                translate(left = recoilX) {
                    scale(scale = 0.94f * morphScale, pivot = center) {
                        drawCodexGlassCard(cache = cache, offline = false)
                        drawCodexContent(
                            cache = cache,
                            offline = false,
                            showCursor = promptFlash,
                            promptGlowAlpha = if (promptFlash) 0.45f else 0.20f,
                            barShift = 0f,
                        )
                    }
                }
                drawVectorWrench(
                    pivot = Offset(w * 0.80f, h * 0.34f),
                    scaleSize = w * 0.26f,
                    angleDeg = if (tapPeak) 18f else -12f,
                    metalColor = CODEX_MINT_CYAN,
                    shaftColor = Color(0xFF94A3B8),
                )
            }
        }

        is AgentMascotState.NeedsAttention -> {
            val pulse = if (ambientMotion) 0.5f + 0.5f * sin(t * TWO_PI / 0.95f) else 1f
            val nudgeX = if (ambientMotion && (t % 1.4f) < 0.24f) {
                sin((t % 1.4f) / 0.24f * TWO_PI) * (w * 0.035f)
            } else {
                0f
            }
            translate(left = nudgeX) {
                scale(scale = (0.97f + 0.04f * pulse) * morphScale, pivot = center) {
                    drawCodexGlassCard(cache = cache, offline = false)
                    val alert = attentionColor.copy(alpha = 0.72f + 0.28f * pulse)
                    drawLine(
                        color = alert,
                        start = Offset(center.x, h * 0.42f),
                        end = Offset(center.x, h * 0.58f),
                        strokeWidth = w * 0.075f,
                        cap = StrokeCap.Round,
                    )
                    drawCircle(alert, radius = w * 0.042f, center = Offset(center.x, h * 0.68f))
                }
            }
        }

        is AgentMascotState.Done -> {
            val p = doneProgress
            val hop = sin(p * PI.toFloat())
            translate(top = -h * 0.10f * hop) {
                scale(scale = morphScale, pivot = center) {
                    drawCodexGlassCard(cache = cache, offline = false)
                    // Soft glow + crisp mint-cyan checkmark
                    drawPath(
                        cache.codexCheckPath,
                        color = CODEX_MINT_GLOW.copy(alpha = 0.30f),
                        style = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                    drawPath(
                        cache.codexCheckPath,
                        color = CODEX_MINT_CYAN,
                        style = Stroke(width = w * 0.062f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawCodexGlassCard(
    cache: MascotVectorCache,
    offline: Boolean,
) {
    val w = size.width
    val h = size.height
    val cardLeft = w * 0.11f
    val cardTop = h * 0.16f
    val cardW = w * 0.78f
    val cardH = h * 0.68f
    val cardR = CornerRadius(w * 0.19f, w * 0.19f)

    val fillBrush = (if (offline) cache.codexOfflineFillBrush else cache.codexCardBrush) ?: return
    val rimBrush = (if (offline) cache.codexOfflineRimBrush else cache.codexRimBrush) ?: return

    drawRoundRect(
        brush = fillBrush,
        topLeft = Offset(cardLeft, cardTop),
        size = Size(cardW, cardH),
        cornerRadius = cardR,
    )

    if (!offline) {
        val sheenBrush = cache.codexSheenBrush
        if (sheenBrush != null) {
            clipPath(cache.codexCardClipPath) {
                drawPath(cache.codexSheenPath, brush = sheenBrush)
            }
        }
    }

    // Crisp silver-white inner rim highlight
    drawRoundRect(
        brush = rimBrush,
        topLeft = Offset(cardLeft + w * 0.01f, cardTop + h * 0.01f),
        size = Size(cardW - w * 0.02f, cardH - h * 0.02f),
        cornerRadius = cardR,
        style = Stroke(width = w * 0.024f),
    )

    // 3 tiny top-left window dots
    val dotY = cardTop + h * 0.135f
    val dotR = w * 0.024f
    val dotAlpha = if (offline) 0.45f else 0.90f
    drawCircle(if (offline) OFFLINE_SLATE else CODEX_DOT_RED.copy(alpha = dotAlpha), dotR, Offset(cardLeft + w * 0.125f, dotY))
    drawCircle(if (offline) OFFLINE_SLATE else CODEX_DOT_AMBER.copy(alpha = dotAlpha), dotR, Offset(cardLeft + w * 0.215f, dotY))
    drawCircle(if (offline) OFFLINE_SLATE else CODEX_DOT_GREEN.copy(alpha = dotAlpha), dotR, Offset(cardLeft + w * 0.305f, dotY))
}

private fun DrawScope.drawCodexContent(
    cache: MascotVectorCache,
    offline: Boolean,
    showCursor: Boolean,
    promptGlowAlpha: Float,
    barShift: Float,
) {
    val w = size.width
    val h = size.height
    val promptColor = if (offline) OFFLINE_SLATE.copy(alpha = 0.65f) else CODEX_MINT_CYAN
    val barColor1 = if (offline) OFFLINE_SLATE.copy(alpha = 0.40f) else CODEX_BAR_PRIMARY.copy(alpha = 0.72f)
    val barColor2 = if (offline) OFFLINE_SLATE.copy(alpha = 0.32f) else CODEX_BAR_SECONDARY.copy(alpha = 0.56f)

    // Glowing `>` prompt
    if (!offline && promptGlowAlpha > 0f) {
        drawPath(
            path = cache.codexPromptPath,
            color = CODEX_MINT_GLOW.copy(alpha = promptGlowAlpha),
            style = Stroke(width = w * 0.095f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
    drawPath(
        path = cache.codexPromptPath,
        color = promptColor,
        style = Stroke(width = w * 0.048f, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )

    // `_` cursor
    if (showCursor) {
        if (!offline && promptGlowAlpha > 0f) {
            drawLine(
                color = CODEX_MINT_GLOW.copy(alpha = promptGlowAlpha),
                start = Offset(w * 0.415f, h * 0.58f),
                end = Offset(w * 0.555f, h * 0.58f),
                strokeWidth = w * 0.090f,
                cap = StrokeCap.Round,
            )
        }
        drawLine(
            color = promptColor,
            start = Offset(w * 0.415f, h * 0.58f),
            end = Offset(w * 0.555f, h * 0.58f),
            strokeWidth = w * 0.046f,
            cap = StrokeCap.Round,
        )
    }

    // 2 short sleek rounded code bar lines
    val barH = h * 0.046f
    val barR = CornerRadius(barH * 0.5f, barH * 0.5f)
    val b1W = w * (0.20f + barShift).coerceIn(0.12f, 0.26f)
    drawRoundRect(barColor1, Offset(w * 0.59f, h * 0.487f), Size(b1W, barH), barR)
    drawRoundRect(barColor2, Offset(w * 0.26f, h * 0.675f), Size(w * (0.34f - barShift).coerceIn(0.22f, 0.42f), barH), barR)
}

// =================================================== 4. Generic Smooth ==

private fun DrawScope.drawGenericMascot(
    state: AgentMascotState,
    palette: MascotPalette,
    cache: MascotVectorCache,
    attentionColor: Color,
    runningColor: Color,
    t: Float,
    morphScale: Float,
    doneProgress: Float,
    ambientMotion: Boolean,
) {
    cache.ensureGenericBrushes(size, palette.primary, palette.secondary)
    val bodyBrush = cache.genericBodyBrush ?: return
    val sheenBrush = cache.genericSheenBrush ?: return
    val w = size.width
    val h = size.height

    val breath = if (ambientMotion) sin(t * TWO_PI / 3.1f) else 0f
    val blink = computeBlinkScale(t, ambientMotion)
    val bobY = if (ambientMotion) -h * 0.018f * breath else 0f

    translate(top = bobY) {
        scale(scale = (1f + 0.025f * breath) * morphScale, pivot = center) {
            drawRoundRect(
                brush = bodyBrush,
                topLeft = Offset(w * 0.20f, h * 0.20f),
                size = Size(w * 0.60f, h * 0.60f),
                cornerRadius = CornerRadius(w * 0.22f, w * 0.22f),
            )
            drawRoundRect(
                brush = sheenBrush,
                topLeft = Offset(w * 0.23f, h * 0.22f),
                size = Size(w * 0.54f, h * 0.24f),
                cornerRadius = CornerRadius(w * 0.18f, w * 0.18f),
            )
            when (state) {
                is AgentMascotState.NeedsAttention -> {
                    drawAttentionBadge(Offset(w * 0.80f, h * 0.20f), w * 0.105f, attentionColor, 1f)
                }
                is AgentMascotState.Done -> {
                    drawCircle(runningColor, w * 0.11f * (0.85f + 0.2f * sin(doneProgress * PI.toFloat())), Offset(w * 0.78f, h * 0.22f))
                }
                else -> Unit
            }
            val eyeH = (h * 0.105f * blink).coerceAtLeast(w * 0.022f)
            val eyeW = w * 0.074f
            drawRoundRect(palette.eye, Offset(w * 0.37f - eyeW * 0.5f, h * 0.50f - eyeH * 0.5f), Size(eyeW, eyeH), CornerRadius(eyeW * 0.5f, eyeW * 0.5f))
            drawRoundRect(palette.eye, Offset(w * 0.63f - eyeW * 0.5f, h * 0.50f - eyeH * 0.5f), Size(eyeW, eyeH), CornerRadius(eyeW * 0.5f, eyeW * 0.5f))
        }
    }
}

// ====================================================== Offline States ==

/**
 * 离线休眠态：无角标、无像素网格，保留柔和通透玻璃拟态轮廓。
 */
private fun DrawScope.drawOfflineMascot(
    species: MascotSpecies,
    palette: MascotPalette,
    cache: MascotVectorCache,
    morphScale: Float,
) {
    val w = size.width
    val h = size.height
    scale(scale = 0.96f * morphScale, pivot = center) {
        when (species) {
            MascotSpecies.Gemini,
            MascotSpecies.Agy -> {
                // 安静的空心磨砂四芒星轮廓 + 2 颗微弱空心小星芒
                drawPath(
                    path = cache.geminiStarPath,
                    color = GEMINI_PERIWINKLE.copy(alpha = 0.10f),
                )
                drawPath(
                    path = cache.geminiStarPath,
                    color = OFFLINE_SLATE.copy(alpha = 0.78f),
                    style = Stroke(width = w * 0.044f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                translate(left = w * 0.80f, top = h * 0.22f) {
                    drawPath(
                        cache.geminiSparkleLargePath,
                        color = OFFLINE_SLATE.copy(alpha = 0.55f),
                        style = Stroke(width = w * 0.022f, join = StrokeJoin.Round),
                    )
                }
                translate(left = w * 0.19f, top = h * 0.77f) {
                    drawPath(
                        cache.geminiSparkleSmallPath,
                        color = OFFLINE_SLATE.copy(alpha = 0.45f),
                        style = Stroke(width = w * 0.020f, join = StrokeJoin.Round),
                    )
                }
            }

            MascotSpecies.Codex -> {
                drawCodexGlassCard(cache = cache, offline = true)
                drawCodexContent(
                    cache = cache,
                    offline = true,
                    showCursor = true,
                    promptGlowAlpha = 0f,
                    barShift = 0f,
                )
            }

            else -> {
                // Claude 及通用：低饱和度磨砂珊瑚轮廓 + 闭眼睡颜 `︶ ︶` + 微笑
                val bodyLeft = w * 0.19f
                val bodyTop = h * 0.22f
                val bodyW = w * 0.62f
                val bodyH = h * 0.48f
                val cornerR = CornerRadius(w * 0.115f, w * 0.115f)
                val fill = cache.claudeOfflineFillBrush ?: return
                val strokeColor = if (species == MascotSpecies.Claude) {
                    CLAUDE_BODY.copy(alpha = 0.55f)
                } else {
                    palette.primary.copy(alpha = 0.45f)
                }
                // Subtle stubby feet & side arms silhouette
                val legW = w * 0.088f
                val legH = h * 0.175f
                val legTop = h * 0.665f
                val legR = CornerRadius(w * 0.036f, w * 0.036f)
                drawRoundRect(fill, Offset(w * 0.245f, legTop), Size(legW, legH), legR)
                drawRoundRect(fill, Offset(w * 0.365f, legTop), Size(legW, legH), legR)
                drawRoundRect(fill, Offset(w * 0.547f, legTop), Size(legW, legH), legR)
                drawRoundRect(fill, Offset(w * 0.667f, legTop), Size(legW, legH), legR)

                val armW = w * 0.11f
                val armH = h * 0.10f
                val armY = h * 0.435f
                val armR = CornerRadius(w * 0.05f, w * 0.05f)
                drawRoundRect(fill, Offset(bodyLeft - armW * 0.64f, armY), Size(armW, armH), armR)
                drawRoundRect(fill, Offset(bodyLeft + bodyW - armW * 0.36f, armY), Size(armW, armH), armR)

                drawRoundRect(fill, Offset(bodyLeft, bodyTop), Size(bodyW, bodyH), cornerR)
                drawRoundRect(
                    color = strokeColor,
                    topLeft = Offset(bodyLeft, bodyTop),
                    size = Size(bodyW, bodyH),
                    cornerRadius = cornerR,
                    style = Stroke(width = w * 0.032f),
                )
                // Sleeping closed eyes `︶ ︶` and subtle smile
                val eyeColor = if (species == MascotSpecies.Claude) Color(0xFF8C6253).copy(alpha = 0.78f) else OFFLINE_SLATE
                drawPath(cache.claudeSleepLeftPath, eyeColor, style = Stroke(width = w * 0.032f, cap = StrokeCap.Round))
                drawPath(cache.claudeSleepRightPath, eyeColor, style = Stroke(width = w * 0.032f, cap = StrokeCap.Round))
                drawPath(cache.claudeSmilePath, eyeColor.copy(alpha = 0.68f), style = Stroke(width = w * 0.026f, cap = StrokeCap.Round))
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
)

private fun resolveMascotPalette(flavor: String?, isDark: Boolean): MascotPalette {
    val eyeColor = if (isDark) Color(0xFFFDF8F2) else Color(0xFF1F2329)
    val brightHighlight = Color.White.copy(alpha = if (isDark) 0.90f else 0.78f)
    return when (flavor?.trim()?.lowercase().orEmpty()) {
        "claude" -> MascotPalette(
            species = MascotSpecies.Claude,
            primary = CLAUDE_BODY,
            secondary = CLAUDE_DEPTH,
            highlight = CLAUDE_HIGHLIGHT,
            eye = CLAUDE_EYE,
            glowTint = CLAUDE_BODY,
        )
        "codex" -> MascotPalette(
            species = MascotSpecies.Codex,
            primary = CODEX_MINT_CYAN,
            secondary = CODEX_LIGHT,
            highlight = brightHighlight,
            eye = CODEX_MINT_CYAN,
            glowTint = CODEX_MINT_CYAN,
        )
        "gemini" -> MascotPalette(
            species = MascotSpecies.Gemini,
            primary = GEMINI_PERIWINKLE,
            secondary = GEMINI_VIOLET,
            highlight = brightHighlight,
            eye = brightHighlight,
            glowTint = GEMINI_PERIWINKLE,
        )
        "agy" -> MascotPalette(
            species = MascotSpecies.Agy,
            primary = GEMINI_CYAN,
            secondary = GEMINI_VIOLET,
            highlight = brightHighlight,
            eye = brightHighlight,
            glowTint = GEMINI_CYAN,
        )
        "cursor" -> MascotPalette(
            species = MascotSpecies.Generic,
            primary = if (isDark) Color(0xFF8FB3FF) else Color(0xFF3E6CE0),
            secondary = if (isDark) Color(0xFF5E82CC) else Color(0xFF294CA8),
            highlight = brightHighlight,
            eye = eyeColor,
            glowTint = if (isDark) Color(0xFF8FB3FF) else Color(0xFF3E6CE0),
        )
        "grok" -> MascotPalette(
            species = MascotSpecies.Generic,
            primary = if (isDark) Color(0xFFD2D8E0) else Color(0xFF3A414A),
            secondary = if (isDark) Color(0xFF949EAA) else Color(0xFF5C6570),
            highlight = brightHighlight,
            eye = if (isDark) Color(0xFF16191D) else Color(0xFFF7F9FC),
            glowTint = if (isDark) Color(0xFFD2D8E0) else Color(0xFF3A414A),
        )
        "kimi" -> MascotPalette(
            species = MascotSpecies.Generic,
            primary = Color(0xFF4A90E2),
            secondary = Color(0xFF2F69B2),
            highlight = brightHighlight,
            eye = eyeColor,
            glowTint = Color(0xFF4A90E2),
        )
        "opencode" -> MascotPalette(
            species = MascotSpecies.Generic,
            primary = Color(0xFF4FB3A2),
            secondary = Color(0xFF328275),
            highlight = brightHighlight,
            eye = eyeColor,
            glowTint = Color(0xFF4FB3A2),
        )
        "pi" -> MascotPalette(
            species = MascotSpecies.Generic,
            primary = Color(0xFFB37EE5),
            secondary = Color(0xFF8455B8),
            highlight = brightHighlight,
            eye = eyeColor,
            glowTint = Color(0xFFB37EE5),
        )
        "copilot" -> MascotPalette(
            species = MascotSpecies.Generic,
            primary = if (isDark) Color(0xFF79C0FF) else Color(0xFF2F6FE4),
            secondary = if (isDark) Color(0xFF4886C4) else Color(0xFF1F4FA8),
            highlight = brightHighlight,
            eye = eyeColor,
            glowTint = if (isDark) Color(0xFF79C0FF) else Color(0xFF2F6FE4),
        )
        else -> MascotPalette(
            species = MascotSpecies.Generic,
            primary = if (isDark) Color(0xFF9AA8BA) else Color(0xFF667486),
            secondary = if (isDark) Color(0xFF728091) else Color(0xFF4B5665),
            highlight = brightHighlight,
            eye = eyeColor,
            glowTint = if (isDark) Color(0xFF9AA8BA) else Color(0xFF667486),
        )
    }
}

private fun DrawScope.drawVectorMagnifier(
    center: Offset,
    radius: Float,
    rimColor: Color,
    glassColor: Color,
    handleColor: Color,
) {
    drawCircle(color = glassColor, radius = radius, center = center)
    drawCircle(color = rimColor, radius = radius, center = center, style = Stroke(width = radius * 0.34f))
    drawLine(
        color = handleColor,
        start = Offset(center.x + radius * 0.72f, center.y + radius * 0.72f),
        end = Offset(center.x + radius * 1.48f, center.y + radius * 1.48f),
        strokeWidth = radius * 0.42f,
        cap = StrokeCap.Round,
    )
}

private fun DrawScope.drawVectorWrench(
    pivot: Offset,
    scaleSize: Float,
    angleDeg: Float,
    metalColor: Color,
    shaftColor: Color,
) {
    rotate(degrees = angleDeg, pivot = pivot) {
        drawLine(
            color = shaftColor,
            start = Offset(pivot.x - scaleSize * 0.40f, pivot.y + scaleSize * 0.40f),
            end = Offset(pivot.x + scaleSize * 0.16f, pivot.y - scaleSize * 0.16f),
            strokeWidth = scaleSize * 0.19f,
            cap = StrokeCap.Round,
        )
        drawCircle(
            color = metalColor,
            radius = scaleSize * 0.20f,
            center = Offset(pivot.x + scaleSize * 0.22f, pivot.y - scaleSize * 0.22f),
            style = Stroke(width = scaleSize * 0.11f),
        )
    }
}

private fun DrawScope.drawAttentionBadge(
    center: Offset,
    radius: Float,
    color: Color,
    alpha: Float,
) {
    drawCircle(color = color.copy(alpha = alpha), radius = radius, center = center)
    drawLine(
        color = Color.White.copy(alpha = alpha),
        start = Offset(center.x, center.y - radius * 0.42f),
        end = Offset(center.x, center.y + radius * 0.08f),
        strokeWidth = radius * 0.34f,
        cap = StrokeCap.Round,
    )
    drawCircle(
        color = Color.White.copy(alpha = alpha),
        radius = radius * 0.17f,
        center = Offset(center.x, center.y + radius * 0.42f),
    )
}

// =========================================== V5: Full-Icon Hero Morphs ==

/** 思考中大变身：暖金发亮小灯泡 + 柔和呼吸光芒（32dp 顶栏非舞台模式）。 */
private fun DrawScope.drawHeroThinkingLightbulb(
    t: Float,
    morphScale: Float,
    ambientMotion: Boolean,
) {
    val w = size.width
    val h = size.height
    val pulse = if (ambientMotion) 0.5f + 0.5f * sin(t * TWO_PI / 1.8f) else 0.7f
    val bobY = if (ambientMotion) -h * 0.03f * sin(t * TWO_PI / 2.2f) else 0f
    translate(top = bobY) {
        scale(scale = morphScale * (0.97f + 0.04f * pulse), pivot = center) {
            val rayColor = Color(0xFFF6C343).copy(alpha = 0.45f + 0.45f * pulse)
            val angles = floatArrayOf(-150f, -120f, -90f, -60f, -30f)
            for (deg in angles) {
                rotate(degrees = deg, pivot = Offset(center.x, h * 0.42f)) {
                    drawLine(
                        color = rayColor,
                        start = Offset(center.x + w * 0.34f, h * 0.42f),
                        end = Offset(center.x + w * 0.44f, h * 0.42f),
                        strokeWidth = w * 0.055f,
                        cap = StrokeCap.Round,
                    )
                }
            }
            drawCircle(
                color = Color(0xFFFFD54F),
                radius = w * 0.27f,
                center = Offset(center.x, h * 0.42f),
            )
            drawCircle(
                color = Color(0xFFFFF3B0),
                radius = w * 0.14f,
                center = Offset(center.x - w * 0.06f, h * 0.35f),
            )
            drawRoundRect(
                color = Color(0xFF90A4AE),
                topLeft = Offset(center.x - w * 0.12f, h * 0.66f),
                size = Size(w * 0.24f, h * 0.14f),
                cornerRadius = CornerRadius(w * 0.05f, w * 0.05f),
            )
            drawRoundRect(
                color = Color(0xFF607D8B),
                topLeft = Offset(center.x - w * 0.08f, h * 0.79f),
                size = Size(w * 0.16f, h * 0.07f),
                cornerRadius = CornerRadius(w * 0.035f, w * 0.035f),
            )
        }
    }
}

/** 读文件/搜索大变身：翻开的蓝皮书 + 左右轻扫的放大镜（32dp 顶栏非舞台模式）。 */
private fun DrawScope.drawHeroReadingBook(
    t: Float,
    morphScale: Float,
    ambientMotion: Boolean,
) {
    val w = size.width
    val h = size.height
    val sweep = if (ambientMotion) sin(t * TWO_PI / 1.6f) else 0.25f
    scale(scale = morphScale, pivot = center) {
        drawRoundRect(
            color = Color(0xFF2F6FDE),
            topLeft = Offset(w * 0.10f, h * 0.28f),
            size = Size(w * 0.80f, h * 0.50f),
            cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
        )
        drawRoundRect(
            color = Color(0xFFFDF8EE),
            topLeft = Offset(w * 0.15f, h * 0.24f),
            size = Size(w * 0.33f, h * 0.46f),
            cornerRadius = CornerRadius(w * 0.04f, w * 0.04f),
        )
        drawRoundRect(
            color = Color(0xFFF7F0E2),
            topLeft = Offset(w * 0.52f, h * 0.24f),
            size = Size(w * 0.33f, h * 0.46f),
            cornerRadius = CornerRadius(w * 0.04f, w * 0.04f),
        )
        val lineCol = Color(0xFF9AA7B8)
        for (i in 0..2) {
            val y = h * (0.35f + i * 0.10f)
            drawLine(lineCol, Offset(w * 0.20f, y), Offset(w * 0.43f, y), strokeWidth = w * 0.035f, cap = StrokeCap.Round)
            drawLine(lineCol, Offset(w * 0.57f, y), Offset(w * 0.80f, y), strokeWidth = w * 0.035f, cap = StrokeCap.Round)
        }
        val lx = center.x + sweep * w * 0.16f
        val ly = h * 0.42f + (if (ambientMotion) cos(t * TWO_PI / 1.6f) * h * 0.04f else 0f)
        drawCircle(color = Color(0xAA9ED0FF), radius = w * 0.17f, center = Offset(lx, ly))
        drawCircle(color = Color(0xFF284B7A), radius = w * 0.17f, center = Offset(lx, ly), style = Stroke(width = w * 0.055f))
        drawLine(
            color = Color(0xFF284B7A),
            start = Offset(lx + w * 0.12f, ly + w * 0.12f),
            end = Offset(lx + w * 0.25f, ly + w * 0.25f),
            strokeWidth = w * 0.07f,
            cap = StrokeCap.Round,
        )
    }
}

/** 改代码/跑命令大变身：倾斜动笔的珊瑚铅笔 + 简洁代码徽章（32dp 顶栏非舞台模式）。 */
private fun DrawScope.drawHeroCodingPencil(
    t: Float,
    morphScale: Float,
    ambientMotion: Boolean,
) {
    val w = size.width
    val h = size.height
    val jiggle = if (ambientMotion) sin(t * TWO_PI / 0.85f) else 0f
    scale(scale = morphScale, pivot = center) {
        drawRoundRect(
            color = Color(0xFFDCE4EE),
            topLeft = Offset(w * 0.42f, h * 0.54f),
            size = Size(w * 0.48f, h * 0.30f),
            cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
        )
        drawLine(Color(0xFF475569), Offset(w * 0.56f, h * 0.63f), Offset(w * 0.50f, h * 0.69f), strokeWidth = w * 0.042f, cap = StrokeCap.Round)
        drawLine(Color(0xFF475569), Offset(w * 0.50f, h * 0.69f), Offset(w * 0.56f, h * 0.75f), strokeWidth = w * 0.042f, cap = StrokeCap.Round)
        drawLine(Color(0xFF475569), Offset(w * 0.76f, h * 0.63f), Offset(w * 0.82f, h * 0.69f), strokeWidth = w * 0.042f, cap = StrokeCap.Round)
        drawLine(Color(0xFF475569), Offset(w * 0.82f, h * 0.69f), Offset(w * 0.76f, h * 0.75f), strokeWidth = w * 0.042f, cap = StrokeCap.Round)
        drawLine(Color(0xFF64748B), Offset(w * 0.69f, h * 0.61f), Offset(w * 0.63f, h * 0.77f), strokeWidth = w * 0.038f, cap = StrokeCap.Round)

        translate(left = jiggle * w * 0.025f, top = abs(jiggle) * -h * 0.03f) {
            rotate(degrees = 42f + jiggle * 6f, pivot = Offset(w * 0.44f, h * 0.44f)) {
                drawRoundRect(
                    color = Color(0xFFF27850),
                    topLeft = Offset(w * 0.34f, h * 0.16f),
                    size = Size(w * 0.20f, h * 0.44f),
                    cornerRadius = CornerRadius(w * 0.03f, w * 0.03f),
                )
                drawRoundRect(
                    color = Color(0xFFF4B6A8),
                    topLeft = Offset(w * 0.34f, h * 0.10f),
                    size = Size(w * 0.20f, h * 0.09f),
                    cornerRadius = CornerRadius(w * 0.04f, w * 0.04f),
                )
                drawCircle(color = Color(0xFF334155), radius = w * 0.055f, center = Offset(w * 0.44f, h * 0.66f))
            }
        }
    }
}

/** 等你确认大变身：暖琥珀摇摆铃铛 + 声波（32dp 顶栏非舞台模式）。 */
private fun DrawScope.drawHeroAttentionBell(
    attentionColor: Color,
    t: Float,
    morphScale: Float,
    ambientMotion: Boolean,
) {
    val w = size.width
    val h = size.height
    val swing = if (ambientMotion) sin(t * TWO_PI / 1.15f) * 14f else 10f
    rotate(degrees = swing, pivot = Offset(center.x, h * 0.18f)) {
        scale(scale = morphScale, pivot = center) {
            val waveAlpha = if (ambientMotion) 0.4f + 0.5f * abs(sin(t * TWO_PI / 1.15f)) else 0.7f
            drawArc(
                color = attentionColor.copy(alpha = waveAlpha),
                startAngle = -35f,
                sweepAngle = 70f,
                useCenter = false,
                topLeft = Offset(w * 0.08f, h * 0.24f),
                size = Size(w * 0.84f, h * 0.52f),
                style = Stroke(width = w * 0.055f, cap = StrokeCap.Round),
            )
            drawArc(
                color = attentionColor.copy(alpha = waveAlpha),
                startAngle = 145f,
                sweepAngle = 70f,
                useCenter = false,
                topLeft = Offset(w * 0.08f, h * 0.24f),
                size = Size(w * 0.84f, h * 0.52f),
                style = Stroke(width = w * 0.055f, cap = StrokeCap.Round),
            )
            drawCircle(color = attentionColor, radius = w * 0.06f, center = Offset(center.x, h * 0.18f))
            drawCircle(color = Color(0xFFFFB74D), radius = w * 0.22f, center = Offset(center.x, h * 0.43f))
            drawRoundRect(
                color = attentionColor,
                topLeft = Offset(center.x - w * 0.27f, h * 0.46f),
                size = Size(w * 0.54f, h * 0.22f),
                cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
            )
            drawCircle(color = Color(0xFFE68A00), radius = w * 0.075f, center = Offset(center.x, h * 0.73f))
        }
    }
}

/** 刚完成大变身：清爽绿勾徽章 + 轻快弹跳（32dp 顶栏非舞台模式）。 */
private fun DrawScope.drawHeroDoneBadge(
    doneProgress: Float,
    morphScale: Float,
    ambientMotion: Boolean,
) {
    val w = size.width
    val h = size.height
    val pop = if (ambientMotion) 1f + 0.12f * sin(doneProgress.coerceIn(0f, 1f) * PI.toFloat()) else 1f
    scale(scale = morphScale * pop, pivot = center) {
        drawCircle(color = Color(0xFF34C759), radius = w * 0.36f, center = center)
        drawCircle(color = Color(0xFF28A745), radius = w * 0.36f, center = center, style = Stroke(width = w * 0.04f))
        drawLine(Color.White, Offset(w * 0.34f, h * 0.51f), Offset(w * 0.45f, h * 0.62f), strokeWidth = w * 0.085f, cap = StrokeCap.Round)
        drawLine(Color.White, Offset(w * 0.45f, h * 0.62f), Offset(w * 0.67f, h * 0.39f), strokeWidth = w * 0.085f, cap = StrokeCap.Round)
    }
}
