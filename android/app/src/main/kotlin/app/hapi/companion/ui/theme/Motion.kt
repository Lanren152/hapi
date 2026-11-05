package app.hapi.companion.ui.theme

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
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
 * ## 两条曲线，一条基准
 *
 * - 进场用 [Enter]（LinearOutSlowIn）：快起步、慢到位，像东西被放下。
 * - 退场用 [Exit]（FastOutLinearIn）：慢起步、快离开，像东西被抽走。
 * - 颜色、透明度这类无方向的过渡用 [Easing]（M3 standard）。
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

    /** 默认：无方向过渡。 */
    fun <T> spec(durationMillis: Int = Short): FiniteAnimationSpec<T> =
        tween(durationMillis = durationMillis, easing = Easing)

    /** 进场。 */
    fun <T> enter(durationMillis: Int = Standard): FiniteAnimationSpec<T> =
        tween(durationMillis = durationMillis, easing = Enter)

    /** 退场。 */
    fun <T> exit(durationMillis: Int = Quick): FiniteAnimationSpec<T> =
        tween(durationMillis = durationMillis, easing = Exit)
}
