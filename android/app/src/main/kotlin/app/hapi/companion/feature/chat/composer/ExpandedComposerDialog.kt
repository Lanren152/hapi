package app.hapi.companion.feature.chat.composer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import app.hapi.companion.ui.components.A11yCacheRepair
import app.hapi.companion.ui.components.PlainSurface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.hapi.companion.R
import app.hapi.companion.ui.theme.HapiTypography
import app.hapi.companion.ui.theme.hapi
import app.hapi.companion.ui.components.HapiTextButton

/**
 * 「放大编辑」：把输入框铺成整屏，方便写长文。
 *
 * 内容直接读写同一个草稿 [text]（走 [onTextChange]），所以和底部输入框天然
 * 同步——关掉对话框时输入框里就是刚写的东西，不需要额外的搬运逻辑。
 */
@Composable
internal fun ExpandedComposerDialog(
    text: String,
    onTextChange: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            // Let the surface own the insets so imePadding can lift the caret
            // above the keyboard inside this dialog window.
            decorFitsSystemWindows = false,
        ),
    ) {
        A11yCacheRepair()
        PlainSurface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
            val focusRequester = remember { FocusRequester() }
            val keyboard = LocalSoftwareKeyboardController.current
            val cursorDragGuard = rememberCursorDragGuard()
            var fieldValue by remember {
                mutableStateOf(TextFieldValue(text, TextRange(text.length)))
            }
            if (fieldValue.text != text) {
                // 外部替换文本（听写/送稿）→ 光标仍按原规则落在末尾。
                fieldValue = TextFieldValue(text, TextRange(text.length))
            }
            LaunchedEffect(Unit) {
                focusRequester.requestFocus()
                keyboard?.show()
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .imePadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.chat_expand_editor_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    HapiTextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.chat_expand_editor_done))
                    }
                }
                HorizontalDivider()
                BasicTextField(
                    value = fieldValue,
                    onValueChange = { next ->
                        val accepted = cursorDragGuard.filter(fieldValue, next)
                        if (accepted != fieldValue) {
                            fieldValue = accepted
                            onTextChange(accepted.text)
                        }
                    },
                    textStyle = HapiTypography.body.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                        lineHeight = HapiTypography.body.lineHeight * 1.15f,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .cursorDragGuard(cursorDragGuard)
                        .fillMaxSize()
                        .focusRequester(focusRequester)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    decorationBox = { inner ->
                        Box {
                            if (fieldValue.text.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.chat_composer_placeholder),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.hapi.hint,
                                )
                            }
                            inner()
                        }
                    },
                )
            }
        }
    }
}
