package app.hapi.companion.feature.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.hapi.companion.R
import app.hapi.companion.di.LocalChatDisplay
import app.hapi.companion.feature.chat.blocks.ToolSummaryRow
import app.hapi.companion.feature.settings.AgentDetailLevel
import app.hapi.companion.ui.components.FullTextAction
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.markdown.Markdown
import app.hapi.companion.ui.theme.ReadingColumn
import app.hapi.companion.ui.theme.hapiTopBarColors
import app.hapi.companion.ui.components.HapiOverlayScaffold
import app.hapi.companion.ui.components.hapiPageHazeSource
import app.hapi.companion.ui.components.HapiFloatingTopBar
import app.hapi.companion.ui.components.hapiOverlayTopBarColors
import app.hapi.protocol.chat.AgentReasoningBlock
import app.hapi.protocol.chat.ToolCallBlock

@Composable
internal fun AgentReplySummaryRow(
    summary: AgentReplySummary,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val display = LocalChatDisplay.current
    if (display.agentDetailLevel == AgentDetailLevel.SUMMARY &&
        summary.thinkingSegments == 0 && summary.toolTotal == 0
    ) return

    val label = stringResource(
        R.string.chat_agent_summary_compact,
        summary.thinkingSegments,
        summary.toolTotal,
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onOpen)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag("agent-summary-${summary.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Icon(painterResource(R.drawable.ic_chevron_right_stroke), contentDescription = stringResource(R.string.chat_agent_summary_view))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AgentReplyDetailsScreen(
    inspected: Inspected<AgentReplySummary>,
    onOpenTool: (String) -> Unit,
    onBack: () -> Unit,
) {
    val summary = inspected.value
    val level = LocalChatDisplay.current.agentDetailLevel
    val expandedThinking = level == AgentDetailLevel.REASONING || level == AgentDetailLevel.ALL
    val expandedTools = level == AgentDetailLevel.TOOLS || level == AgentDetailLevel.ALL

    HapiOverlayScaffold(
        floatingTopBar = true,
        topBar = {
            // V2.1：顶栏换成悬浮玻璃胶囊组。
            HapiFloatingTopBar(
                title = stringResource(R.string.chat_agent_summary_title),
                navigation = {
                    androidx.compose.material3.IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back_stroke), contentDescription = stringResource(R.string.chat_back))
                    }
                },
            )
        },
    ) { padding ->
        ReadingColumn(Modifier.fillMaxSize()) {
            LazyColumn(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    top = padding.calculateTopPadding(),
                    bottom = 16.dp,
                ),
                modifier = Modifier
                    .fillMaxSize()
                    .hapiPageHazeSource()
                    .testTag("agent-reply-details"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item("counts") {
                    androidx.compose.material3.Text(
                        stringResource(
                            R.string.chat_agent_summary_counts,
                            summary.thinkingSegments,
                            summary.toolBatches,
                            summary.toolTotal,
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                    androidx.compose.material3.Text(
                        stringResource(R.string.chat_agent_details_incomplete),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
                // LazyColumn 的 key 必须唯一：重复 id 会让 Compose 直接抛异常闪退
                // （「点回复详情闪退」就是这里——重放/重投的历史会有重复 id）。
                if (summary.reasoningBlocks.isNotEmpty()) {
                    item("thinking-header") {
                        androidx.compose.material3.Text(
                            stringResource(R.string.chat_agent_thinking_segments),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                    itemsIndexed(
                        summary.reasoningBlocks.distinctById { it.id },
                        key = { _, block -> "reasoning:${block.id}" },
                    ) { index, block ->
                        // 序号（1 起）而不是 id 尾巴：资源串是「思考片段 %1$d」，
                        // 之前传的是 String("id 末 6 位")，String.format 直接抛
                        // IllegalFormatConversionException——这就是「点查看回复
                        // 详情闪退」的真凶（有思考片段就必崩）。
                        ThinkingSegmentRow(index + 1, block, expandedThinking)
                    }
                }
                if (summary.toolBlocks.isNotEmpty()) {
                    item("tools-header") {
                        androidx.compose.material3.Text(
                            stringResource(R.string.chat_agent_tool_batches),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                    items(
                        summary.toolBlocks.distinctById { it.id },
                        key = { "tool:${it.id}" },
                    ) { block ->
                        ToolDetailRow(block, expandedTools) { onOpenTool(block.id) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThinkingSegmentRow(number: Int, block: AgentReasoningBlock, expanded: Boolean) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        androidx.compose.material3.Text(
            stringResource(R.string.chat_agent_thinking_detail, number),
            style = MaterialTheme.typography.labelLarge,
        )
        if (expanded) Markdown(block.text, Modifier.fillMaxWidth().padding(top = 6.dp))
    }
}

@Composable
private fun ToolDetailRow(block: ToolCallBlock, expanded: Boolean, onOpen: () -> Unit) {
    val resources = androidx.compose.ui.platform.LocalContext.current.resources
    val presentation = remember(block.tool.name, block.tool.input, resources) {
        app.hapi.companion.feature.chat.toolSummaryPresentation(
            block.tool,
            null,
            resources,
        )
    }
    PlainSurface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            ToolSummaryRow(presentation, block.tool.state, onClick = onOpen, probeId = block.id)
            if (expanded) {
                androidx.compose.material3.Text(
                    stringResource(R.string.chat_agent_tool_total, 1),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
        }
    }
}
