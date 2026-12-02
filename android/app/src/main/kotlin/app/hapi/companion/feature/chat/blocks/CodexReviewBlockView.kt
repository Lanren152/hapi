package app.hapi.companion.feature.chat.blocks

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hapi.companion.R
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.ui.components.HapiStatusPill
import app.hapi.companion.ui.components.HapiTone
import app.hapi.companion.ui.components.PlainSurface
import app.hapi.companion.ui.theme.hapiCardBorder
import app.hapi.companion.ui.markdown.Markdown
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiSemantic
import app.hapi.companion.ui.theme.spacing
import app.hapi.protocol.chat.CodexReview
import app.hapi.protocol.chat.CodexReviewBlock
import app.hapi.protocol.chat.CodexReviewFinding
import kotlin.math.roundToInt

/**
 * Codex `/review` verdict card (web `CodexReviewCard`): header with the
 * overall-correctness badge (+ confidence), the explanation as markdown, and
 * the findings list collapsed behind a count row.
 */
@Composable
fun CodexReviewBlockView(block: CodexReviewBlock, modifier: Modifier = Modifier) {
    val review = block.review
    val colors = MaterialTheme.hapi
    var findingsOpen by rememberSaveable(block.id) { mutableStateOf(false) }

    PlainSurface(
        shape = RoundedCornerShape(MaterialTheme.radii.block),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        // 与工具卡同一容器语言：低对比底 + 标准边框。
        border = hapiCardBorder(),
        modifier = modifier.fillMaxWidth().animateContentSize(
            animationSpec = app.hapi.companion.ui.theme.Motion.spec(
                app.hapi.companion.ui.theme.Motion.Short,
            ),
        ),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MaterialTheme.spacing.xl, vertical = MaterialTheme.spacing.lg),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.chat_review_title),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                review.overallCorrectness?.let { verdict ->
                    VerdictBadge(verdict)
                }
                formatPercent(review.overallConfidenceScore)?.let { confidence ->
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = confidence,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.hint,
                    )
                }
            }
            review.overallExplanation?.takeIf { it.isNotBlank() }?.let { explanation ->
                HorizontalDivider(color = colors.divider)
                Markdown(
                    text = explanation,
                    modifier = Modifier.padding(horizontal = MaterialTheme.spacing.xl, vertical = MaterialTheme.spacing.md),
                )
            }
            if (review.findings.isNotEmpty()) {
                HorizontalDivider(color = colors.divider)
                val findingsLabel = if (review.findings.size == 1) {
                    stringResource(R.string.chat_review_findings_one)
                } else {
                    stringResource(R.string.chat_review_findings_many, review.findings.size)
                }
                val findingsState = stringResource(
                    if (findingsOpen) R.string.detail_section_expanded
                    else R.string.detail_section_collapsed,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { findingsOpen = !findingsOpen }
                        .semantics { stateDescription = findingsState }
                        .padding(horizontal = MaterialTheme.spacing.xl, vertical = MaterialTheme.spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // 箭头是装饰：展开状态由整行的 stateDescription 报。
                    Text(
                        text = if (findingsOpen) "▾" else "▸",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(end = MaterialTheme.spacing.xs).clearAndSetSemantics {},
                    )
                    Text(
                        text = findingsLabel,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                if (findingsOpen) {
                    Column(
                        modifier = Modifier.padding(start = MaterialTheme.spacing.xl, end = MaterialTheme.spacing.xl, bottom = MaterialTheme.spacing.xl),
                        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
                    ) {
                        review.findings.forEach { FindingRow(it) }
                    }
                }
            }
        }
    }
}

@Composable
private fun VerdictBadge(verdict: String) {
    val tone = when {
        verdict.contains("incorrect", ignoreCase = true) -> HapiTone.Failure
        verdict.contains("correct", ignoreCase = true) -> HapiTone.Success
        else -> HapiTone.Neutral
    }
    HapiStatusPill(text = verdict, tone = tone)
}

@Composable
private fun FindingRow(finding: CodexReviewFinding) {
    val colors = MaterialTheme.hapi
    PlainSurface(
        shape = RoundedCornerShape(MaterialTheme.radii.small),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(MaterialTheme.spacing.lg)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                finding.priority?.let { priority ->
                    val p = priority.roundToInt()
                    Text(
                        text = "P$p",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (p <= 1) MaterialTheme.colorScheme.onErrorContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .clip(RoundedCornerShape(MaterialTheme.radii.bubbleTail))
                            .background(
                                if (p <= 1) MaterialTheme.colorScheme.errorContainer
                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                            )
                            .padding(horizontal = MaterialTheme.spacing.xs, vertical = 1.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = finding.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                text = finding.body,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = MaterialTheme.spacing.xs),
            )
            formatLocation(finding)?.let { location ->
                Text(
                    text = location,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp),
                    color = colors.hint,
                    modifier = Modifier.padding(top = MaterialTheme.spacing.xs),
                )
            }
        }
    }
}

private fun formatPercent(value: Double?): String? {
    if (value == null || !value.isFinite()) return null
    return "${(value * 100).roundToInt()}%"
}

private fun formatLocation(finding: CodexReviewFinding): String? {
    val filePath = finding.filePath ?: return null
    val start = finding.lineStart?.roundToInt() ?: return filePath
    val end = finding.lineEnd?.roundToInt()
    return if (end != null && end != start) "$filePath:$start-$end" else "$filePath:$start"
}

@Preview(showBackground = true)
@Composable
private fun CodexReviewBlockPreview() {
    HapiTheme {
        PlainSurface(
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = RectangleShape,
        ) {
            CodexReviewBlockView(
                CodexReviewBlock(
                    id = "cr1",
                    localId = null,
                    createdAt = 0,
                    invokedAt = null,
                    review = CodexReview(
                        findings = listOf(
                            CodexReviewFinding(
                                title = "Cursor pair can split",
                                body = "beforeSeq is sent without beforeAt when the snapshot is stale.",
                                priority = 1.0,
                                confidenceScore = 0.9,
                                filePath = "web/src/lib/message-window-store.ts",
                                lineStart = 210.0,
                                lineEnd = 218.0,
                            ),
                        ),
                        overallCorrectness = "patch is incorrect",
                        overallExplanation = "One blocking issue in the pagination cursor handling.",
                        overallConfidenceScore = 0.82,
                    ),
                    meta = null,
                ),
                modifier = Modifier.padding(MaterialTheme.spacing.xl),
            )
        }
    }
}
