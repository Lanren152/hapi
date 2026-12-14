package app.hapi.companion.di

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import app.hapi.companion.feature.settings.ChatDisplaySettings

/**
 * The process singleton graph, provided at the root of the composition by
 * MainActivity (from [app.hapi.companion.HapiApp]). `staticCompositionLocalOf`
 * because the instance never changes for the life of the process.
 */
val LocalAppGraph = staticCompositionLocalOf<AppGraph> {
    error("LocalAppGraph is not provided — wrap the composition in MainActivity")
}

/**
 * The persisted user-bubble color, read once per composition in MainActivity
 * (the whole tree re-colors on a settings change; `staticCompositionLocalOf`
 * skips needless recomposition passes in between).
 */

/**
 * The full persisted chat-display choice set (bubbles, background, timestamps,
 * text scale, action buttons…). Provided once at the root; chat surfaces read
 * it instead of threading settings down through every block view.
 */
val LocalChatDisplay = staticCompositionLocalOf { ChatDisplaySettings() }

/**
 * Message body-text scale, provided by MainActivity and consumed by the
 * markdown renderer (which owns its own base style, so a plain
 * `ProvideTextStyle` at the call site would be overridden).
 */
val LocalMessageTextScale = staticCompositionLocalOf { 1f }

/**
 * Minimal factory for hand-wired ViewModels:
 * `viewModel(factory = viewModelFactory { PairingViewModel(graph.…) })`.
 * The lambda runs once per store scope; [modelClass] is trusted to match
 * because each call site constructs exactly the type it requests.
 */
fun <VM : ViewModel> viewModelFactory(create: () -> VM): ViewModelProvider.Factory =
    object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
    }

/** 打开「子会话设置」。null = 当前场景没有入口（预览、独立页面）。 */
val LocalOrchestrationSettingsOpener = staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * 应用内打开另一个会话（2026-11-06）。Parent 头和 `/sessions/<uuid>` 链接走它，
 * 不再弹外链确认。null = 当前场景没有导航能力（预览、独立页面）。
 */
val LocalSessionLinkOpener = staticCompositionLocalOf<((String) -> Unit)?> { null }

/**
 * 跨窗口卡片的当前会话标题（2026-12-01）。发送时存的是名字快照；
 * 这里按 UUID 取会话列表里的最新标题，列表没有该会话时退回快照。
 */
val LocalSessionNameResolver = compositionLocalOf<((String) -> String?)?> { null }
