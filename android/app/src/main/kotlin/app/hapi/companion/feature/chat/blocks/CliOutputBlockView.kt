package app.hapi.companion.feature.chat.blocks

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.feature.chat.splitParagraphs
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.companion.ui.theme.HapiTypography
import app.hapi.companion.ui.theme.hapi
import app.hapi.protocol.chat.CliOutputBlock

/**
 * `<local-command-stdout>` / slash-command echo: terminal-styled monospace
 * panel (no header chrome — this is transcript, not a code sample).
 */
@Composable
fun CliOutputBlockView(block: CliOutputBlock, modifier: Modifier = Modifier) {
    TerminalText(text = block.text, modifier = modifier)
}

/** Shared terminal-look text panel (cli output + tool stdout). */
@Composable
internal fun TerminalText(text: String, modifier: Modifier = Modifier, isError: Boolean = false) {
    val colors = MaterialTheme.hapi
    // 与代码块同一规则：按空行切段，每段一个焦点，读屏可以逐段探索。
    val paragraphs = remember(text) { splitParagraphs(text) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            // 带形状的 background 代替 Modifier.clip：超高终端输出不留超大裁剪层，
            // 层内内容才点得到（见 PlainSurface 的说明）。
            .background(colors.codeBackground, RoundedCornerShape(MaterialTheme.radii.block)),
    ) {
        // A9（2026-11-22）：终端输出可选中复制。SelectionContainer 不合并后代语义，
        // 每段仍是一个独立焦点（与 ChatTranscript 的自由复制同一结论）。
        SelectionContainer {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                paragraphs.forEach { paragraph ->
                    Text(
                        text = paragraph,
                        style = HapiTypography.code,
                        color = if (isError) MaterialTheme.colorScheme.error else colors.inlineCodeForeground,
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun CliOutputBlockPreview() {
    HapiTheme {
        Surface {
            CliOutputBlockView(
                CliOutputBlock(
                    id = "c1",
                    localId = null,
                    createdAt = 0,
                    invokedAt = null,
                    text = "$ bun test\n✓ message-window-store (48 tests)\n1 file, 0 failures",
                    source = "user",
                    meta = null,
                ),
                modifier = Modifier.padding(12.dp),
            )
        }
    }
}
