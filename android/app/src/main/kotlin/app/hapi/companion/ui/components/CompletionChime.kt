package app.hapi.companion.ui.components

import android.media.AudioManager
import android.media.ToneGenerator
import android.util.Log

/**
 * 回合完成提示音：一个短促的双音（"哔-哔"），用的是系统自带音色
 * （ToneGenerator.TONE_PROP_ACK），不需要打包任何音频资源，也不依赖
 * 通知渠道 —— 就是个即时的、轻量的「哦，说完了」信号。
 *
 * 刻意不用语音播报承担这个职责：语音会打断读屏正在读的内容，而提示音
 * 与朗读通道（STREAM_MUSIC 里的音效流）互不阻塞。设置里可以关掉；
 * 关掉后由调用方退化为 announceForAccessibility 的轻量语音提示。
 */
object CompletionChime {

    private const val TAG = "CompletionChime"

    /** 音量 0–100，取中档偏上：要听得见，但不刺耳。 */
    private const val VOLUME = 65

    /** 发送音更轻：只是个「发出去了」的点。 */
    private const val SEND_VOLUME = 45

    /** 音色时长（毫秒）；TONE_PROP_ACK 本身就是 ~200ms 的双音。 */
    private const val TONE_DURATION_MS = 200

    fun play() {
        playTone(ToneGenerator.TONE_PROP_ACK, VOLUME)
    }

    /**
     * 发送提示音：比完成提示音更短更轻的一个音（TONE_PROP_BEEP），
     * 让「消息已发出」有一个即时、不打扰的反馈。
     */
    fun playSend() {
        playTone(ToneGenerator.TONE_PROP_BEEP, SEND_VOLUME)
    }

    private fun playTone(toneType: Int, volume: Int) {
        try {
            val tone = ToneGenerator(AudioManager.STREAM_MUSIC, volume)
            tone.startTone(toneType, TONE_DURATION_MS)
            // ToneGenerator 占用音频资源，播完就还回去；startTone 是异步的，
            // 留足一倍时长的余量再 release。
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                try {
                    tone.release()
                } catch (_: IllegalStateException) {
                    // 已被系统回收，忽略。
                }
            }, TONE_DURATION_MS * 2L)
        } catch (e: RuntimeException) {
            // 创建失败（极端音频资源紧张）只影响提示音本身，静默降级。
            Log.w(TAG, "tone generator unavailable", e)
        }
    }
}
