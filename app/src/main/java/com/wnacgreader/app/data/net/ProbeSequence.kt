package com.wnacgreader.app.data.net

import kotlinx.coroutines.delay

/**
 * 两次探测之间的间隔。**接口线路和图片域名共用这一个值。**
 *
 * ## 为什么需要它
 *
 * 一轮测速会连着打一串请求（接口约 7 个 `app_config`，图片按域名个数），
 * 而且走的是 [HttpClients.probe] —— 那个 client **刻意不挂 `ThrottleInterceptor`**
 * （挂了会把排队时间算进 RTT，`phase-5` 那次踩过）。于是这串是全 App 请求最密的动作，
 * 却恰好绕开了应用唯一的限速网。用户实测「测速完必触发 429」，这里补上间隔。
 *
 * 1.2s 是**估的**：接口一轮从 ~7s 拉到 ~15s，图片一轮 ~7s，都还能接受。
 * 真值无从查证 —— 服务端的阈值不在 APK 里（`docs/rate-limit.md` §5）。
 */
private const val PROBE_GAP_MILLIS = 1_200L

/**
 * 串行跑一串探测：**一条测完再测下一条，两条之间固定留 [PROBE_GAP_MILLIS]**。
 *
 * ## 为什么接口线路和图片域名共用这一套
 *
 * 它们的形态**完全一样** —— 同一个探测 client、同样绕开限速器、同样一条接一条。
 * 一开始我把这两段各写了一遍，结果就是「只给接口加了间隔、图片忘了」：
 * 分开写迟早只有一边被改到。合并之后**加间隔、改间隔、加取消语义都只有一处**。
 *
 * ## 串行是**正确性**要求，不是保守
 *
 * 几条线路从同一个出口并发打出去会互相抢带宽，量到的 RTT 里混进排队时间 ——
 * 横向量出来的快慢**不可比**。这个坑项目踩过一次
 * （`phase-5-line-pinning-and-image-domains.md`：7 条线路抢 4 个 permit，
 * 后 3 条把排队时间算进了 RTT，「最快线路」有相当概率是随机的）。
 *
 * ## 取消
 *
 * 普通 `for` 循环，所以在 `delay` 和 `action` 的挂起点上是可取消的 ——
 * 用户退出页面就停。⚠️ 但**正在飞的那个请求打断不了**（探测是阻塞式 OkHttp 包在
 * `withContext(IO)` 里），取消只能让它**不再往下走**。单条最多等 5s 超时。
 *
 * @param action 测一条。返回值会被收集起来（返回 `null` 表示这条没测出来，但仍然
 *   会回调 [onResult]，调用方自己决定怎么记）。
 * @param onStart 开始测某一条之前。接口那边用它点亮那一行的转圈。
 * @param onResult 某一条出结果之后（失败的也会回调）。
 */
internal suspend fun <T, R> probeSequentially(
    items: List<T>,
    action: suspend (T) -> R?,
    onStart: suspend (T) -> Unit = {},
    onResult: suspend (T, R?) -> Unit = { _, _ -> },
): List<R> {
    val results = mutableListOf<R>()
    items.forEachIndexed { index, item ->
        // 第一条不等 —— 用户点了 ↻ 之后让第一个请求立刻出去，反馈才不会显得迟钝
        if (index > 0) delay(PROBE_GAP_MILLIS)
        onStart(item)
        val result = action(item)
        if (result != null) results += result
        onResult(item, result)
    }
    return results
}
