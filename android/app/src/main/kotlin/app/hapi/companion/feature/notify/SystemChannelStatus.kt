package app.hapi.companion.feature.notify

import android.app.NotificationManager

/** 系统渠道的三种状态：开 / 关 / 还不存在。 */
internal enum class ChannelStatus { ON, OFF, MISSING }

/** 渠道重要性，映射到设置页的中文/英文/俄文标签。 */
internal enum class ChannelImportance { HIGH, DEFAULT, LOW, MIN, UNKNOWN }

internal data class SystemChannelState(
    val status: ChannelStatus,
    val importance: ChannelImportance = ChannelImportance.UNKNOWN,
) {
    val enabled: Boolean get() = status == ChannelStatus.ON
}

/**
 * 系统渠道状态判定（2026-11-25，纯逻辑，方便单测）。
 *
 * App 里的开关只是第一道门；系统里把某条渠道关掉，通知照样不响。设置页
 * 每一行都要如实显示系统侧的状态，用户点过去能直接改。
 */
internal object SystemChannelStatusLogic {

    /**
     * @param appEnabled 系统里「App 的通知」总闸
     * @param importance 系统渠道的重要性；null = 渠道还没建出来
     */
    fun from(appEnabled: Boolean, importance: Int?): SystemChannelState {
        // App 总闸关掉时，渠道存不存在都不可用——统一显示「已关闭」，
        // 不要让用户看到「未创建」再点进去发现另一层开关也关着。
        if (!appEnabled) return SystemChannelState(ChannelStatus.OFF)
        if (importance == null) return SystemChannelState(ChannelStatus.MISSING)
        if (importance == NotificationManager.IMPORTANCE_NONE) {
            return SystemChannelState(ChannelStatus.OFF)
        }
        return SystemChannelState(ChannelStatus.ON, rank(importance))
    }

    private fun rank(importance: Int): ChannelImportance = when (importance) {
        NotificationManager.IMPORTANCE_HIGH -> ChannelImportance.HIGH
        NotificationManager.IMPORTANCE_DEFAULT -> ChannelImportance.DEFAULT
        NotificationManager.IMPORTANCE_LOW -> ChannelImportance.LOW
        NotificationManager.IMPORTANCE_MIN -> ChannelImportance.MIN
        else -> ChannelImportance.UNKNOWN
    }
}
