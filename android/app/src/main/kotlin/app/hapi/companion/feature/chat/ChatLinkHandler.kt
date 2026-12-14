package app.hapi.companion.feature.chat

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import app.hapi.companion.R
import app.hapi.companion.ui.markdown.MarkdownLinkHandler
import app.hapi.companion.ui.components.HapiAlertDialog
import app.hapi.companion.ui.components.HapiTextButton
import app.hapi.protocol.markdown.HrefDecision

/**
 * The confirm-aware URL opener the M2d1 markdown module defers to this
 * milestone: [HrefDecision.Allowed] dispatches immediately,
 * [HrefDecision.ConfirmFirst] asks first (custom schemes), blocked never gets
 * here. Workspace-file citations route to the session file viewer (B-M4c) via
 * [onOpenFile] — the chat screen wires it to `chat/{id}/file` in full mode,
 * passing the cited line along as a hint.
 */
@Composable
fun rememberChatLinkHandler(
    onOpenFile: (path: String, line: Int?) -> Unit = { _, _ -> },
    /** `/sessions/<uuid>` 走应用内导航；null = 当普通外链处理。 */
    onOpenSession: ((String) -> Unit)? = null,
): MarkdownLinkHandler {
    val context = LocalContext.current
    var confirmUrl by remember { mutableStateOf<String?>(null) }

    confirmUrl?.let { url ->
        HapiAlertDialog(
            onDismissRequest = { confirmUrl = null },
            title = { Text(stringResource(R.string.chat_link_open_title)) },
            text = { Text(url) },
            confirmButton = {
                HapiTextButton(
                    onClick = {
                        confirmUrl = null
                        context.openUrl(url)
                    },
                ) { Text(stringResource(R.string.chat_link_open)) }
            },
            dismissButton = {
                HapiTextButton(onClick = { confirmUrl = null }) { Text(stringResource(R.string.chat_cancel)) }
            },
        )
    }

    return remember(context, onOpenFile, onOpenSession) {
        object : MarkdownLinkHandler {
            override fun onFilePath(path: String, line: Int?) = onOpenFile(path, line)

            override fun onUrl(url: String, decision: HrefDecision) {
                DiagnosticTrace.log(
                    "link",
                    "onUrl decision=${decision.javaClass.simpleName} host=${runCatching { url.toUri().host }.getOrNull() ?: "none"}",
                )
                DiagnosticTrace.flush()
                // 会话内链先拦：Parent 头和各种「去某个会话」的链接不该弹外链确认。
                internalSessionId(url)?.let { id ->
                    if (onOpenSession != null) {
                        onOpenSession(id)
                        return
                    }
                }
                when (decision) {
                    is HrefDecision.Allowed -> context.openUrl(url)
                    is HrefDecision.ConfirmFirst -> confirmUrl = url
                    is HrefDecision.Blocked -> Unit
                }
            }
        }
    }
}

private fun Context.openUrl(url: String) {
    DiagnosticTrace.log(
        "link",
        "openUrl host=${runCatching { url.toUri().host }.getOrNull() ?: "none"}",
    )
    DiagnosticTrace.flush()
    try {
        startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (_: ActivityNotFoundException) {
        DiagnosticTrace.log("link", "openUrl no-activity")
        DiagnosticTrace.flush()
        Toast.makeText(this, getString(R.string.chat_link_no_app), Toast.LENGTH_SHORT).show()
    }
}
