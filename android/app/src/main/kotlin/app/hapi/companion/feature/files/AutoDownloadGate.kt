package app.hapi.companion.feature.files

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/**
 * 自动下载的网络闸（2026-12-10）。
 *
 * [wifiOnly] 打开时只在**不计费**的网络上自动下（Wi-Fi / 以太网 / 电脑共享的
 * 热点都算）；移动数据下留着手动按钮。拿不到网络信息时按不允许处理，
 * 宁可少下一份，不在用户不知情时吃流量。
 */
internal fun autoDownloadAllowed(context: Context, wifiOnly: Boolean): Boolean {
    if (!wifiOnly) return true
    val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return false
    val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
    if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
    return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
}
