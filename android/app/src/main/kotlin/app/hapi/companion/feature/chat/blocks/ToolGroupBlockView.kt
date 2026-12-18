package app.hapi.companion.feature.chat.blocks

import android.content.res.Resources
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.Build
import app.hapi.companion.R
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.components.TapProbe
import app.hapi.companion.ui.components.probeBounds
import app.hapi.companion.ui.components.probeShort
import app.hapi.companion.ui.components.probeTouch
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.ui.theme.hapiCardBorder
import app.hapi.protocol.chat.ToolGroupActionKind
import app.hapi.protocol.chat.ToolGroupBlock
import app.hapi.protocol.chat.ToolGroupSummary

/**
 * 群组行的展开状态 + 切换动作。由 `ChatTranscript` 提供（它还要按这个集合把子行
 * 拼进转录区）；预览/单测里没有提供者时，点组头回退到独立页面。
 * [revealedThinking]/[toggleThinking] 管过程第二层的「查看思考」（按过程折叠行 id）。
 */
internal class GroupExpansion(
    val expanded: Set<String>,
    val toggle: (String) -> Unit,
    val revealedThinking: Set<String> = emptySet(),
    val toggleThinking: (String) -> Unit = {},
)

internal val LocalGroupExpansion = androidx.compose.runtime.compositionLocalOf<GroupExpansion?> { null }

/**
 * 折叠时占一行摘要（点一下就地展开，2026-10-09）；展开后子行与尾部入口由
 * `ChatTranscript` 作为同一个回合的片拼出，这里只负责头部这一行。
 */
@Composable
fun ToolGroupBlockView(
    block: ToolGroupBlock,
    basePath: String?,
    modifier: Modifier = Modifier,
    /** Inside an agent bubble: no card chrome, just the summary row. */
    flat: Boolean = false,
) {
    val inspection = app.hapi.companion.feature.chat.LocalChatInspection.current
    val expansion = LocalGroupExpansion.current
    val expanded = expansion?.expanded?.contains(block.id) == true
    val resources = LocalContext.current.resources
    val title = if (block.summary.totalTools == 1) stringResource(R.string.chat_group_tools_one)
        else stringResource(R.string.chat_group_tools_many, block.summary.totalTools)
    // A9（2026-11-22）：分类计数「2 reads · 1 search」（iOS categorySummary）。
    val categories = remember(block.summary.countsByKind, resources) {
        groupCategorySummary(block.summary, resources)
    }
    val summary = remember(block.summary, block.activityTitle, categories) {
        listOfNotNull(
            block.activityTitle,
            categories.takeIf { it.isNotEmpty() },
            groupSummaryText(block).takeIf { it.isNotEmpty() },
        ).joinToString(" · ").take(240)
    }
    PlainSurface(
        shape = RoundedCornerShape(if (flat) MaterialTheme.radii.small else MaterialTheme.radii.block),
        color = if (flat) androidx.compose.ui.graphics.Color.Transparent
        else app.hapi.companion.ui.theme.hapiCardColor(MaterialTheme.colorScheme.surfaceContainerLow),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = if (flat) null else app.hapi.companion.ui.theme.hapiCardBorder(),
        modifier = modifier
            .fillMaxWidth()
            .probeBounds("tools:" + probeShort(block.id)),
    ) {
        ToolSummaryRow(
            app.hapi.companion.feature.chat.ToolCardPresentation(androidx.compose.material.icons.Icons.Filled.Build, title, summary.takeIf { it.isNotEmpty() }),
            when {
                block.summary.errorCount > 0 -> app.hapi.protocol.chat.ToolState.ERROR
                block.summary.runningCount > 0 -> app.hapi.protocol.chat.ToolState.RUNNING
                else -> app.hapi.protocol.chat.ToolState.COMPLETED
            },
            expanded = expanded,
            expansionLabel = stringResource(
                if (expanded) R.string.chat_group_expanded else R.string.chat_group_collapsed,
            ),
            onClick = {
                TapProbe.record("FIRE tools:" + probeShort(block.id))
                if (expansion != null) expansion.toggle(block.id) else inspection?.openGroup(block.id)
            },
            probeId = block.id,
        )
    }
}

/** "file, other-file +2 · 1 command" style digest from the group summary. */
private fun groupSummaryText(block: ToolGroupBlock): String {
    val summary: ToolGroupSummary = block.summary
    val targets = (summary.fileTargets + summary.searchTargets + summary.commandTargets +
        summary.urlTargets + summary.otherTargets)
    if (targets.isEmpty()) return ""
    val shown = targets.take(3).joinToString(", ") { it.substringAfterLast('/').ifEmpty { it } }
    val more = targets.size - 3
    return if (more > 0) "$shown +$more" else shown
}

private val CATEGORY_PLURALS = listOf(
    ToolGroupActionKind.READ to R.plurals.chat_group_reads,
    ToolGroupActionKind.SEARCH to R.plurals.chat_group_searches,
    ToolGroupActionKind.COMMAND to R.plurals.chat_group_commands,
    ToolGroupActionKind.MUTATION to R.plurals.chat_group_edits,
    ToolGroupActionKind.WEB to R.plurals.chat_group_web_requests,
    ToolGroupActionKind.OTHER to R.plurals.chat_group_other_tools,
)

/** 「2 次读取 · 1 次搜索」：按动作类别计数，零项不出现。 */
internal fun groupCategorySummary(summary: ToolGroupSummary, resources: Resources): String =
    CATEGORY_PLURALS.mapNotNull { (kind, plural) ->
        val count = summary.countsByKind[kind] ?: 0
        if (count > 0) resources.getQuantityString(plural, count, count) else null
    }.joinToString(" · ")

@Preview(showBackground = true)
@Composable
private fun ToolGroupBlockPreview() {
    HapiTheme {
        PlainSurface(
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = RectangleShape,
        ) {
            val tools = listOf(
                previewToolCall("g1", "Read", input = mapOf("file_path" to "web/src/chat/reducer.ts")),
                previewToolCall("g2", "Grep", input = mapOf("pattern" to "tailRevision")),
                previewToolCall("g3", "Bash", input = mapOf("command" to "bun test")),
            )
            ToolGroupBlockView(
                app.hapi.protocol.chat.buildVisibleChatBlocks(
                    tools,
                    app.hapi.protocol.chat.ToolGroupingOptions(hasMoreMessages = false),
                ).filterIsInstance<ToolGroupBlock>().first(),
                basePath = null,
                modifier = Modifier.padding(12.dp),
            )
        }
    }
}
