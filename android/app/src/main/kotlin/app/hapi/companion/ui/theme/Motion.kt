package app.hapi.companion.ui.theme

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/**
 * 全 app 唯一的动效 token（2026-12-14 V2 重写）。
 *
 * ## 两套语言
 *
 * - **空间与形变**用弹簧：`Springs.snappy()` / `smooth()` / `gentle()` / `odometer()`。
 *   旧曲线 `Enter` / `Exit` / `SpatialEnter` / `SpatialExit` 与 `MediumBouncy` 已废除，
 *   业务代码不得再引用。
 * - **光学与时长**（颜色、透明度、模糊、沿口）用 [Effects] 配固定毫秒。
 *
 * ## 弹簧档位（V2 §1.1）
 *
 * | 令牌 | 阻尼 / 刚度 | 体感 | 用在哪 |
 * |---|---|---|---|
 * | snappy | 0.95 / 700 | ~180ms，无过冲 | 按压抬起、勾选、小胶囊伸缩、菜单进场、图标切换 |
 * | smooth | 0.92 / 420 | ~240ms，极微阻尼 | 列表让位、折叠展开、箭头旋转、页签切换、手势回弹 |
 * | gentle | 1.0 / 300 | ~320ms，临界阻尼 | 页面推入/返回、底部浮层、大图查看器 |
 * | odometer | 0.85 / 480 | 轻快 | 数字里程表 |
 *
 * ## 时长（V2 §1.2）
 *
 * Micro 90 / Quick 150 / Short 200 / Standard 240 / RimSweep 280 / Page 300 /
 * SheetIn 340 / SplashFade 400 / HoldToDelete 900 / DotsWave 1200 / Breath 2400。
 *
 * **性能红线**：只动透明度/位移/等比缩放（GPU 合成，不重排）；不做宽度重排动画；
 * 转录区（超高行列表）不做位移动画、不做整行高度动画。
 *
 * **无障碍自动联动**：Compose 的动画时长跟随系统的「动画时长缩放」；手写
 * `Animatable` 的调用点另读 `ValueAnimator.areAnimatorsEnabled()`。
 */
object Motion {
    // ---- 时长 ----
    const val Micro = 90
    const val Quick = 150
    const val Short = 200
    const val Standard = 240

    /** 液态玻璃沿口微扫光。 */
    const val RimSweep = 280
    const val Page = 300
    const val SheetIn = 340
    const val SplashFade = 400
    const val HoldToDelete = 900

    /** 运行中三点的呼吸波周期。 */
    const val DotsWave = 1200
    const val Breath = 2400

    // ---- 组件级时长 ----
    const val CountUp = 360
    const val CountPopRise = 110
    const val CountPopFall = 150
    const val ShimmerRise = 350
    const val ShimmerFall = 350
    const val LoadingSlow = 1200
    const val LoadingFinish = 120
    const val LoadingFade = 180
    const val RowExit = 700
    const val DeleteComplete = 320

    /** 颜色、透明度、模糊、遮罩统一曲线。 */
    val Effects = FastOutSlowInEasing

    /** 页面横推/返回曲线（2026-12-14）：快起长缓停，点下首帧即刻跟出、末段丝滑刹停。 */
    val PageEasing = CubicBezierEasing(0.18f, 0.9f, 0.12f, 1.0f)

    /** 光学过渡：颜色/透明度/阴影。 */
    fun <T> effects(durationMillis: Int = Quick): FiniteAnimationSpec<T> =
        tween(durationMillis = durationMillis, easing = Effects)

    /** 旧名兼容；语义与 [effects] 相同。 */
    fun <T> spec(durationMillis: Int = Short): FiniteAnimationSpec<T> =
        effects(durationMillis)

    /** 空间与形变弹簧（V2 §1.1）。 */
    object Springs {
        fun <T> snappy(): SpringSpec<T> =
            spring(dampingRatio = 0.95f, stiffness = 700f)

        fun <T> smooth(): SpringSpec<T> =
            spring(dampingRatio = 0.92f, stiffness = 420f)

        fun <T> gentle(): SpringSpec<T> =
            spring(dampingRatio = 1.0f, stiffness = 300f)

        fun <T> odometer(): SpringSpec<T> =
            spring(dampingRatio = 0.85f, stiffness = 480f)

        /** 手势松手吸附：把松手速度一起传进去，避免反向加速撞墙。 */
        fun <T> settle(): SpringSpec<T> =
            spring(dampingRatio = 0.92f, stiffness = 420f)
    }

    // ---- 统一配方 ----

    /** 展开横幅：高度先撑、文字后到。 */
    val bannerEnter: EnterTransition
        get() = expandVertically(Springs.smooth()) + fadeIn(effects(Quick))

    /** 收起横幅：文字先走、高度后塌。 */
    val bannerExit: ExitTransition
        get() = shrinkVertically(effects(Quick)) + fadeOut(effects(Micro))
}
