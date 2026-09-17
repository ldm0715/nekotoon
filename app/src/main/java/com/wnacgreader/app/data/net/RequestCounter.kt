package com.wnacgreader.app.data.net

import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import okhttp3.Interceptor
import okhttp3.Response

/**
 * 只记数、不改行为的请求计数器。
 *
 * 存在的理由：本项目所有限流参数此前都是**估**出来的，改动有没有效果只能靠感觉。
 * 有了它，「读同一本书两次，第二次图片请求数≈0」这类结论就是**读出来的**，
 * 不是推出来的。
 *
 * 按 `用途 + host` 分桶，例如 `image img5.qy0.ru`、`download t4.wnacg.download`、
 * `api api.wnacgapp1.date`。每累计 [DUMP_EVERY] 个请求往 logcat 打一行汇总
 * （tag `ReqCount`），过滤这个 tag 就能看到当前会话的分布。
 *
 * 刻意**不落盘、不做 UI**：它是个观测工具，进程重启就从零开始。
 */
object RequestCounter {

    /** 每累计这么多请求打一行汇总。 */
    private const val DUMP_EVERY = 50

    private const val TAG = "ReqCount"

    private val buckets = ConcurrentHashMap<String, AtomicInteger>()
    private val total = AtomicInteger()

    /**
     * 给某个用途装一个计数拦截器。**放在拦截器链最外层**（最先 add），
     * 这样被限速拦截器挡住的请求也算得到 —— 我们关心的正是「一共发起了多少」。
     */
    fun interceptor(bucket: String): Interceptor = Interceptor { chain ->
        val request = chain.request()
        record("$bucket ${request.url.host}")
        chain.proceed(request)
    }

    private fun record(key: String) {
        buckets.computeIfAbsent(key) { AtomicInteger() }.incrementAndGet()
        // 每个返回值都是唯一的，所以下面这个判断只会由一个线程命中一次
        val n = total.incrementAndGet()
        if (n % DUMP_EVERY == 0) dump()
    }

    /** 把当前分布打进 logcat。任何时候都可以手动调。 */
    fun dump() {
        val snapshot = buckets.entries
            .sortedByDescending { it.value.get() }
            .joinToString("\n") { "  ${it.value.get()}\t${it.key}" }
        Log.i(TAG, "累计 ${total.get()} 个请求：\n$snapshot")
    }

    /** 当前总数，给测试或调试用。 */
    fun total(): Int = total.get()

    /** 当前分布，给测试或调试用。 */
    fun snapshot(): Map<String, Int> = buckets.mapValues { it.value.get() }
}
