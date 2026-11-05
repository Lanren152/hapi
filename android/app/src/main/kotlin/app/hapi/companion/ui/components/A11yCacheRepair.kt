package app.hapi.companion.ui.components

import android.util.Log
import android.view.View
import android.view.ViewParent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalView
import app.hapi.companion.BuildConfig
import kotlinx.coroutines.delay

/**
 * 修复读屏（TalkBack）的节点缓存。
 *
 * 现象：窗口刚打开时「触摸探索」（一根手指按住滑动去找元素）没反应，
 * 而顺序滑动导航正常；必须先上/下滑一段新内容，触摸探索才恢复。
 *
 * 根因（模拟器实测，logcat 计数）：窗口首次把内容画出来时，Compose 会为**每一个**
 * 发生变化的语义节点各发一条 `TYPE_WINDOW_CONTENT_CHANGED`。首屏「占位图 →
 * 整屏会话内容」是一次大换血，于是短时间内涌出上百条，并且其中不少事件所指向的
 * 语义节点在读屏真正处理时已经不存在了。TalkBack 日志：
 * `EventTypeWindowContentChangedFeedbackRule: windowContentChanged: error, node is null`
 *
 *   同一个会话首次打开：1.2 秒内 262 条（另计首尾共 300+）
 *   同一会话再次打开：0 条
 *   静置后再测：0 条
 *   对照（系统设置 App）：同样时长 1 条
 *
 * 触摸探索是按**坐标**在框架层的节点缓存里找节点，缓存被这批坏事件冲垮后就什么都
 * 摸不到；顺序导航只按树的先后走、不依赖坐标，所以照常可用。滑动会触发
 * `TYPE_VIEW_SCROLLED`，框架借这个事件把整窗缓存清掉重取 —— 这就是「滚一下就好」。
 * 本修复做的正是同一件事：主动发一条「整棵子树已变化」
 * （`CONTENT_CHANGE_TYPE_SUBTREE`）通知，来源节点用本窗口的根视图（保证可解析）。
 * 已实测这条事件**自身不会**再产生 "node is null"（会话列表页静置 10 秒仅 2 条背景
 * 噪声，对比风暴期 262 条）。
 *
 * 为什么要「阶梯式补发」：坏事件不是立刻结束的，实测最后一次内容变化之后还要
 * 再渲染约 0.6 秒才爆发、约 1.2 秒才排干净。只补一次很容易正好撞在风暴开头
 * （原来固定 +600ms 就是这样，补发完风暴才来）。所以在稳定后按 0.7s / 1.8s /
 * 3.5s / 6s 各补一次，至少保证有一次落在风暴之后。清缓存本身很轻（只是让框架丢弃
 * 缓存，真正重取发生在下一次触摸时），多点几次无副作用。
 *
 * @param key 内容版本。变化即视为「内容动过」，会重启补发阶梯。
 *            弹窗/面板这类一打开内容就齐的窗口传 `Unit` 即可。
 *
 * 阶梯只跟**数据版本**走。滚动浏览不改变任何版本号，但新上屏的长消息会在合成
 * 之后继续做异步排版（代码高亮落地、图片解码），同样制造坏事件风暴——那条路径
 * 由 `ChatTranscript` 的**布局稳定触发**兜底（见 [notifyA11ySubtreeChanged]）。
 */
@Composable
fun A11yCacheRepair(key: Any? = Unit) {
    val view = LocalView.current
    LaunchedEffect(view, key) {
        if (key == null) return@LaunchedEffect
        // 逐级等待后各补一次，累计到 700ms / 1.8s / 3.5s / 6s。
        var step = 0
        for (waitMillis in RepairLadderMillis) {
            delay(waitMillis)
            notifyA11ySubtreeChanged(view, "ladder step=$step")
            step++
        }
    }
}

/** 相邻两次补发之间的间隔（毫秒），累计覆盖到风暴排空之后。 */
private val RepairLadderMillis = longArrayOf(700L, 1100L, 1700L, 2500L)

private const val Tag = "A11yCacheRepair"

/**
 * 发出「整棵子树已变化」，来源节点是本窗口的根视图（保证可解析）。
 *
 * 公开给 [A11yCacheRepair] 阶梯之外的调用方：[ChatTranscript] 在转录区布局稳定
 * 后也会调一次。滚动浏览时新合成的长消息会在上屏之后继续异步排版（代码高亮、
 * 图片解码），这批坏事件同样冲垮读屏缓存，而滚动不改变任何数据版本号、阶梯不会
 * 重启（2026-10-08 模拟器实测：滚动期间 176 条 `node is null`，阶梯 0 次触发）。
 *
 * 没有读屏在听时直接返回（无障碍关闭时发事件会让 ViewRootImpl 抛异常），
 * 因此调用方可以随意调用，不必自己判断。
 */
internal fun notifyA11ySubtreeChanged(view: View, reason: String) {
    if (!view.isAttachedToWindow || !view.isShown) return
    // 没有读屏在听时绝不能发：ViewRootImpl 会直接抛
    //   IllegalStateException: "Accessibility off. Did you forget to check that?"
    // 把整个 App 干崩（实测：关掉读屏后 0.7 秒即崩）。而且读屏都没开，
    // 也就不存在需要修复的缓存，发了毫无意义。
    val manager = view.context.getSystemService(AccessibilityManager::class.java)
    if (manager == null || !manager.isEnabled) return
    val parent: ViewParent = view.parent ?: return
    val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED).apply {
        // 关键：SUBTREE 让框架清掉来源节点下的整棵缓存子树（等价于滚动触发的效果）。
        // 不设这个类型，只会尝试更新单个节点，缓存里的旧坐标清不掉。
        contentChangeTypes = AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE
        className = "android.view.ViewGroup"
        packageName = view.context.packageName
        isEnabled = true
    }
    if (BuildConfig.DEBUG) Log.d(Tag, "notify subtree changed ($reason)")
    // 经由父节点发送：框架会把来源节点填成 view。
    // 直接用 sendAccessibilityEventUnchecked 会缺来源，反而又制造一条
    // "node is null" 的错误事件。
    // 再兜一层 try：读屏可能恰好在这几毫秒里被用户关掉（isShown 检查拦不住
    // 「已发射但管理器刚关」的窗口期），修复手段绝不允许反过来弄崩 App。
    try {
        parent.requestSendAccessibilityEvent(view, event)
    } catch (e: IllegalStateException) {
        if (BuildConfig.DEBUG) Log.d(Tag, "accessibility turned off mid-flight, skip")
    }
}
