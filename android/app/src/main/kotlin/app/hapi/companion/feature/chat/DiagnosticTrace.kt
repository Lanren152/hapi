package app.hapi.companion.feature.chat

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 临时诊断探针（2026-10-23）：把「列表内容变化 / 视口位置」逐步记下来，
 * 用来抓「上滑闪跳」到底是谁动的手。
 *
 * 只在内存里攒一小段再落盘，平时开销可以忽略；文件封顶 1MB，超了就丢弃旧的。
 * 定位完这一版会删掉。
 */
object DiagnosticTrace {
    private const val MAX_BYTES = 1_000_000L
    private const val FLUSH_EVERY = 40

    private val lock = Any()
    private val pending = ArrayList<String>(FLUSH_EVERY)
    private var file: File? = null
    private val clock = SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT)

    fun install(context: Context) {
        synchronized(lock) {
            if (file != null) return
            val dir = File(context.filesDir, "diagnostics").apply { mkdirs() }
            val target = File(dir, "scroll.log")
            if (target.length() > MAX_BYTES) target.delete()
            file = target
            pending += "${clock.format(Date())} [boot] ===== app start ====="
            flushLocked()
        }
    }

    fun log(tag: String, message: String) {
        val line = "${clock.format(Date())} [$tag] $message"
        synchronized(lock) {
            pending += line
            if (pending.size >= FLUSH_EVERY) flushLocked()
        }
    }

    fun flush() = synchronized(lock) { flushLocked() }

    fun currentFile(): File? = synchronized(lock) { flushLocked(); file }

    private fun flushLocked() {
        val target = file ?: return
        if (pending.isEmpty()) return
        runCatching {
            if (target.length() > MAX_BYTES) target.writeText("")
            target.appendText(pending.joinToString("\n", postfix = "\n"))
        }
        pending.clear()
    }
}
