package app.hapi.companion.feature.shared

import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.platform.LocalContext

/**
 * 主要二级页切换后把读屏焦点落到标题（A-07）。
 *
 * 只在真正的读屏（TalkBack）开启时请求焦点。SoundBack 这类音效服务也会
 * 打开触摸探索，但系统会在标题外画一圈亮绿色焦点框；用户不用焦点导航，
 * 视觉上就是标题被绿框套住。因此按服务包名判断，不按 isEnabled /
 * isTouchExplorationEnabled 判断。
 */
@Composable
fun rememberPageTitleFocus(pageKey: Any? = Unit): FocusRequester {
    val context = LocalContext.current
    val talkbackEnabled = remember(context) {
        val manager = context.getSystemService(AccessibilityManager::class.java) ?: return@remember false
        manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { info ->
                info.resolveInfo.serviceInfo.packageName.contains("talkback", ignoreCase = true)
            }
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(pageKey, talkbackEnabled) {
        if (!talkbackEnabled) return@LaunchedEffect
        // 等一帧确保焦点节点已经挂到窗口，避免 MIUI 首帧 requestFocus 失败。
        withFrameNanos { }
        runCatching { focus.requestFocus() }
    }
    return focus
}

fun Modifier.pageTitleFocus(focus: FocusRequester): Modifier =
    focusRequester(focus).focusable()
