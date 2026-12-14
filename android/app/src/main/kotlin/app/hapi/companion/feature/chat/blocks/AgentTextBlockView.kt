package app.hapi.companion.feature.chat.blocks

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import app.hapi.companion.ui.theme.Motion
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.di.LocalChatDisplay
import app.hapi.companion.feature.chat.LocalChatInspection
import app.hapi.companion.feature.chat.LocalChatInteractions
import app.hapi.companion.feature.chat.MessageChrome
import app.hapi.companion.feature.chat.MessageFrame
import app.hapi.companion.feature.chat.messagePreview
import app.hapi.companion.ui.markdown.Markdown
import app.hapi.companion.ui.markdown.richBlockCopyText
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.spacing
import app.hapi.companion.ui.components.HapiTextButton
import app.hapi.protocol.chat.AgentReasoningBlock
import app.hapi.protocol.chat.AgentTextBlock

/**
 * Assistant prose: markdown inside the shared message frame (left bubble in
 * bubble mode, full-width otherwise). 复制按钮与时间在尾部那一行——外壳不注册
 * 长按手势、也不用 Material3 的 Surface，段落才能各自被读屏独立触摸到。
 */
@Composable
fun AgentTextBlockView(
    block: AgentTextBlock,
    modifier: Modifier = Modifier,
    chrome: MessageChrome = MessageChrome.BUBBLE,
    showActions: Boolean = true,
) {
    val inspection = LocalChatInspection.current
    val interactions = LocalChatInteractions.current
    val showFullTextEntry = LocalChatDisplay.current.showFullTextEntry
    val preview = remember(block.text) { messagePreview(block.text) }
    val fullText = if (showFullTextEntry) preview.text else block.text
    val copyText = remember(block.text) { richBlockCopyText(block.text) }
    MessageFrame(
        text = copyText,
        isUser = false,
        createdAt = block.createdAt,
        modifier = modifier,
        chrome = chrome,
        showActions = showActions,
        probeId = block.id,
    ) {
        RichBlockMarkdown(
            text = fullText,
            onAction = interactions?.submitAction,
            onOpenArtifact = interactions?.openArtifact,
            onDownloadArtifact = interactions?.downloadArtifact,
            onShareArtifact = interactions?.shareArtifact,
            modifier = Modifier.fillMaxWidth(),
        )
        if (showFullTextEntry && preview.end < block.text.length) {
            HapiTextButton(
                onClick = { inspection?.openMessage(block.id) },
                enabled = inspection != null,
            ) {
                Text(stringResource(R.string.chat_view_full_message))
            }
        }
    }
}

/**
 * Extended thinking: collapsed to a subdued one-liner by default, expands in
 * place to the full reasoning markdown (still subdued — it is meta-content).
 *
 * 展开后的正文挂一根与 blockquote 同款的细竖线，视觉上明确「这是一段
 * 引用的过程材料」；折叠行只占一行、用弱化色，不跟正文抢注意力。
 */
@Composable
fun AgentReasoningBlockView(block: AgentReasoningBlock, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable(block.id) { mutableStateOf(false) }
    val hint = MaterialTheme.hapi.hint
    val rowState = stringResource(
        if (expanded) R.string.chat_reasoning_state_expanded else R.string.chat_reasoning_state_collapsed,
    )
    // A8（2026-11-22）：旋转箭头 + 纯文字标签，去掉 emoji 和 ▸/▾ 字符箭头。
    // V2 §P1.5（2026-12-14）：全 app 箭头统一「下 → 上」180°，SpringSmooth。
    // 旧版是右箭头转 90°（▸→▾），和设置页/用量页的 180° 不是一套语法。
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = Motion.Springs.smooth<Float>(),
        label = "reasoning-chevron",
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = app.hapi.companion.ui.theme.Motion.spec(
                    app.hapi.companion.ui.theme.Motion.Short,
                ),
            ),
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button) { expanded = !expanded }
                .semantics { stateDescription = rowState }
                // 设计审查要求 48dp 触点（上游示例是 32dp，本地规范更严）。
                .heightIn(min = 48.dp)
                .padding(end = MaterialTheme.spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = hint,
                modifier = Modifier
                    .size(16.dp)
                    .rotate(chevronRotation),
            )
            Text(
                text = stringResource(
                    if (expanded) R.string.chat_reasoning_expanded else R.string.chat_reasoning_collapsed,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = hint,
                modifier = Modifier.padding(start = MaterialTheme.spacing.xs),
            )
        }
        if (expanded) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .padding(top = MaterialTheme.spacing.xs),
            ) {
                // 引用式竖线（与 Markdown blockquote 同一视觉语言），让展开的
                // 思考内容一眼读作「背景材料」而不是另一条消息。
                Box(
                    modifier = Modifier
                        .padding(start = MaterialTheme.spacing.md)
                        .width(2.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(1.dp))
                        .background(hint.copy(alpha = 0.30f)),
                )
                CompositionLocalProvider(LocalContentColor provides hint) {
                    Markdown(
                        text = block.text,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = MaterialTheme.spacing.md),
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AgentTextBlockPreview() {
    HapiTheme {
        Surface {
            Column(modifier = Modifier.padding(MaterialTheme.spacing.xl)) {
                AgentTextBlockView(
                    AgentTextBlock(
                        id = "a1",
                        localId = null,
                        createdAt = 0,
                        invokedAt = null,
                        text = "The failing test was a **cursor regression**:\n\n" +
                            "1. `beforeSeq` lost its `beforeAt` half\n" +
                            "2. the hub returned `reset: true`\n\n" +
                            "```kotlin\nval cursor = MessagePosition(at, seq)\n```",
                        meta = null,
                    ),
                )
                AgentReasoningBlockView(
                    AgentReasoningBlock(
                        id = "r1",
                        localId = null,
                        createdAt = 0,
                        invokedAt = null,
                        text = "The user wants pagination fixed. Let me check the cursor pair first…",
                        meta = null,
                    ),
                )
            }
        }
    }
}
