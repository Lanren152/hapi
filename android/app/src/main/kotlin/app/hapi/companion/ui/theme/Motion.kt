package app.hapi.companion.ui.theme

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/**
 * 全 app 唯一的动效 token（2026-11-04 重排）。
 *
 * ## 层级
 *
 * | 层 | 时长 | 用在哪 |
 * |---|---|---|
 * | [Micro] 90 | 按下、勾选 | 反馈要快到「感觉不到在等」 |
 * | [Quick] 160 | 图标切换、颜色过渡、淡入淡出 | 状态变化 |
 * | [Short] 200 | 小范围展开、列表项进出 | |
 * | [Standard] 240 | 常规页面的进出场 | |
 * | [Collapse] 280 | 大块折叠展开（工具组、思考块） | 内容有界，慢一拍才跟得上 |
 * | [Page] 300 | 页面推入 / 返回 | 有方向感的位移 |
 * | [SheetIn] 340 / [SheetOut] 240 | 底部弹层 | 进慢出快 |
 * | [Breath] 2400 | 状态点呼吸 | 环境级，不打扰 |
 *
 * ## 两域曲线
 *
 * - 位置/尺寸用 [SpatialEnter] / [SpatialExit]：移动和缩放有方向，曲线更重。
 * - 颜色/透明度/阴影用 [Effects]（M3 standard）：没有方向，不需要位移的惯性。
 * - 旧 [Enter] / [Exit] / [Easing] 保留给尚未迁移的调用方。
 *
 * 只用这三条，别在业务里另写 `CubicBezierEasing`。
 *
 * **性能红线**：只动透明度/位移/缩放（GPU 合成，不重排）；不做宽度动画；
 * 唯一允许的高度动画是折叠区（内容有界、用 AnimatedVisibility 官方做法）。
 * 转录区（超高行列表）不做位移动画、不做整行高度动画。
 *
 * **无障碍自动联动**：Compose 的动画时长跟随系统的「动画时长缩放」
 * （开发者模式 / 省电模式置 0 时全部瞬变完成），这里不需要自己做开关。
 */
object Motion {
    const val Micro = 90
    const val Quick = 160
    const val Short = 200
    const val Standard = 240
    const val Collapse = 280
    const val Medium = 280
    const val Page = 300
    const val SheetIn = 340
    const val SheetOut = 240
    const val Breath = 2400

    /** 无方向的过渡（颜色、透明度）。 */
    val Easing = FastOutSlowInEasing

    /** 进场：快起步、慢到位。 */
    val Enter = LinearOutSlowInEasing

    /** 退场：慢起步、快离开。 */
    val Exit = FastOutLinearInEasing

    /** 位置/尺寸进场：更重的减速，落到目标时没有硬停。 */
    val SpatialEnter = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    /** 位置/尺寸退场：先慢后快，像被抽走。 */
    val SpatialExit = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    /** 颜色/透明度统一用 M3 standard。 */
    val Effects = FastOutSlowInEasing

    /** 默认：无方向过渡。 */
    fun <T> spec(durationMillis: Int = Short): FiniteAnimationSpec<T> =
        tween(durationMillis = durationMillis, easing = Easing)

    /** 进场。 */
    fun <T> enter(durationMillis: Int = Standard): FiniteAnimationSpec<T> =
        tween(durationMillis = durationMillis, easing = Enter)

    /** 退场。 */
    fun <T> exit(durationMillis: Int = Quick): FiniteAnimationSpec<T> =
        tween(durationMillis = durationMillis, easing = Exit)

    /** 位置/尺寸进场。 */
    fun <T> spatialIn(durationMillis: Int = Standard): FiniteAnimationSpec<T> =
        tween(durationMillis = durationMillis, easing = SpatialEnter)

    /** 位置/尺寸退场。 */
    fun <T> spatialOut(durationMillis: Int = Quick): FiniteAnimationSpec<T> =
        tween(durationMillis = durationMillis, easing = SpatialExit)

    /** 颜色、透明度、阴影浓度。 */
    fun <T> effects(durationMillis: Int = Quick): FiniteAnimationSpec<T> =
        tween(durationMillis = durationMillis, easing = Effects)

    // ---- 弹簧（2026-11-29 收口）：业务不再自写 dampingRatio / stiffness ----

    object Springs {
        /** 按压回弹：轻微过冲，松手就回到 1。 */
        val Press = spring<Float>(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        )

        /** 里程表数字滚动：小步长、快稳定。 */
        val Odometer = spring<Float>(
            dampingRatio = 0.66f,
            stiffness = Spring.StiffnessMediumLow,
        )

        /** 手势松手吸附：不回头拨，只做惯性减速。 */
        val Settle = spring<Float>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        )
    }

    // ---- 组件级时长（2026-11-29 收口）：原先散落在各 feature 的本地常量 ----

    /** 数字里程表一次进位。 */
    const val CountUp = 360

    /** 数字进位的弹起 / 回落。 */
    const val CountPopRise = 110
    const val CountPopFall = 150

    /** 完成流光的升起 / 退去。 */
    const val ShimmerRise = 350
    const val ShimmerFall = 350

    /** 不确定进度条：慢速爬升 / 收尾 / 淡出。 */
    const val LoadingSlow = 1200
    const val LoadingFinish = 120
    const val LoadingFade = 180

    /** 列表行退场：留出系统动画时长放大（最多约 2x）的余量。 */
    const val RowExit = 700

    /** 长按删除的进度与完成态。 */
    const val HoldToDelete = 900
    const val DeleteComplete = 320

    // ---- 统一配方 ----

    /** 展开横幅：高度先撑、文字后到。 */
    val bannerEnter: EnterTransition
        get() = expandVertically(enter(Short)) + fadeIn(enter(Quick))

    /** 收起横幅：文字先走、高度后塌。 */
    val bannerExit: ExitTransition
        get() = shrinkVertically(exit(Quick)) + fadeOut(exit(Micro))
}
