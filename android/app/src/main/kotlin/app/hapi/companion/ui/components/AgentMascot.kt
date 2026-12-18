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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.theme.LocalAmbientMotion
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiSemantic
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.delay

/** 吉祥物在工具运行时的动作大类。 */
enum class MascotToolKind {
    /** 读文件 / 搜索 / 检索：放大镜扫视。 */
    ReadSearch,
    /** 改代码 / 写文件 / 跑命令：扳手摆动敲击。 */
    EditCommand,
}

/** 吉祥物 5 态形变状态机（V4）。 */
sealed interface AgentMascotState {
    data object Idle : AgentMascotState
    data object Thinking : AgentMascotState
    data class Working(val toolKind: MascotToolKind) : AgentMascotState
    data object NeedsAttention : AgentMascotState
    data object Done : AgentMascotState
}

/** 30fps 限频间隔：微像素呼吸与形变在 30fps 与 120fps 观感一致，省绘制开销。 */
private const val MASCOT_FRAME_MS = 33L
private const val MIN_DWELL_MS = 650L
private const val DONE_PULSE_MS = 820L
private const val MORPH_DURATION_SEC = 0.28f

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

/**
 * 16×16 圆角柔光微像素 Agent 吉祥物（V4）。
 *
 * - 纯 Compose `Canvas` 绘制，零位图与重型动图开销；
 * - 4 套主力专属点阵（`claude` / `codex` / `gemini` / `agy`）+ 6 套品牌着色素模 + 中性兜底；
 * - 内置 650ms 最小驻留防抖（`NeedsAttention` 最高优先级立即打断）与 0.8s `Done` 一次性完成弹跳；
 * - 读屏树标记 `clearAndSetSemantics {}`，语义统一合并到外层顶栏可点锚点。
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

    // 带防抖与 Done 脉冲的展示状态机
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
            // NeedsAttention 最高优先级，绕过驻留窗立刻切换
            state is AgentMascotState.NeedsAttention -> {
                displayedState = state
                lastCommittedAt = nowMs
                morphStartSec = clock.value
            }
            // 从活跃态自然落回 Idle 时播一次 ~0.8s Done 脉冲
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
        is AgentMascotState.Done -> semantic.running
        else -> palette.primary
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
        val morphScale = if (morphProgress < 1f) mascotMorphScale(morphProgress) else 1f

        // 背后径向柔光（半径 1.35x，深色 0.24f / 浅色 0.14f；NeedsAttention 加温和脉冲）
        val baseGlowAlpha = if (isDark) 0.24f else 0.14f
        val glowAlpha = if (displayedState is AgentMascotState.NeedsAttention && ambientMotion) {
            val pulse = 0.5f + 0.5f * sin(t * 2f * PI.toFloat() / 1.4f)
            baseGlowAlpha * (0.85f + 0.65f * pulse)
        } else {
            baseGlowAlpha
        }
        val glowRadius = this.size.minDimension * 0.675f // 1.35x half-size
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(glowColor.copy(alpha = glowAlpha), Color.Transparent),
                center = center,
                radius = glowRadius,
            ),
            radius = glowRadius,
            center = center,
        )

        val current = displayedState
        when (current) {
            is AgentMascotState.Idle -> {
                val breath = if (ambientMotion) 0.99f + 0.03f * sin(t * 2f * PI.toFloat() / 3.2f) else 1f
                val floatY = if (ambientMotion && palette.floats) {
                    sin(t * 2f * PI.toFloat() / 2.6f) * (this.size.height * 0.045f)
                } else {
                    0f
                }
                val blink = ambientMotion && ((t % 4.8f) > 4.62f)
                translate(top = floatY) {
                    scale(scale = breath * morphScale, pivot = center) {
                        drawPixelGrid(
                            grid = palette.grid,
                            palette = palette,
                            blink = blink,
                            raisedArms = false,
                        )
                    }
                }
            }

            is AgentMascotState.Thinking -> {
                scale(scale = morphScale, pivot = center) {
                    drawThoughtBubbleGrid(
                        primary = palette.primary,
                        accent = palette.secondary,
                        dotColor = palette.eye,
                        seconds = t,
                        ambientMotion = ambientMotion,
                    )
                }
            }

            is AgentMascotState.Working -> {
                scale(scale = morphScale, pivot = center) {
                    when (current.toolKind) {
                        MascotToolKind.ReadSearch -> {
                            val sweepX = if (ambientMotion) {
                                sin(t * 2f * PI.toFloat() / 1.5f) * (this.size.width * 0.07f)
                            } else {
                                0f
                            }
                            translate(left = sweepX) {
                                drawMagnifierGrid(palette.primary, palette.secondary, palette.highlight)
                            }
                        }

                        MascotToolKind.EditCommand -> {
                            val twistDeg = if (ambientMotion) {
                                sin(t * 2f * PI.toFloat() / 0.9f) * 14f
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

            is AgentMascotState.NeedsAttention -> {
                val bobY = if (ambientMotion) {
                    -kotlin.math.abs(sin(t * 2f * PI.toFloat() / 1.1f)) * (this.size.height * 0.05f)
                } else {
                    0f
                }
                translate(top = bobY) {
                    scale(scale = morphScale, pivot = center) {
                        drawPixelGrid(
                            grid = palette.grid,
                            palette = palette,
                            blink = false,
                            raisedArms = true,
                            attentionAccent = semantic.attention,
                        )
                    }
                }
            }

            is AgentMascotState.Done -> {
                val bounce = if (ambientMotion) {
                    1f + 0.06f * sin(t * 2f * PI.toFloat() / 0.5f)
                } else {
                    1f
                }
                scale(scale = bounce * morphScale, pivot = center) {
                    drawCheckmarkGrid(
                        primary = semantic.running,
                        highlight = palette.highlight,
                    )
                }
            }
        }

        // 顶栏态右下角在线/离线状态点（绿 = 在线，灰 = 离线）
        if (online != null) {
            val dotRadius = (this.size.minDimension * 0.12f).coerceIn(2.6.dp.toPx(), 4.5.dp.toPx())
            val dotCenter = Offset(
                x = this.size.width - dotRadius - 0.5.dp.toPx(),
                y = this.size.height - dotRadius - 0.5.dp.toPx(),
            )
            drawCircle(
                color = dotBorderColor.copy(alpha = 0.85f),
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

private data class MascotPalette(
    val primary: Color,
    val secondary: Color,
    val highlight: Color,
    val eye: Color,
    val grid: Array<String>,
    val floats: Boolean = false,
)

private fun resolveMascotPalette(flavor: String?, isDark: Boolean): MascotPalette {
    val eyeColor = if (isDark) Color(0xFFFDF8F2) else Color(0xFF1F2329)
    val brightHighlight = Color(0xFFFFFFFF).copy(alpha = if (isDark) 0.88f else 0.76f)
    return when (flavor?.trim()?.lowercase().orEmpty()) {
        "claude" -> MascotPalette(
            primary = Color(0xFFE07A5F),
            secondary = Color(0xFFC85D43),
            highlight = Color(0xFFF5B7A3),
            eye = Color(0xFF231815),
            grid = GRID_CLAUDE,
        )
        "codex" -> MascotPalette(
            primary = Color(0xFF46B87A),
            secondary = Color(0xFF2E8D5B),
            highlight = Color(0xFF9DEBC0),
            eye = Color(0xFFE8FFF2),
            grid = GRID_CODEX,
        )
        "gemini" -> MascotPalette(
            primary = Color(0xFF5B9BFF),
            secondary = Color(0xFF9C6BFF),
            highlight = brightHighlight,
            eye = brightHighlight,
            grid = GRID_GEMINI,
        )
        "agy" -> MascotPalette(
            primary = Color(0xFF64C5D6),
            secondary = Color(0xFFA7B8C8),
            highlight = brightHighlight,
            eye = Color(0xFF1A2833),
            grid = GRID_AGY,
            floats = true,
        )
        "cursor" -> MascotPalette(
            primary = if (isDark) Color(0xFF8FB3FF) else Color(0xFF3E6CE0),
            secondary = if (isDark) Color(0xFF5E82CC) else Color(0xFF294CA8),
            highlight = brightHighlight,
            eye = eyeColor,
            grid = GRID_HELPER,
        )
        "grok" -> MascotPalette(
            primary = if (isDark) Color(0xFFD2D8E0) else Color(0xFF3A414A),
            secondary = if (isDark) Color(0xFF949EAA) else Color(0xFF5C6570),
            highlight = brightHighlight,
            eye = if (isDark) Color(0xFF16191D) else Color(0xFFF7F9FC),
            grid = GRID_HELPER,
        )
        "kimi" -> MascotPalette(
            primary = Color(0xFF4A90E2),
            secondary = Color(0xFF2F69B2),
            highlight = brightHighlight,
            eye = eyeColor,
            grid = GRID_HELPER,
        )
        "opencode" -> MascotPalette(
            primary = Color(0xFF4FB3A2),
            secondary = Color(0xFF328275),
            highlight = brightHighlight,
            eye = eyeColor,
            grid = GRID_HELPER,
        )
        "pi" -> MascotPalette(
            primary = Color(0xFFB37EE5),
            secondary = Color(0xFF8455B8),
            highlight = brightHighlight,
            eye = eyeColor,
            grid = GRID_HELPER,
        )
        "copilot" -> MascotPalette(
            primary = if (isDark) Color(0xFF79C0FF) else Color(0xFF2F6FE4),
            secondary = if (isDark) Color(0xFF4886C4) else Color(0xFF1F4FA8),
            highlight = brightHighlight,
            eye = eyeColor,
            grid = GRID_HELPER,
        )
        else -> MascotPalette(
            primary = if (isDark) Color(0xFF9AA8BA) else Color(0xFF667486),
            secondary = if (isDark) Color(0xFF728091) else Color(0xFF4B5665),
            highlight = brightHighlight,
            eye = eyeColor,
            grid = GRID_HELPER,
        )
    }
}

private fun DrawScope.drawCell(col: Int, row: Int, color: Color) {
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
        // 举起双臂 + 头顶琥珀叹号提示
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
    // 3 粒循环波浪像素点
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

/** Claude: 珊瑚橙圆润短耳小精灵（致敬 Clawd）。 */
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

/** Codex: 翠绿方形终端小机器人（屏幕脸 + 发光像素眼）。 */
private val GRID_CODEX = arrayOf(
    "................",
    ".......PP.......",
    "......PPPP......",
    "..PPPPPPPPPPPP..",
    "..PSSSSSSSSSSP..",
    "..PShSSSSSSSSP..".replace('h', 'H'),
    "..PSSEESSSEESP..",
    "..PSSSSSSSSSSP..",
    "..PSSSSEEESSSP..",
    "..PSSSSSSSSSSP..",
    "..PPPPPPPPPPPP..",
    "....PPPPPPPP....",
    "....PP....PP....",
    "...PPP....PPP...",
    "................",
    "................",
)

/** Gemini: 蓝紫渐变四芒星小精灵 + 微光星核。 */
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

/** Antigravity (agy): 青银浮空小宇航员。 */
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

/** 通用极简像素小助手（Cursor / Grok / Kimi / OpenCode / Pi / Copilot / 兜底）。 */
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

/** Thinking: 16×16 圆润像素思考气泡（内部 3 点动态绘制）。 */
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

/** Working (Read/Search): 16×16 像素放大镜。 */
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

/** Working (Edit/Command): 16×16 像素扳手。 */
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

/** Done: 16×16 一次性完成像素对勾。 */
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
