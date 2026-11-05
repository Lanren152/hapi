package app.hapi.companion

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 系统分享进来的内容（2026-10-25 曹大人提：别的 App 能在系统分享里直接发给我们）。
 *
 * 只做**接收**：文本 + 若干文件。文件在入口处就抄进应用缓存，因为分享方给的
 * `content://` 授权只在这个 Activity 活着的时候有效，等用户挑完会话可能已经失效。
 */
data class SharedIntake(val text: String?, val uris: List<Uri>) {

    val isEmpty: Boolean get() = text.isNullOrBlank() && uris.isEmpty()

    companion object {
        fun read(intent: Intent?): SharedIntake? {
            if (intent == null) return null
            if (intent.action != Intent.ACTION_SEND && intent.action != Intent.ACTION_SEND_MULTIPLE) {
                return null
            }
            val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
                ?: intent.getStringExtra(Intent.EXTRA_TEXT)
            val uris = ArrayList<Uri>()
            if (intent.action == Intent.ACTION_SEND) {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let(uris::add)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.let(uris::addAll)
            }
            // 有些应用只塞 clipData（尤其是多选相册）。
            if (uris.isEmpty()) {
                intent.clipData?.let { clip ->
                    for (i in 0 until clip.itemCount) clip.getItemAt(i)?.uri?.let(uris::add)
                }
            }
            val intake = SharedIntake(
                text = text?.takeIf { it.isNotBlank() },
                uris = uris.distinct(),
            )
            return intake.takeUnless { it.isEmpty }
        }

        /**
         * 把分享进来的 Uri 抄成应用自己的缓存文件，返回 FileProvider 的 Uri。
         * 抄不动的（授权失效 / 读取失败）直接跳过，不阻断文本部分。
         */
        suspend fun stage(context: Context, uris: List<Uri>): List<Uri> = withContext(Dispatchers.IO) {
            uris.mapNotNull { uri ->
                runCatching {
                    val dir = File(context.cacheDir, "attachments").apply { mkdirs() }
                    val name = displayName(context, uri) ?: "shared-${System.currentTimeMillis()}"
                    val target = File(dir, name.replace(Regex("[/\\\\]"), "_"))
                    val stream = context.contentResolver.openInputStream(uri)
                        ?: return@runCatching null
                    stream.use { input -> target.outputStream().use { input.copyTo(it) } }
                    FileProvider.getUriForFile(context, "${context.packageName}.attachments", target)
                }.getOrNull()
            }
        }

        private fun displayName(context: Context, uri: Uri): String? = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (!cursor.moveToFirst()) return@use null
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) cursor.getString(index) else null
                }
        }.getOrNull()
    }
}
