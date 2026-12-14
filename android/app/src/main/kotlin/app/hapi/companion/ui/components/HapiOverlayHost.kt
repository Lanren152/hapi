package app.hapi.companion.ui.components

import android.animation.ValueAnimator
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import app.hapi.companion.ui.theme.LocalHapiHazeState
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.ui.theme.Motion
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.HapiGlassBackdrop
import app.hapi.companion.ui.theme.hapiMenuGlassSurface
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/**
 * 根层浮层宿主（2026-11-28，223–227 收口）。
 *
 * **为什么存在**：Material3 的 [androidx.compose.material3.ModalBottomSheet] 在
 * 独立 Dialog 窗口里渲染，拿不到 Activity 背后的页面，所以「底层缩放 + 圆角 +
 * 压暗」这件事在调用点无法完成（M-14/S-14）。这个 Host 把页面和浮层放进同一个
 * composition、同一个窗口：
 *
 * 1. 页面包在 [Modifier.graphicsLayer] 容器里，浮层打开时缩到 0.96、四角 18dp
 *    圆角并压暗，关闭时反向；
 * 2. scrim 和浮层都只是这个 Box 的子节点，不是 Popup/Dialog，不会另开窗口；
 * 3. 浮层打开期间给页面挂 [clearAndSetSemantics]，读屏只能遍历浮层（等价于
 *    Dialog 的模态焦点），关闭后恢复；返回键由浮层里的 [BackHandler] 截获。
 *
 * 已知边界：浮层内容在 Host 位置组合，页面级 CompositionLocal（NavBackStackEntry
 * 的 lifecycle / ViewModelStoreOwner、SaveableStateRegistry、转场状态）由
 * [HapiModalBottomSheet] 捕获后在这里重新提供，别的页面私有 Local 不会自动带过来。
 */
@Composable
fun HapiOverlayHost(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val host = remember { HapiOverlayHostState() }
    host.scope = rememberCoroutineScope()
    // 页面采样层：浮层的磨砂玻璃从这里取背景。
    val hazeState = rememberHazeState()
    val menuScrim = remember { HapiMenuScrimState() }
    val menuScrimAlpha by animateFloatAsState(
        targetValue = if (menuScrim.visible) 1f else 0f,
        animationSpec = tween(Motion.Quick, easing = Motion.Effects),
        label = "menu-scrim",
    )

    CompositionLocalProvider(
        LocalHapiOverlayHost provides host,
        LocalHapiMenuScrim provides menuScrim,
        LocalHapiHazeState provides hazeState,
    ) {
        Box(
            modifier
                .fillMaxSize()
                .onSizeChanged { host.hostSize = it }
                .onGloballyPositioned { host.hostOrigin = it.positionInWindow() },
        ) {
            val visible = host.visibleEntry
            val overlayActive = visible != null || host.menuEntry != null || host.dialogEntry != null
            Box(
                Modifier
                    .fillMaxSize()
                    // 仅在浮层/菜单/对话框在场时登记根层 Haze 采样源，避免常规滚动每帧做无用全屏采样。
                    .then(if (overlayActive) Modifier.hazeSource(hazeState) else Modifier)
                    .graphicsLayer {
                        val p = host.progress.value
                        val scale = 1f - PageRecedeAmount * p
                        scaleX = scale
                        scaleY = scale
                        if (p > 0.001f) {
                            val radius = PageCornerRadius.toPx() * p
                            shape = RoundedCornerShape(radius)
                            clip = true
                        } else {
                            clip = false
                        }
                    }
                    // 模态语义：浮层在场时整页对读屏隐身，关闭即恢复（含退场动画期间）。
                    .then(
                        if (visible != null || host.menuEntry != null || host.dialogEntry != null) {
                            Modifier.clearAndSetSemantics {}
                        } else {
                            Modifier
                        },
                    ),
            ) {
                content()
            }

            if (menuScrimAlpha > 0.001f) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Color.Black.copy(
                                // V2：菜单压暗浅 0.20 / 深 0.14。
                                alpha = (if (MaterialTheme.hapi.isDark) 0.14f else 0.20f) * menuScrimAlpha,
                            ),
                        )
                        .pointerInput(menuScrim) {
                            detectTapGestures { menuScrim.dismiss() }
                        },
                )
            }

            host.menuEntry?.let { menu ->
                HapiMenuLayer(host, menu)
            }

            if (visible != null) {
                // V2 §P1.2：浅色遮罩永远重于深色（浅色浮层容易发漂）。
                // 浅 0.32 / 深 0.26，仍按 p² 起手，避免滑入第一帧整页突暗。
                val sheetScrimAlpha = if (MaterialTheme.hapi.glassSurface != null) {
                    if (MaterialTheme.hapi.isDark) 0.26f else 0.32f
                } else {
                    ScrimAlpha
                }
                // 遮罩：画在页面之上、浮层之下；点按关闭，拦截一切触摸。
                Box(
                    Modifier
                        .fillMaxSize()
                        .drawBehind {
                            // 遮罩吃二次曲线（2026-12-13 曹大人：弹窗出现时页面
                            // 明显闪一下）。浮层滑入用强调减速曲线，头一帧进度
                            // 就能跳两成，直接乘 alpha 会让整页一帧内暗两成，
                            // 看着就是闪。二次曲线起手几乎为零，收尾也顺，明暗
                            // 和位移解耦。
                            val p = host.progress.value
                            drawRect(ScrimColor.copy(alpha = sheetScrimAlpha * p * p))
                        }
                        .pointerInput(host) {
                            detectTapGestures { host.requestDismiss() }
                        },
                )
                HapiOverlaySheetLayer(host, visible)
            }

            // 模态框永远在最上层：它可以叠在底部浮层之上（例如浮层里点删除再确认）。
            host.dialogEntry?.let { dialog -> HapiDialogLayer(host, dialog) }
        }
    }
}

/** 供 [HapiModalBottomSheet] 注册浮层内容；没有 Host（预览、组件级测试）时为 null。 */
internal val LocalHapiOverlayHost = staticCompositionLocalOf<HapiOverlayHostState?> { null }

/**
 * 菜单压暗层：画在页面之上、所有 Popup 之下，只负责视觉和拦截空白点击，
 * 不再像 236 那样另开一个全屏 Popup 把菜单项一起盖死。
 */
@Stable
class HapiMenuScrimState {
    var owner: Any? by mutableStateOf(null)
        private set
    private var dismissCallback: (() -> Unit)? = null

    val visible: Boolean get() = owner != null

    fun show(token: Any, dismiss: () -> Unit) {
        owner = token
        dismissCallback = dismiss
    }

    fun hide(token: Any) {
        if (owner === token) {
            owner = null
            dismissCallback = null
        }
    }

    fun dismiss() {
        dismissCallback?.invoke()
    }
}

val LocalHapiMenuScrim = staticCompositionLocalOf<HapiMenuScrimState?> { null }

@Stable
internal class HapiOverlayEntry {
    /** 每次调用点重组都整块替换；Host 读它来决定画什么。 */
    var spec by mutableStateOf<HapiOverlaySpec?>(null)
}

@Immutable
internal data class HapiOverlaySpec(
    val modifier: Modifier,
    val content: @Composable ColumnScope.() -> Unit,
    val onDismissRequest: () -> Unit,
    val dragHandle: (@Composable () -> Unit)?,
    val opaque: Boolean,
    /** S-34：触发控件在窗口坐标里的矩形；null = 仍从底部滑入。 */
    val originBounds: Rect?,
    val lifecycleOwner: LifecycleOwner,
    val viewModelStoreOwner: ViewModelStoreOwner?,
    val saveableStateRegistry: SaveableStateRegistry?,
    val transitionSettled: Boolean,
)

/** 窗口内菜单（2026-12-07）：和浮层同一窗口，动画与磨砂都不再受 Popup 拖累。 */
@Stable
internal class HapiMenuEntry {
    var spec by mutableStateOf<HapiMenuSpec?>(null)
    val progress = Animatable(0f)
    internal var job: Job? = null
}

@Immutable
internal data class HapiMenuSpec(
    /** 触发控件在窗口坐标里的矩形。 */
    val anchor: Rect,
    val anchorAtEnd: Boolean,
    val onDismiss: () -> Unit,
    val content: @Composable ColumnScope.() -> Unit,
    val lifecycleOwner: LifecycleOwner,
    val viewModelStoreOwner: ViewModelStoreOwner?,
    val saveableStateRegistry: SaveableStateRegistry?,
    val transitionSettled: Boolean,
)

/** 窗口内模态框（V2 §P1.3）：和页面同一个窗口，玻璃能采到真的背景。 */
@Stable
internal class HapiDialogEntry {
    var spec by mutableStateOf<HapiDialogSpec?>(null)
    val progress = Animatable(0f)
    internal var job: Job? = null
}

@Immutable
internal data class HapiDialogSpec(
    val onDismissRequest: () -> Unit,
    val content: @Composable ColumnScope.() -> Unit,
    val lifecycleOwner: LifecycleOwner,
    val viewModelStoreOwner: ViewModelStoreOwner?,
    val saveableStateRegistry: SaveableStateRegistry?,
    val transitionSettled: Boolean,
)

/**
 * Host 的浮层栈。一次只展示最上面一个（本 App 不会同时开两张 sheet）；
 * 关闭时先把最后一个快照留在 [exiting] 上播完退场，再释放。
 */
@Stable
internal class HapiOverlayHostState {
    internal val entries = mutableStateListOf<HapiOverlayEntry>()
    internal var exiting by mutableStateOf<HapiOverlayEntry?>(null)
    internal var hostSize by mutableStateOf(IntSize.Zero)
    internal var hostOrigin by mutableStateOf(Offset.Zero)
    internal var scope: CoroutineScope? = null
    internal val progress = Animatable(0f)
    private var job: Job? = null

    /** 当前窗口内菜单；同一时刻只开一个。 */
    internal var menuEntry by mutableStateOf<HapiMenuEntry?>(null)
        private set

    internal fun newMenuEntry(): HapiMenuEntry = HapiMenuEntry()

    internal fun showMenu(entry: HapiMenuEntry) {
        if (menuEntry === entry && entry.job?.isActive == true) return
        menuEntry?.job?.cancel()
        menuEntry = entry
        entry.job?.cancel()
        val scope = scope ?: return
        entry.job = scope.launch {
            entry.progress.snapTo(0f)
            if (!ValueAnimator.areAnimatorsEnabled()) {
                entry.progress.snapTo(1f)
                return@launch
            }
            entry.progress.animateTo(1f, Motion.Springs.snappy<Float>())
        }
    }

    internal fun hideMenu(entry: HapiMenuEntry) {
        if (menuEntry !== entry) return
        entry.job?.cancel()
        val scope = scope ?: return
        entry.job = scope.launch {
            if (ValueAnimator.areAnimatorsEnabled()) {
                entry.progress.animateTo(0f, Motion.effects<Float>(Motion.Quick))
            }
            if (menuEntry === entry) menuEntry = null
        }
    }

    internal fun removeMenu(entry: HapiMenuEntry) {
        if (menuEntry !== entry) return
        entry.job?.cancel()
        menuEntry = null
    }

    /** 当前窗口内模态框（V2 §P1.3）；同一时刻只开一个。 */
    internal var dialogEntry by mutableStateOf<HapiDialogEntry?>(null)
        private set

    internal fun newDialogEntry(): HapiDialogEntry = HapiDialogEntry()

    internal fun showDialog(entry: HapiDialogEntry) {
        if (dialogEntry === entry && entry.job?.isActive == true) return
        dialogEntry?.job?.cancel()
        dialogEntry = entry
        entry.job?.cancel()
        val scope = scope ?: return
        entry.job = scope.launch {
            entry.progress.snapTo(0f)
            if (!ValueAnimator.areAnimatorsEnabled()) {
                entry.progress.snapTo(1f)
                return@launch
            }
            // V2：模态框入场走 SpringSnappy，和菜单同一档手感。
            entry.progress.animateTo(1f, Motion.Springs.snappy<Float>())
        }
    }

    internal fun hideDialog(entry: HapiDialogEntry) {
        if (dialogEntry !== entry) return
        entry.job?.cancel()
        val scope = scope ?: return
        entry.job = scope.launch {
            if (ValueAnimator.areAnimatorsEnabled()) {
                entry.progress.animateTo(0f, Motion.effects<Float>(Motion.Quick))
            }
            if (dialogEntry === entry) dialogEntry = null
        }
    }

    internal fun removeDialog(entry: HapiDialogEntry) {
        if (dialogEntry !== entry) return
        entry.job?.cancel()
        val scope = scope
        // 调用点把对话框从组合里摘掉时，先播 150ms 退场再释放条目；
        // 期间 spec 还留着最后一帧内容，不会闪成空白。
        if (scope == null || !ValueAnimator.areAnimatorsEnabled() || entry.progress.value <= 0.01f) {
            dialogEntry = null
            return
        }
        entry.job = scope.launch {
            entry.progress.animateTo(0f, Motion.effects<Float>(Motion.Quick))
            if (dialogEntry === entry) dialogEntry = null
        }
    }

    internal val visibleEntry: HapiOverlayEntry?
        get() = entries.lastOrNull() ?: exiting

    internal fun newEntry(): HapiOverlayEntry = HapiOverlayEntry()

    internal fun attach(entry: HapiOverlayEntry) {
        if (entries.contains(entry)) return
        entries.add(entry)
        // 新浮层顶替正在退场的旧浮层：旧快照直接丢弃，避免退场结束后
        // visibleEntry 又回落到它身上。
        exiting = null
        job?.cancel()
        val scope = scope ?: return
        job = scope.launch {
            if (!ValueAnimator.areAnimatorsEnabled()) {
                progress.snapTo(1f)
                return@launch
            }
            progress.animateTo(1f, Motion.Springs.gentle<Float>())
        }
    }

    internal fun detach(entry: HapiOverlayEntry) {
        val wasVisible = visibleEntry === entry
        entries.remove(entry)
        if (!wasVisible) return
        // 还有下一张浮层：直接顶替，不播退场。
        if (entries.isNotEmpty()) return
        if (exiting === entry && job?.isActive == true) return
        startExit(entry, progress.value)
    }

    /** 点遮罩 / 返回键 / 调用点主动关闭：只请求，是否真的关由调用点决定。 */
    internal fun requestDismiss(entry: HapiOverlayEntry? = visibleEntry) {
        entry?.spec?.onDismissRequest?.invoke()
    }

    /** 拖拽到阈值：从当前拖拽位置无缝接进退场动画。 */
    internal fun dismissByDrag(entry: HapiOverlayEntry, fromProgress: Float) {
        entry.spec?.onDismissRequest?.invoke()
        startExit(entry, fromProgress)
    }

    private fun startExit(entry: HapiOverlayEntry, from: Float) {
        exiting = entry
        job?.cancel()
        val scope = scope ?: return
        job = scope.launch {
            val animate = ValueAnimator.areAnimatorsEnabled()
            progress.snapTo(from.coerceIn(0f, 1f))
            while (true) {
                if (animate) {
                    progress.animateTo(0f, Motion.Springs.gentle<Float>())
                } else {
                    progress.snapTo(0f)
                }
                // 新的浮层可能在本轮动画结束的同一帧插进来并取消本 Job：
                // 状态写入前再确认一次，避免把 exiting 又写回旧快照。
                ensureActive()
                if (!entries.contains(entry)) break
                // 调用点拒绝了关闭（例如脏表单）：回弹到展开态，等下一次关闭请求。
                exiting = null
                if (animate) {
                    progress.animateTo(1f, Motion.Springs.gentle<Float>())
                } else {
                    progress.snapTo(1f)
                }
                ensureActive()
                if (!entries.contains(entry)) {
                    // 回弹途中调用点又关了：接着播下一轮退场。
                    exiting = entry
                    continue
                }
                return@launch
            }
            if (exiting === entry) exiting = null
        }
    }
}

/**
 * 窗口内菜单：和浮层同一个 composition，入场只走一条 `progress`，
 * 磨砂由 Haze 采样整页，页面其余部分保持清晰。
 */
@Composable
private fun HapiMenuLayer(host: HapiOverlayHostState, entry: HapiMenuEntry) {
    val spec = entry.spec ?: return
    val density = LocalDensity.current
    val shape = RoundedCornerShape(MaterialTheme.radii.card)
    val focusRequester = remember(entry) { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val insetTopPx = WindowInsets.statusBars.getTop(density)
    val insetBottomPx = WindowInsets.navigationBars.getBottom(density)

    BackHandler { spec.onDismiss() }
    LaunchedEffect(entry) {
        // 读屏焦点要落在第一项上：先把输入焦点给容器（读屏会跟过来），
        // 再往下挪一格到第一个条目。
        withFrameNanos { }
        withFrameNanos { }
        val focused = runCatching { focusRequester.requestFocus() }.getOrDefault(false)
        if (focused) {
            withFrameNanos { }
            runCatching { focusManager.moveFocus(FocusDirection.Next) }
        }
    }

    val providedLocals = buildList<ProvidedValue<*>> {
        add(LocalLifecycleOwner provides spec.lifecycleOwner)
        add(LocalPageTransitionSettled provides spec.transitionSettled)
        spec.viewModelStoreOwner?.let { add(LocalViewModelStoreOwner provides it) }
        spec.saveableStateRegistry?.let { add(LocalSaveableStateRegistry provides it) }
    }

    CompositionLocalProvider(*providedLocals.toTypedArray()) {
        Layout(
            content = {
                Column(
                    modifier = Modifier
                        .graphicsLayer {
                            val p = entry.progress.value
                            alpha = p
                            // V2 统一：菜单进场 0.92→1，退场落到 0.94。
                            val start = if (entry.progress.targetValue >= 1f) 0.92f else 0.94f
                            scaleX = start + (1f - start) * p
                            scaleY = start + (1f - start) * p
                            transformOrigin = TransformOrigin(if (spec.anchorAtEnd) 1f else 0f, 0f)
                        }
                        .shadow(12.dp, shape, clip = false)
                        .hapiMenuGlassSurface(reveal = entry.progress.value)
                        .focusRequester(focusRequester)
                        .verticalScroll(rememberScrollState())
                        .focusable()
                        .padding(vertical = 8.dp),
                ) {
                    spec.content(this)
                }
            },
            modifier = Modifier.fillMaxSize(),
        ) { measurables, constraints ->
            val margin = with(density) { 8.dp.roundToPx() }
            val minWidth = with(density) { 112.dp.roundToPx() }
            // 菜单不进状态栏/导航栏：Host 是 edge-to-edge，全屏坐标要自己让。
            val topLimit = (insetTopPx + margin).toFloat()
            val bottomLimit = (constraints.maxHeight - insetBottomPx - margin).toFloat()
            // 和 M3 菜单同一档宽度（280dp）；Measurable 只能量一次，量完直接用。
            val maxWidth = with(density) { 280.dp.roundToPx() }
            val maxHeight = (bottomLimit - topLimit).toInt().coerceAtLeast(0)
            val width = (constraints.maxWidth - margin * 2)
                .coerceAtMost(maxWidth)
                .coerceAtLeast(minWidth.coerceAtMost(constraints.maxWidth))
            val measurable = measurables.first()
            val placeable = measurable.measure(
                Constraints(
                    minWidth = minWidth.coerceAtMost(width),
                    maxWidth = width,
                    minHeight = 0,
                    maxHeight = maxHeight,
                ),
            )
            val height = placeable.height

            val anchorLeft = spec.anchor.left - host.hostOrigin.x
            val anchorTop = spec.anchor.top - host.hostOrigin.y
            var x = if (spec.anchorAtEnd) {
                anchorLeft + spec.anchor.width - width
            } else {
                anchorLeft
            }
            var y = anchorTop + spec.anchor.height + margin
            if (y + height > bottomLimit) {
                y = anchorTop - height - margin
            }
            val minX = margin.toFloat()
            val maxX = (constraints.maxWidth - width - margin).toFloat().coerceAtLeast(minX)
            val minY = topLimit
            val maxY = (bottomLimit - height).coerceAtLeast(minY)
            x = x.coerceIn(minX, maxX)
            y = y.coerceIn(minY, maxY)
            layout(constraints.maxWidth, constraints.maxHeight) {
                placeable.place(x.roundToInt(), y.roundToInt())
            }
        }
    }
}

/**
 * 窗口内模态框（V2 §P1.3，2026-12-14）。
 *
 * 为什么不用 M3 `AlertDialog`：它另开一个 Dialog 窗口，玻璃拿不到页面背景
 * （Haze 采不到别的窗口），只能退化成一块纯色板。这里把内容组合进 Host：
 * 同一个窗口、同一份 Haze 采样、同一套天光沿口，和底部浮层/菜单是一个家族。
 *
 * 入场 0.92→1 + 透明度，SpringSnappy；退场 Quick（150ms）直线淡出——模态框
 * 关闭要干脆，不能拖在页面切换前面。
 *
 * 无障碍：页面在 Host 里被 `clearAndSetSemantics` 隐身，读屏只剩这一层；
 * 打开后两帧把焦点落到卡片上再前进一格，和菜单一致。
 */
@Composable
private fun HapiDialogLayer(host: HapiOverlayHostState, entry: HapiDialogEntry) {
    val spec = entry.spec ?: return
    val shape = RoundedCornerShape(MaterialTheme.radii.card)
    val focusRequester = remember(entry) { FocusRequester() }
    val focusManager = LocalFocusManager.current

    BackHandler { spec.onDismissRequest() }
    LaunchedEffect(entry) {
        withFrameNanos { }
        withFrameNanos { }
        val focused = runCatching { focusRequester.requestFocus() }.getOrDefault(false)
        if (focused) {
            withFrameNanos { }
            runCatching { focusManager.moveFocus(FocusDirection.Next) }
        }
    }

    val providedLocals = buildList<ProvidedValue<*>> {
        add(LocalLifecycleOwner provides spec.lifecycleOwner)
        add(LocalPageTransitionSettled provides spec.transitionSettled)
        spec.viewModelStoreOwner?.let { add(LocalViewModelStoreOwner provides it) }
        spec.saveableStateRegistry?.let { add(LocalSaveableStateRegistry provides it) }
    }

    CompositionLocalProvider(*providedLocals.toTypedArray()) {
        Box(
            modifier = Modifier.fillMaxSize().imePadding(),
            contentAlignment = Alignment.Center,
        ) {
            val p = entry.progress.value
            Box(
                Modifier
                    .fillMaxSize()
                    // V2 §P1.2：浅色遮罩重于深色，和浮层同一档。
                    .background(
                        Color.Black.copy(
                            alpha = (if (MaterialTheme.hapi.isDark) 0.26f else 0.32f) * p,
                        ),
                    )
                    .pointerInput(entry) {
                        detectTapGestures { spec.onDismissRequest() }
                    },
            )
            Column(
                modifier = Modifier
                    .padding(horizontal = 28.dp, vertical = 24.dp)
                    .widthIn(max = 460.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = p
                        val start = if (entry.progress.targetValue >= 1f) 0.92f else 0.94f
                        scaleX = start + (1f - start) * p
                        scaleY = start + (1f - start) * p
                        transformOrigin = TransformOrigin(0.5f, 0.5f)
                    }
                    .shadow(24.dp, shape, clip = false)
                    .hapiMenuGlassSurface(reveal = entry.progress.value)
                    .focusRequester(focusRequester)
                    .focusable()
                    .padding(24.dp),
            ) {
                spec.content(this)
            }
        }
    }
}

/**
 * 浮层的实际绘制：滑动/形变、拖拽、返回键、IME 与安全区。
 *
 * 以 `availableSize`（IME 让出键盘后的可视区）为坐标系；`originBounds` 是窗口
 * 坐标，先减去 Host 在窗口里的原点再换算。页面同时按 0.96 缩进，所以起点矩形
 * 也跟着 [PageRecedeAmount] 修正，浮层和触发控件在动画全程贴合。
 */
@Composable
private fun HapiOverlaySheetLayer(host: HapiOverlayHostState, entry: HapiOverlayEntry) {
    val spec = entry.spec ?: return
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var availableSize by remember(entry) { mutableStateOf(IntSize.Zero) }
    var sheetSize by remember(entry) { mutableStateOf(IntSize.Zero) }
    var dragOffset by remember(entry) { mutableFloatStateOf(0f) }
    val focusRequester = remember(entry) { FocusRequester() }
    val sheetHeightPx = sheetSize.height.toFloat()
    val dismissDistancePx = max(sheetHeightPx * 0.30f, with(density) { 96.dp.toPx() })
    // V2 §P2.4：拖过关闭阈值时给一次触感反馈（只响一次，回弹后再拖会再响）。
    val haptics = LocalHapticFeedback.current
    var dismissArmed by remember(entry) { mutableStateOf(false) }
    fun updateDrag(next: Float) {
        dragOffset = next
        val armed = sheetHeightPx > 0f && next > dismissDistancePx
        if (armed && !dismissArmed) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        dismissArmed = armed
    }

    // V2 P0：松手未过阈值时带回弹速度走弹簧，不再用反向加速的 tween 撞墙。
    suspend fun settleBack(velocity: Float = 0f) {
        if (!ValueAnimator.areAnimatorsEnabled()) {
            dragOffset = 0f
            return
        }
        animate(
            initialValue = dragOffset,
            targetValue = 0f,
            initialVelocity = velocity,
            animationSpec = Motion.Springs.settle<Float>(),
        ) { value, _ -> dragOffset = value }
    }

    fun settle(velocity: Float) {
        val dismiss = velocity > DragDismissVelocity ||
            (sheetHeightPx > 0f && dragOffset > dismissDistancePx)
        if (!dismiss) {
            scope.launch { settleBack(velocity) }
            return
        }
        val from = if (sheetHeightPx > 0f) {
            (1f - dragOffset / sheetHeightPx).coerceIn(0f, 1f)
        } else {
            host.progress.value
        }
        dragOffset = 0f
        host.dismissByDrag(entry, from)
    }

    BackHandler { host.requestDismiss(entry) }

    // 滚动内容到顶后继续下拉 → 交给浮层（与 Material3 同一条链路）。
    // 子级 scrollable 自己消费滚动；只有消费剩下的下拉量才驱动 dragOffset，
    // 不会和下面的 draggable 重复计数。
    val nestedScroll = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            // 被拖下来的浮层先收回，再把剩余上滑交给内容。
            if (source != NestedScrollSource.UserInput || available.y >= 0f || dragOffset <= 0f) {
                return Offset.Zero
            }
            val next = (dragOffset + available.y).coerceAtLeast(0f)
            val used = next - dragOffset
            updateDrag(next)
            return Offset(0f, used)
        }

        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource,
        ): Offset {
            if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
            val limit = sheetSize.height.toFloat()
            if (limit <= 0f) return Offset.Zero
            val next = (dragOffset + available.y).coerceIn(0f, limit)
            val used = next - dragOffset
            updateDrag(next)
            return Offset(0f, used)
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            if (available.y > DragDismissVelocity || dragOffset > dismissDistancePx) {
                settle(available.y)
            } else if (dragOffset > 0f) {
                settleBack()
            }
            return Velocity.Zero
        }
    }
    // TalkBack 的焦点由「背景整页 clearAndSetSemantics」保证；这里把输入焦点也
    // 从页面（比如聊天输入框）收过来，否则键盘会留在浮层背后。
    LaunchedEffect(entry) {
        runCatching { focusRequester.requestFocus() }
    }

    val providedLocals = buildList<ProvidedValue<*>> {
        add(LocalLifecycleOwner provides spec.lifecycleOwner)
        add(LocalPageTransitionSettled provides spec.transitionSettled)
        spec.viewModelStoreOwner?.let { add(LocalViewModelStoreOwner provides it) }
        spec.saveableStateRegistry?.let { add(LocalSaveableStateRegistry provides it) }
    }

    Box(
        Modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        Box(Modifier.fillMaxSize().onSizeChanged { availableSize = it }) {
            CompositionLocalProvider(*providedLocals.toTypedArray()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .then(spec.modifier)
                        .onSizeChanged { sheetSize = it }
                        .graphicsLayer {
                            val p = host.progress.value
                            val sw = sheetSize.width.toFloat()
                            val sh = sheetSize.height.toFloat()
                            if (sw > 0f && sh > 0f) {
                                // 圆角：起始 20dp 四角（贴着行卡片的观感），结束上 28 下 0。
                                val top = (20f + 8f * p).dp.toPx()
                                val bottom = (20f * (1f - p)).dp.toPx()
                                shape = RoundedCornerShape(
                                    topStart = top,
                                    topEnd = top,
                                    bottomStart = bottom,
                                    bottomEnd = bottom,
                                )
                                clip = true

                                val origin = spec.originBounds
                                if (origin != null && availableSize.width > 0) {
                                    // 页面缩放和浮层形变同一条进度，起点矩形跟着缩小。
                                    val pageScale = 1f - PageRecedeAmount * p
                                    val cx = host.hostSize.width / 2f
                                    val cy = host.hostSize.height / 2f
                                    val ox = cx + (origin.left - host.hostOrigin.x - cx) * pageScale
                                    val oy = cy + (origin.top - host.hostOrigin.y - cy) * pageScale
                                    val targetLeft = (availableSize.width - sw) / 2f
                                    val targetTop = availableSize.height - sh
                                    val startScaleX = (origin.width * pageScale) / sw
                                    val startScaleY = (origin.height * pageScale) / sh
                                    transformOrigin = TransformOrigin(0f, 0f)
                                    scaleX = startScaleX + (1f - startScaleX) * p
                                    scaleY = startScaleY + (1f - startScaleY) * p
                                    translationX = (ox - targetLeft) * (1f - p)
                                    translationY = (oy - targetTop) * (1f - p) + dragOffset
                                    // 起手是行本身，内容半程才完全显形，避免字被压扁时闪。
                                    alpha = (p / 0.35f).coerceIn(0f, 1f)
                                } else {
                                    transformOrigin = TransformOrigin(0f, 0f)
                                    scaleX = 1f
                                    scaleY = 1f
                                    translationX = 0f
                                    translationY = (1f - p) * sh + dragOffset
                                    alpha = 1f
                                }
                            } else {
                                // 还没量到尺寸：先别在屏幕底部闪一帧原尺寸浮层。
                                alpha = 0f
                            }
                        },
                ) {
                    if (MaterialTheme.hapi.glassSurface == null) {
                        // 纸张家族没有玻璃：不透明变体铺 surface，普通浮层铺容器色。
                        Box(
                            Modifier
                                .matchParentSize()
                                .background(
                                    if (spec.opaque) {
                                        MaterialTheme.colorScheme.surface
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                ),
                        )
                    } else {
                        // 底板一层、内容一层（2026-12-14）：弹层也接真折射，
                        // 弯折只作用在底板上，浮层里的文字按钮保持平直。
                        HapiGlassBackdrop(
                            shape = RoundedCornerShape(
                                topStart = MaterialTheme.radii.sheet,
                                topEnd = MaterialTheme.radii.sheet,
                            ),
                            lensRadius = MaterialTheme.radii.sheet,
                            lensEdge = 14.dp,
                            hazeState = LocalHapiHazeState.current,
                            blurRadius = 48.dp,
                            // 弹层面积大、正文密：罩色只让一成多，别透到读不清。
                            fillScale = 0.88f,
                            refract = true,
                            // V2 §P2.1：玻璃跟着滑入进度长出来。
                            reveal = host.progress.value,
                        )
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            // 安全区：玻璃铺到屏幕底，内容让开手势条；水平方向兼顾挖孔。
                            .windowInsetsPadding(
                                WindowInsets.navigationBars.only(
                                    WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal,
                                ),
                            )
                            .nestedScroll(nestedScroll)
                            .draggable(
                                state = rememberDraggableState { delta ->
                                    // 直接读状态：rememberDraggableState 可能持有首帧的
                                    // lambda，闭包里用最新测得的浮层高度。
                                    val limit = sheetSize.height.toFloat()
                                    dragOffset = (dragOffset + delta)
                                        .coerceIn(0f, if (limit > 0f) limit else Float.MAX_VALUE)
                                },
                                orientation = Orientation.Vertical,
                                onDragStopped = { velocity -> settle(velocity) },
                            )
                            .focusRequester(focusRequester)
                            .focusable(),
                    ) {
                    // 两张浮层在同一帧交接时，按 entry 分组，避免上一张的
                    // remember（滚动位置、文本状态）串到下一张。
                    key(entry) {
                        spec.dragHandle?.let { handle ->
                            // M3 的手柄槽默认横向居中；这里保持同样的视觉高度（约 14dp），
                            // 48dp 触控由整张浮层的拖拽兜底。
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 14.dp)
                                    .padding(top = 8.dp, bottom = 2.dp),
                                contentAlignment = Alignment.Center,
                            ) { handle() }
                        }
                        spec.content(this)
                    }
                }
                }
            }
        }
    }
}

/**
 * 调用点保留的「先收起再 dismiss」写法（[SessionFilterSheet]、日程表单）。
 *
 * M3 的 [androidx.compose.material3.SheetState] 依赖锚点，Host 方案里没有锚点；
 * 真正的退场动画统一由 Host 在浮层注销时播放，所以这里只需要可编译的同形 API。
 */
@Stable
class HapiSheetState internal constructor(
    /** 仅为调用点源码兼容保留；Host 不提供半展开档位。 */
    val skipPartiallyExpanded: Boolean,
) {
    /** 兼容旧写法；退场动画由 Host 播放，本方法立即返回。 */
    suspend fun hide() = Unit
}

@Composable
fun rememberHapiSheetState(skipPartiallyExpanded: Boolean = true): HapiSheetState =
    remember(skipPartiallyExpanded) { HapiSheetState(skipPartiallyExpanded) }

// ---- 常量：页面缩进与遮罩（DESIGN.md §4.4 弹层 340 进 / 240 出） ----

/** 浮层打开时页面缩到 0.96。 */
private const val PageRecedeAmount = 0.04f

/** 页面四角圆角上限：18dp（16–20dp 区间的中值）。 */
private val PageCornerRadius = 18.dp

private const val ScrimAlpha = 0.42f

private val ScrimColor = Color.Black

/** 下拉关闭的速度阈值（px/s）。 */
private const val DragDismissVelocity = 1_400f
