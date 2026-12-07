package app.hapi.companion.feature.chat

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf

/**
 * Interaction callbacks + optimistic overlay for chat blocks (B-M3ab),
 * provided by [ChatScreen] via [LocalChatInteractions]. Null (previews,
 * tests, read-only embeddings) keeps blocks in their M2 read-only rendering.
 *
 * [permissionOverrides] rides here (not per-block props) so deeply nested
 * tool cards — groups, sidechains — see optimistic state without threading
 * parameters through every layer.
 */
@Immutable
data class ChatInteractions(
    /** Raw agent flavor id — selects the permission button set. */
    val flavor: String?,
    val permissionOverrides: Map<String, PermissionRowOverride>,
    val resolvePermission: (requestId: String, action: PermissionAction) -> Unit,
    val retryFailedMessage: (localId: String) -> Unit,
    val codexPlanActions: CodexPlanActions = CodexPlanActions(),
    val implementCodexPlan: (planId: String) -> Unit = {},
    val continueCodexPlan: (planId: String) -> Unit = {},
    /** 长按用户消息 → 把原文填回输入框，方便改一改再发。 */
    val editInComposer: (text: String) -> Unit = {},
    /** hapi-block actions：把按钮文案交给现有发送链路；null = 只读展示。 */
    val submitAction: ((text: String) -> Unit)? = null,
    /** hapi-block artifact：打开会话工作区内的报告文件；null = 只读展示。 */
    val openArtifact: ((path: String) -> Unit)? = null,
    /** hapi-block artifact：把工作区文件落到系统下载目录；null = 不显示下载按钮。 */
    val downloadArtifact: (suspend (path: String, fileName: String) -> Boolean)? = null,
    /** hapi-block artifact：落地一份缓存副本再走系统分享；null = 不显示分享按钮。 */
    val shareArtifact: (suspend (path: String, fileName: String) -> Boolean)? = null,
)

/** Dynamic local: override churn invalidates readers only, not the whole tree. */
val LocalChatInteractions = compositionLocalOf<ChatInteractions?> { null }
