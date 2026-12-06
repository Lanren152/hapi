package app.hapi.companion.feature.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import app.hapi.companion.ui.components.HapiModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.ui.components.A11yCacheRepair
import app.hapi.protocol.chat.VisibleChatBlock

/**
 * 长按菜单对着谁。
 *
 * - [Turn]：Agent 回合的某一片。[replyText] 是整回合正文（「复制整条回复」用），
 *   [paragraph] 是**长按那一片**的纯文本（复制这一段 / 引用这一段用）。
 * - [User]：用户消息。[localId] 是它的原生落点 id——在
 *   `metadata.conversationHistoryPoints` 里才允许拿去分叉。
 */
internal sealed interface MessageActionTarget {
    data class Turn(
        val turnId: String,
        val replyText: String,
        val paragraph: String?,
        /** 打开菜单时按下的块；分享回合图片要从它反查整轮。 */
        val anchor: VisibleChatBlock,
    ) : MessageActionTarget

    data class User(
        val localId: String?,
        val text: String,
    ) : MessageActionTarget
}

/** 菜单里的一项。 */
internal data class MessageActionItem(
    val label: String,
    val onSelect: () -> Unit,
)

/**
 * 底部操作菜单（2026-10-10）：**长按正文**，或点尾部「⋯」打开。
 *
 * 用 [ModalBottomSheet] 而不是弹窗，跟全 app 的选择面板同一套语言；行是普通
 * `clickable`——这里是**动作**不是选项，所以不做选中态、不用对勾。
 * 「⋯」是给读屏用户的等效入口：长按在触摸探索里不可发现。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MessageActionSheet(
    actions: List<MessageActionItem>,
    onDismiss: () -> Unit,
) {
    HapiModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("message-action-sheet"),
    ) {
        A11yCacheRepair()
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            actions.forEach { action ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            role = Role.Button,
                            onClickLabel = action.label,
                        ) {
                            // 先收起面板再执行：不然面板要等动作跑完才消失。
                            onDismiss()
                            action.onSelect()
                        }
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 16.dp)
                        // 每项只暴露一个可聚焦 Button：中文动作名 + 点击动作，
                        // 不让读屏先停在无点击语义的 Text 上。
                        .semantics(mergeDescendants = true) {
                            contentDescription = action.label
                            role = Role.Button
                        },
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = action.label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

/**
 * Agent 回合的菜单项（2026-10-11，2026-12-04 精简）：
 * 复制整条回复 / 查看回复详情 / 引用 [/ 从这里分叉]。
 *
 * 长按正文现在直接进入文字选择（选择容器常驻），所以这里不再有「复制这一段」
 * 和「自由复制」——选中的内容用系统的复制动作。
 * 「查看回复详情」只在有摘要数据时出现（2026-11-23，从常驻按钮收进菜单）；
 * 「引用」优先引用长按那一片的正文，拿不到时退回整条回复。
 * [canForkHere] 由能力位 + 「是不是最后一段」共同决定。
 */
@Composable
internal fun turnMessageActions(
    target: MessageActionTarget.Turn,
    canForkHere: Boolean,
    onCopyReply: () -> Unit,
    onQuote: (String) -> Unit,
    onFork: () -> Unit,
    /** 非空 = 这一回合有回复摘要，菜单里给「查看回复详情」。 */
    onViewDetails: (() -> Unit)? = null,
    /** 非空 = 这一回合能画成分享图，菜单里给「分享为图片」。 */
    onShareImage: (() -> Unit)? = null,
): List<MessageActionItem> = buildList {
    if (target.replyText.isNotBlank()) {
        add(MessageActionItem(stringResource(R.string.chat_action_copy_turn)) { onCopyReply() })
    }
    onViewDetails?.let { openDetails ->
        add(MessageActionItem(stringResource(R.string.chat_agent_summary_view)) { openDetails() })
    }
    val quotable = target.paragraph?.takeIf { it.isNotBlank() } ?: target.replyText
    if (quotable.isNotBlank()) {
        add(MessageActionItem(stringResource(R.string.chat_action_quote)) { onQuote(quotable) })
    }
    onShareImage?.let { share ->
        add(MessageActionItem(stringResource(R.string.chat_share_turn)) { share() })
    }
    if (canForkHere) {
        add(MessageActionItem(stringResource(R.string.chat_action_fork_here)) { onFork() })
    }
}

/**
 * 用户消息的菜单项：复制这条消息 / 引用这条 [/ 从这条分叉]。
 *
 * 「从这条分叉」走 `forkAtMessage`——from 这条消息**之前**开一条新会话，这条及其后
 * 的回合不带过去。只有 [canFork] 为真（能力位开 + 该 localId 是原生落点）才出现。
 */
@Composable
internal fun userMessageActions(
    target: MessageActionTarget.User,
    canFork: Boolean,
    onCopy: () -> Unit,
    onQuote: () -> Unit,
    onFork: () -> Unit,
): List<MessageActionItem> = buildList {
    if (target.text.isNotBlank()) {
        add(MessageActionItem(stringResource(R.string.chat_copy_message)) { onCopy() })
        add(MessageActionItem(stringResource(R.string.chat_action_quote)) { onQuote() })
    }
    if (canFork) {
        add(MessageActionItem(stringResource(R.string.chat_action_fork_message)) { onFork() })
    }
}
