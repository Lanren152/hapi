package app.hapi.companion.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.hapi.companion.R
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val CLIPBOARD_TEXT_LIMIT = 64 * 1024

internal sealed interface FullTextActionResult {
    data object Copied : FullTextActionResult
    data object ExportRequired : FullTextActionResult
}

/**
 * 复制/导出的可复用状态（2026-11-22，A7）：转录尾部的复制按钮和代码块头
 * 共用同一套「剪贴板优先，超长/失败走导出」逻辑。
 *
 * [export] = 文本超长或剪贴板失败；[copied] = 刚复制成功（可短暂显示对勾）；
 * [invoke] 就是按钮要执行的动作。
 */
internal class FullTextCopyState(
    val export: Boolean,
    val copied: Boolean,
    val busy: Boolean,
    val label: String,
    val invoke: () -> Unit,
)

/** Binder carries only small text or a content URI, never a megabyte log. */
internal fun copyOrExportText(context: Context, source: String): FullTextActionResult {
    if (source.length > CLIPBOARD_TEXT_LIMIT) return FullTextActionResult.ExportRequired
    val clipboard = context.getSystemService(ClipboardManager::class.java)
        ?: return FullTextActionResult.ExportRequired
    return runCatching {
        clipboard.setPrimaryClip(ClipData.newPlainText("HAPI", source))
    }.fold(
        onSuccess = { FullTextActionResult.Copied },
        onFailure = { FullTextActionResult.ExportRequired },
    )
}

/** Write a UTF-8 export and launch Android's sharesheet with a content URI. */
internal suspend fun exportFullText(context: Context, source: String) {
    val file = withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir, "text-exports").apply { mkdirs() }
        directory.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000 }
            ?.forEach { it.delete() }
        File.createTempFile("hapi-", ".txt", directory).apply {
            writeText(source, Charsets.UTF_8)
        }
    }
    val uri = FileProvider.getUriForFile(context, context.packageName + ".attachments", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri("HAPI", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, null))
}

/**
 * The ACTION_SEND intent for a text: inline up to [CLIPBOARD_TEXT_LIMIT], as a
 * UTF-8 file beyond it (Binder cannot carry a megabyte extra).
 */
internal suspend fun textShareIntent(context: Context, text: String): Intent =
    if (text.length > CLIPBOARD_TEXT_LIMIT) {
        textFileSendIntent(context, text)
    } else {
        Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
    }

/** ACTION_SEND of [source] as a UTF-8 file in the app's text-export cache. */
private suspend fun textFileSendIntent(context: Context, source: String): Intent {
    val file = withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir, "text-exports").apply { mkdirs() }
        directory.listFiles()
            ?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000 }
            ?.forEach { it.delete() }
        File.createTempFile("hapi-", ".txt", directory).apply { writeText(source, Charsets.UTF_8) }
    }
    val uri = FileProvider.getUriForFile(context, context.packageName + ".attachments", file)
    return Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri("HAPI", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

/**
 * 复制文本的状态机。[revertAfterMs] 非空时，复制成功后过这么久退回未复制态
 * （网页/iOS 的瞬时对勾）；null 则一直保持「已复制」直到文本变化。
 */
@Composable
internal fun rememberFullTextCopy(source: String, revertAfterMs: Long? = null): FullTextCopyState {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var copyFailed by remember(source) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var copied by remember(source) { mutableStateOf(false) }
    var failed by remember(source) { mutableStateOf(false) }
    val export = source.length > CLIPBOARD_TEXT_LIMIT || copyFailed
    if (revertAfterMs != null && copied) {
        LaunchedEffect(Unit) {
            delay(revertAfterMs)
            copied = false
        }
    }
    val action: () -> Unit = {
        if (TapProbe.enabled) TapProbe.record("FIRE codecopy len=${source.length}")
        if (!export) {
            val result = copyOrExportText(context, source)
            copyFailed = result == FullTextActionResult.ExportRequired
            copied = result == FullTextActionResult.Copied
        } else {
            busy = true
            scope.launch {
                try {
                    exportFullText(context, source)
                    failed = false
                } catch (cancel: kotlinx.coroutines.CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    failed = true
                } finally {
                    busy = false
                }
            }
        }
    }
    val label = stringResource(
        when {
            failed -> R.string.chat_export_retry
            export -> R.string.chat_export_full_content
            copied -> R.string.chat_content_copied
            else -> R.string.chat_copy_full_content
        },
    )
    return FullTextCopyState(export = export, copied = copied, busy = busy, label = label, invoke = action)
}

/** [rememberFullTextCopy] 的图标：复制 / 对勾 / 分享，复制成功时用主色。 */
@Composable
internal fun FullTextCopyIcon(
    state: FullTextCopyState,
    size: Dp,
    contentDescription: String? = state.label,
) {
    val iconModifier = Modifier.size(size)
    val tint = if (state.copied && !state.export) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    when {
        state.export -> Icon(Icons.Default.Share, contentDescription, iconModifier, tint = tint)
        state.copied -> Icon(Icons.Default.Check, contentDescription, iconModifier, tint = tint)
        else -> Icon(painterResource(R.drawable.ic_content_copy), contentDescription, iconModifier, tint = tint)
    }
}

/** Binder carries only small text or a content URI, never a megabyte log. */
@Composable
internal fun FullTextAction(source: String, compact: Boolean = false) {
    val state = rememberFullTextCopy(source)
    if (compact) {
        // Compact artwork, not a smaller touch target. Keep all states the
        // same size so copying/exporting never changes the code header layout.
        IconButton(
            enabled = !state.busy,
            onClick = state.invoke,
            modifier = Modifier.size(48.dp),
        ) {
            // V2.1：28dp 迷你玻璃胶囊，触点仍是 48dp。
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)),
                contentAlignment = androidx.compose.ui.Alignment.Center,
            ) {
                FullTextCopyIcon(state, 16.dp)
            }
        }
    } else {
        TextButton(enabled = !state.busy, onClick = state.invoke) { Text(state.label) }
    }
}
