package app.hapi.companion.feature.chat.blocks

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import app.hapi.companion.ui.components.HapiDropdownMenu
import app.hapi.companion.ui.components.rememberHapiMenuAnchor
import app.hapi.companion.ui.components.PlainSurface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.platform.LocalContext
import app.hapi.companion.feature.chat.permissions.isRequestUserInputUrlConfirmed
import app.hapi.companion.R
import app.hapi.companion.feature.chat.PermissionAction
import app.hapi.companion.feature.chat.PermissionRowOverride
import app.hapi.companion.feature.chat.permissions.AskQuestion
import app.hapi.companion.feature.chat.permissions.isCursorAskQuestionToolName
import app.hapi.companion.feature.chat.permissions.isRequestUserInputAnswered
import app.hapi.companion.feature.chat.permissions.parseAskUserQuestions
import app.hapi.companion.feature.chat.permissions.parseRequestUserInput
import app.hapi.companion.feature.chat.permissions.parseRequestUserInputQuestions
import app.hapi.companion.feature.chat.permissions.requestUserInputAnswerValues
import app.hapi.companion.feature.chat.permissions.selectRequestUserInputOption
import app.hapi.companion.ui.theme.HapiTheme
import app.hapi.companion.ui.theme.radii
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.theme.hapiSemantic
import app.hapi.companion.ui.components.HapiTextButton
import app.hapi.companion.ui.components.HapiMenuItem
import app.hapi.protocol.chat.ChatToolCall
import app.hapi.protocol.chat.isAskUserQuestionToolName
import app.hapi.protocol.chat.isRequestUserInputToolName
import app.hapi.protocol.catalog.Flavors

/**
 * Pending-permission footers (B-M3b): the approval buttons for ordinary tool
 * permissions plus the dedicated AskUserQuestion / request_user_input answer
 * forms. Flavor logic mirrors `PermissionFooter.tsx`:
 *
 * - codex family (incl. cursor and codex-dialect tool names): Allow
 *   (`decision: approved`) / Abort (`decision: abort`) + overflow
 *   Allow-for-session (`decision: approved_for_session`);
 * - everyone else: Allow (`{}`) / Deny (`{}`) + overflow Allow-for-session
 *   (claude: `allowTools`) and, for claude edit tools, Allow-all-edits
 *   (`mode: acceptEdits`).
 */
@Composable
fun PendingPermissionFooter(
    tool: ChatToolCall,
    requestId: String,
    flavor: String?,
    override: PermissionRowOverride?,
    onAction: (String, PermissionAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 记下「这个请求在本机确实是 pending 过的」：等它变成 approved/denied 时，
    // 终态章才播一次入场（直接翻到旧历史不会假装刚发生）。
    LaunchedEffect(requestId) { StatusMarkPlayed.observe("perm:" + requestId, "pending") }
    when {
        isAskUserQuestionToolName(tool.name) -> AskUserQuestionFooter(
            tool = tool,
            requestId = requestId,
            override = override,
            onAction = onAction,
            modifier = modifier,
        )
        isRequestUserInputToolName(tool.name) -> RequestUserInputFooter(
            tool = tool,
            requestId = requestId,
            override = override,
            onAction = onAction,
            modifier = modifier,
        )
        else -> PermissionActionsRow(
            tool = tool,
            requestId = requestId,
            flavor = flavor,
            override = override,
            onAction = onAction,
            modifier = modifier,
        )
    }
}

/** `PermissionFooter.isCodexSession` twin (UI button-set selection). */
private fun isCodexUx(flavor: String?, toolName: String): Boolean =
    Flavors.isCodexFamily(flavor) || flavor == "cursor" ||
        toolName.startsWith("Codex") || toolName.startsWith("Gemini") ||
        toolName.startsWith("OpenCode") || toolName.startsWith("Copilot") ||
        toolName.startsWith("Cursor")

private val EDIT_TOOLS = setOf("Edit", "MultiEdit", "Write", "NotebookEdit")

private val HIDE_ALLOW_FOR_SESSION = EDIT_TOOLS +
    setOf("exit_plan_mode", "ExitPlanMode", "CursorCreatePlan")

@Composable
private fun PermissionActionsRow(
    tool: ChatToolCall,
    requestId: String,
    flavor: String?,
    override: PermissionRowOverride?,
    onAction: (String, PermissionAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (override == PermissionRowOverride.AlreadyHandled) {
        AlreadyHandledLine(tool, modifier)
        return
    }
    val resolving = override == PermissionRowOverride.Resolving
    val codex = isCodexUx(flavor, tool.name)
    val canAllowForSession = !codex && tool.name !in HIDE_ALLOW_FOR_SESSION
    val canAllowAllEdits = flavor == "claude" && tool.name in EDIT_TOOLS
    var overflowOpen by remember { mutableStateOf(false) }
    // 「⋯」本身只是视觉符号；按钮语义由 contentDescription 承担（复用通用「更多操作」）。
    val moreActionsLabel = stringResource(R.string.chat_queued_more_actions)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 两个动作横排：左拒绝（次要）、右允许（主要），和底部卡面同一规则（DESIGN §4.8）。
        app.hapi.companion.ui.components.HapiSecondaryButton(
            text = stringResource(if (codex) R.string.chat_perm_abort else R.string.chat_perm_deny),
            onClick = {
                onAction(requestId, if (codex) PermissionAction.Abort else PermissionAction.Deny)
            },
            enabled = !resolving,
            contentColor = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
        )
        app.hapi.companion.ui.components.HapiPrimaryButton(
            text = stringResource(R.string.chat_perm_allow),
            onClick = { onAction(requestId, PermissionAction.Allow) },
            enabled = !resolving,
            modifier = Modifier.weight(1f),
        )
        if (resolving) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        } else if (codex || canAllowForSession || canAllowAllEdits) {
            val menuAnchor = rememberHapiMenuAnchor()
            Box(menuAnchor.modifier) {
                HapiTextButton(
                    onClick = { overflowOpen = true },
                    modifier = Modifier.semantics { contentDescription = moreActionsLabel },
                ) {
                    Text("⋯", modifier = Modifier.clearAndSetSemantics {})
                }
                HapiDropdownMenu(
                    expanded = overflowOpen,
                    onDismissRequest = { overflowOpen = false },
                    anchor = menuAnchor.bounds,
                ) {
                    if (codex || canAllowForSession) {
                        HapiMenuItem(
                            text = { Text(stringResource(R.string.chat_perm_allow_for_session)) },
                            onClick = {
                                overflowOpen = false
                                onAction(requestId, PermissionAction.AllowForSession)
                            },
                        )
                    }
                    if (canAllowAllEdits) {
                        HapiMenuItem(
                            text = { Text(stringResource(R.string.chat_perm_allow_all_edits)) },
                            onClick = {
                                overflowOpen = false
                                onAction(requestId, PermissionAction.AllowAllEdits)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AlreadyHandledLine(tool: ChatToolCall, modifier: Modifier = Modifier) {
    // 处理完之后不再只有一句“已处理”（2026-11-05 吸收上游 #2123）：把决议、时间和拒绝理由留下，
    // 回头翻聊天记录时能看出当时是允许还是拒绝、什么时候决定的。
    val permission = tool.permission
    val decision = when (permission?.decision) {
        "approved_for_session" -> R.string.chat_perm_settled_approved_session
        "approved" -> R.string.chat_perm_settled_approved
        "denied" -> R.string.chat_perm_settled_denied
        "abort" -> R.string.chat_perm_settled_abort
        else -> R.string.chat_perm_already_handled
    }
    val time = permission?.completedAt?.let { millis ->
        java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT)
            .format(java.util.Date(millis))
    }
    val reason = permission?.reason?.takeIf { it.isNotBlank() }
    val line = listOfNotNull(
        stringResource(decision),
        time,
        reason?.take(80),
    ).joinToString(" · ")
    // pending→approved/denied 的终态章：只有本进程见过 pending、且这个组合没播过才动。
    val markStatus = when (permission?.decision) {
        "approved", "approved_for_session" -> "approved"
        "denied", "abort" -> "denied"
        else -> null
    }
    val markId = permission?.id
    val markPlayed = remember(markId, markStatus) {
        markId != null && markStatus != null &&
            StatusMarkPlayed.consumeTransition("perm:" + markId, markStatus)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        if (markId != null && markStatus != null) {
            StatusMark(
                animationKey = "perm:$markId:$markStatus",
                play = markPlayed,
                modifier = Modifier.padding(end = 4.dp),
            ) {
                Icon(
                    imageVector = if (markStatus == "denied") Icons.Filled.Close else Icons.Filled.Check,
                    contentDescription = null,
                    tint = if (markStatus == "denied") {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.hapiSemantic.success
                    },
                    modifier = Modifier.size(12.dp),
                )
            }
        }
        Text(
            text = line,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.hapi.hint,
        )
    }
}

// ------------------------------------------------------- AskUserQuestion --

/**
 * AskUserQuestion answer form: every question as a card section — options as
 * tappable rows (radio/checkbox per `multiSelect`), an "Other" free-text
 * choice, one Submit. Answers post flat `{key: [labels…]}` where the key is
 * the index (or the Cursor stable id) — `AskUserQuestionFooter.tsx` parity.
 */
@Composable
private fun AskUserQuestionFooter(
    tool: ChatToolCall,
    requestId: String,
    override: PermissionRowOverride?,
    onAction: (String, PermissionAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (override == PermissionRowOverride.AlreadyHandled) {
        AlreadyHandledLine(tool, modifier)
        return
    }
    val resolving = override == PermissionRowOverride.Resolving
    val cursorDialect = isCursorAskQuestionToolName(tool.name)
    val questions = remember(tool.id, tool.input) { parseAskUserQuestions(tool.input, cursorDialect) }

    // Selection state per question index.
    val selected = rememberSaveable(tool.id) { mutableStateOf(mapOf<Int, Set<Int>>()) }
    val otherText = rememberSaveable(tool.id) { mutableStateOf(mapOf<Int, String>()) }
    var validationError by remember(tool.id) { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (questions.isEmpty()) {
            // Fallback: free-text answer keyed "0" (web parity).
            OutlinedTextField(
                value = otherText.value[0].orEmpty(),
                onValueChange = { otherText.value = otherText.value + (0 to it) },
                enabled = !resolving,
                placeholder = { Text(stringResource(R.string.chat_perm_type_answer)) },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            questions.forEachIndexed { index, question ->
                AskQuestionSection(
                    question = question,
                    selectedIndices = selected.value[index] ?: emptySet(),
                    otherText = otherText.value[index].orEmpty(),
                    enabled = !resolving,
                    onToggleOption = { optionIndex ->
                        val current = selected.value[index] ?: emptySet()
                        val next = when {
                            question.multiSelect ->
                                if (optionIndex in current) current - optionIndex else current + optionIndex
                            else -> setOf(optionIndex)
                        }
                        selected.value = selected.value + (index to next)
                        validationError = null
                    },
                    onOtherText = { text ->
                        otherText.value = otherText.value + (index to text)
                        if (!question.multiSelect && text.isNotBlank()) {
                            selected.value = selected.value + (index to emptySet())
                        }
                        validationError = null
                    },
                )
            }
        }

        validationError?.let { error ->
            Text(
                text = error,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (resolving) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                val typeAnswerFirst = stringResource(R.string.chat_perm_type_answer_first)
                val answerEveryQuestion = stringResource(R.string.chat_perm_answer_all)
                HapiTextButton(onClick = {
                    val answers = linkedMapOf<String, List<String>>()
                    if (questions.isEmpty()) {
                        val text = otherText.value[0].orEmpty().trim()
                        if (text.isEmpty()) {
                            validationError = typeAnswerFirst
                            return@HapiTextButton
                        }
                        answers["0"] = listOf(text)
                    } else {
                        questions.forEachIndexed { index, question ->
                            val values = mutableListOf<String>()
                            (selected.value[index] ?: emptySet()).sorted().forEach { optionIndex ->
                                question.options.getOrNull(optionIndex)?.let { option ->
                                    values += if (cursorDialect) {
                                        option.id?.takeIf { it.isNotBlank() } ?: option.label
                                    } else {
                                        option.label
                                    }
                                }
                            }
                            otherText.value[index]?.trim()?.takeIf { it.isNotEmpty() }?.let { values += it }
                            if (values.isEmpty()) {
                                validationError = answerEveryQuestion
                                return@HapiTextButton
                            }
                            answers[question.answerKey(index, cursorDialect)] = values
                        }
                    }
                    onAction(requestId, PermissionAction.FlatAnswers(answers))
                }) {
                    Text(stringResource(R.string.chat_perm_submit))
                }
            }
        }
    }
}

@Composable
private fun AskQuestionSection(
    question: AskQuestion,
    selectedIndices: Set<Int>,
    otherText: String,
    enabled: Boolean,
    onToggleOption: (Int) -> Unit,
    onOtherText: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        question.header?.let { header ->
            Text(
                text = header,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.hapi.hint,
            )
        }
        if (question.question.isNotEmpty()) {
            Text(text = question.question, style = MaterialTheme.typography.bodyMedium)
        }
        question.options.forEachIndexed { optionIndex, option ->
            val checked = optionIndex in selectedIndices
            PlainSurface(
                shape = RoundedCornerShape(MaterialTheme.radii.small),
                // 选中由复选控件表达，不填色（2026-11-04）。
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(
                        selected = checked,
                        enabled = enabled,
                        onClick = { onToggleOption(optionIndex) },
                    ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (question.multiSelect) {
                        app.hapi.companion.ui.components.HapiCheckbox(checked = checked, onCheckedChange = null, enabled = enabled)
                    } else {
                        app.hapi.companion.ui.components.HapiRadioButton(selected = checked, onClick = null, enabled = enabled)
                    }
                    Column(modifier = Modifier.padding(start = 6.dp)) {
                        Text(text = option.label, style = MaterialTheme.typography.bodyMedium)
                        option.description?.let { description ->
                            Text(
                                text = description,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.hapi.hint,
                            )
                        }
                    }
                }
            }
        }
        OutlinedTextField(
            value = otherText,
            onValueChange = onOtherText,
            enabled = enabled,
            placeholder = { Text(stringResource(R.string.chat_perm_other)) },
            minLines = 2,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

// ----------------------------------------------------- request_user_input --

/**
 * request_user_input answer form: per-field option rows plus a free-text
 * note; answers post nested `{fieldId: {answers: [labels…, "user_note: …"]}}`
 * (`RequestUserInputFooter.tsx` parity; the web-only URL confirmation flow is
 * not ported).
 */
@Composable
private fun RequestUserInputFooter(
    tool: ChatToolCall,
    requestId: String,
    override: PermissionRowOverride?,
    onAction: (String, PermissionAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (override == PermissionRowOverride.AlreadyHandled) {
        AlreadyHandledLine(tool, modifier)
        return
    }
    val resolving = override == PermissionRowOverride.Resolving
    val context = LocalContext.current
    val parsed = remember(tool.id, tool.input) { parseRequestUserInput(tool.input) }
    val questions = parsed.questions

    val selected = rememberSaveable(tool.id) { mutableStateOf(mapOf<String, Set<String>>()) }
    val notes = rememberSaveable(tool.id) {
        mutableStateOf(questions.associate { it.id to it.prefill.orEmpty() })
    }
    var validationError by remember(tool.id) { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        questions.forEach { question ->
            val noteFocusRequester = remember(tool.id, question.id) { FocusRequester() }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (question.question.isNotEmpty()) {
                    Text(
                        text = if (question.required) {
                            question.question
                        } else {
                            stringResource(R.string.chat_perm_optional_format, question.question)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                question.answerOptions.forEachIndexed { optionIndex, option ->
                    val isOther = question.isOtherOption(optionIndex)
                    val checked = option.label in (selected.value[question.id] ?: emptySet())
                    PlainSurface(
                        shape = RoundedCornerShape(MaterialTheme.radii.small),
                        // 选中不铺色（2026-11-06）：1.5dp 主色描边 + 控件本身。
                        // secondaryContainer 是第四种选中外观，和全 App 的勾/描边打架。
                        color = MaterialTheme.colorScheme.surface,
                        border = if (checked) {
                            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                        } else {
                            BorderStroke(1.dp, MaterialTheme.hapi.divider)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(selected = checked, enabled = !resolving, onClick = {
                                val current = selected.value[question.id] ?: emptySet()
                                val next = selectRequestUserInputOption(question, current, optionIndex)
                                selected.value = selected.value + (question.id to next)
                                validationError = null
                                if (isOther) noteFocusRequester.requestFocus()
                            })
                            .testTag("request-input-${question.id}-option-$optionIndex"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (question.multiple) {
                                app.hapi.companion.ui.components.HapiCheckbox(checked = checked, onCheckedChange = null, enabled = !resolving)
                            } else {
                                app.hapi.companion.ui.components.HapiRadioButton(selected = checked, onClick = null, enabled = !resolving)
                            }
                            Column(modifier = Modifier.padding(start = 6.dp)) {
                                Text(
                                    text = if (isOther) stringResource(R.string.chat_perm_none_of_the_above) else option.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                val description = if (isOther) stringResource(R.string.chat_perm_other_note_optional) else option.description
                                description?.let {
                                    Text(
                                        text = description,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.hapi.hint,
                                    )
                                }
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = notes.value[question.id].orEmpty(),
                    onValueChange = {
                        notes.value = notes.value + (question.id to it)
                        validationError = null
                    },
                    enabled = !resolving,
                    placeholder = { Text(question.placeholder ?: stringResource(R.string.chat_perm_add_note)) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                        .focusRequester(noteFocusRequester)
                        .testTag("request-input-${question.id}-note"),
                )
            }
        }

        validationError?.let { error ->
            Text(
                text = error,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (resolving) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                val answerEveryRequired = stringResource(R.string.chat_perm_answer_required)
                HapiTextButton(onClick = {
                    for (question in questions) {
                        val questionSelected = (selected.value[question.id] ?: emptySet()).toList()
                        val note = notes.value[question.id].orEmpty()
                        if (!isRequestUserInputAnswered(question, questionSelected, note)) {
                            validationError = answerEveryRequired
                            return@HapiTextButton
                        }
                    }
                    // 登录类请求：必须先选中「打开登录页」确认项，然后打开页面再提交。
                    parsed.url?.let { url ->
                        val confirmed = isRequestUserInputUrlConfirmed(
                            parsed,
                            selected.value.mapValues { entry -> entry.value.toList() },
                        )
                        if (confirmed) {
                            val opened = runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                )
                            }.isSuccess
                            if (!opened) {
                                validationError = context.getString(
                                    app.hapi.companion.R.string.chat_perm_open_signin_failed,
                                )
                                return@HapiTextButton
                            }
                        }
                    }
                    val answers = linkedMapOf<String, List<String>>()
                    questions.forEach { question ->
                        answers[question.id] = requestUserInputAnswerValues(
                            selected = (selected.value[question.id] ?: emptySet()).toList(),
                            note = notes.value[question.id].orEmpty(),
                        )
                    }
                    onAction(requestId, PermissionAction.NestedAnswers(answers))
                }) {
                    Text(stringResource(R.string.chat_perm_submit))
                }
            }
        }
    }
}

// -------------------------------------------------------------- previews --

@Preview(showBackground = true)
@Composable
private fun PermissionActionsPreview() {
    HapiTheme {
        Surface {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PermissionActionsRow(
                    tool = previewToolCall("p1", "Bash", input = mapOf("command" to "rm -rf build")).tool,
                    requestId = "p1",
                    flavor = "claude",
                    override = null,
                    onAction = { _, _ -> },
                )
                PermissionActionsRow(
                    tool = previewToolCall("p2", "Edit", input = mapOf("file_path" to "/a/b.kt")).tool,
                    requestId = "p2",
                    flavor = "claude",
                    override = PermissionRowOverride.Resolving,
                    onAction = { _, _ -> },
                )
                PermissionActionsRow(
                    tool = previewToolCall("p3", "CodexBash", input = mapOf("command" to "ls")).tool,
                    requestId = "p3",
                    flavor = "codex",
                    override = null,
                    onAction = { _, _ -> },
                )
                PermissionActionsRow(
                    tool = previewToolCall("p4", "Bash").tool,
                    requestId = "p4",
                    flavor = "claude",
                    override = PermissionRowOverride.AlreadyHandled,
                    onAction = { _, _ -> },
                )
            }
        }
    }
}
