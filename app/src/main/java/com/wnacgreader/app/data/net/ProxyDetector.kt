package com.wnacgreader.app.data.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/**
 * 一次代理检测的结果。
 *
 * [checked] 为 `false` 表示**这次没测出来**（系统服务拿不到、或者调用抛了异常），
 * 而不是「测出来没开代理」—— 两者在 [ProxyStatus.detected] 里刻意分开。
 */
data class ProxyStatus(
    val checked: Boolean,
    val vpn: Boolean,
    val httpProxy: Boolean,
) {
    /**
     * 检测成功**并且**任一信号命中。
     *
     * ⚠️ `checked = false` **不算命中**。这是有意的 fail-safe 方向：读不到系统状态时
     * 按「没开代理」处理，门禁照常提醒。极端情况下会多弹一次，
     * 但安全层不会被**静默**绕过 —— 静默绕过才是这个功能唯一不能接受的失败方式。
     */
    val detected: Boolean get() = checked && (vpn || httpProxy)
}

/** 全部信号都空。检测失败时也用它（此时 [ProxyStatus.checked] 为 false）。 */
private val NOT_DETECTED = ProxyStatus(checked = false, vpn = false, httpProxy = false)

/**
 * 启动门禁要不要拦。抽成**纯函数**是为了能单测 ——
 * 这一个表达式就是整个功能全部的安全语义，值得钉死（见 `ProxyStatusTest`）。
 */
fun shouldWarn(enabled: Boolean, status: ProxyStatus): Boolean = enabled && !status.detected

/**
 * 看系统当前有没有开代理 / VPN。
 *
 * ## 只能看到两类信号，这是 Android 的限制
 *
 * | 信号 | 取法 | 覆盖什么 |
 * |---|---|---|
 * | VPN 通道 | `hasTransport(TRANSPORT_VPN)` | Clash / v2rayNG / Surge 这类**本地 VPN 代理** |
 * | HTTP 代理 | `LinkProperties.httpProxy.host` | 系统 / WiFi 里手动设的代理 |
 *
 * 用 iptables 之类**在应用外**转发、既不建 VPN 也不设 HTTP 代理的工具，
 * 应用内部**检测不到** —— 没有任何 API 能问出「我的流量被谁转发了」。
 * 这是设计边界，不是漏做；文档和界面文案都不该暗示它比实际更能保证什么。
 *
 * ## 两个实现细节
 *
 * - **遍历 `allNetworks` 而不是只看 `activeNetwork`**：VPN 刚建立的那一瞬间
 *   activeNetwork 还没切过去，只看它会有个真空窗，恰好是用户按下「打开代理」
 *   之后立刻启动应用的那一下。
 * - **会走 binder**，不要在组合期或主线程直接调。调用方负责
 *   `withContext(Dispatchers.IO)`（见 `ui/proxy/ProxyGate.kt`）。
 */
fun detectProxy(context: Context): ProxyStatus = runCatching {
    val manager = context.getSystemService(ConnectivityManager::class.java)
        ?: return@runCatching NOT_DETECTED

    // ⚠️ `allNetworks` 在 API 31 起标了 deprecated（AOSP 建议改用
    // `getNetworkCapabilities(Network)` 或回调注册）—— 这里**明知而故犯**：
    // 被 deprecated 的是「枚举网络」这件事，而枚举正是我们要的。
    // 只看 activeNetwork 会漏掉 VPN 刚建立、默认路由还没切过去的那一小段，
    // 而那恰好是「开完代理马上启动应用」这个最常见的路径。
    @Suppress("DEPRECATION")
    val vpn = manager.allNetworks.any { network ->
        manager.getNetworkCapabilities(network)
            ?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
    }

    val httpProxy = manager.getLinkProperties(manager.activeNetwork)
        ?.httpProxy
        ?.host != null

    ProxyStatus(checked = true, vpn = vpn, httpProxy = httpProxy)
}.getOrElse { NOT_DETECTED }
