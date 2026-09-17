package com.wnacgreader.app.data.net

/**
 * 单页失败后的重试等待 —— 官方 `doPage`（`office/wnacg.js` Fn #22176）的退避公式。
 *
 * 官方反汇编（偏移 `0x00000d16`–`0x00000d5f`）：
 *
 * ```
 * d4f: Math.min(attempt - 1, 4)
 * d55: Math.pow(2, …)
 * d5b: 2000 * …
 * d5f: Math.min(30000, …)
 * ```
 *
 * 三个常量在函数序言一次载入：`r51 = 2000`、`r50 = 30000`、`r55 = 4`。
 * `Math.pow` 的底数是寄存器 `r4` —— 已核实整个函数里对它的写入只有
 * `LoadConstUInt8: Reg8 4, UInt8 2` 一次，且此后从未覆盖，所以底数是 **2**。
 *
 * ```text
 * delay = min(30000, 2000 × 2^min(attempt-1, 4))
 * ```
 *
 * | attempt | 1 | 2 | 3 | 4 | 5 | 6+ |
 * |---|---|---|---|---|---|---|
 * | 等待 | 2s | 4s | 8s | 16s | 30s | 30s |
 *
 * 官方**没有尝试次数上限** —— 退到 30s 之后就一直以 30s 间隔重试，
 * 直到成功或被取消。所以这个公式只算等待，不管上限。
 *
 * 用整数移位而不是 `Math.pow`：指数被 `min(…, 4)` 夹在 0–4，移位是精确的，
 * 也免得引入浮点。
 */
object RetryBackoff {

    /** 首次重试的等待。 */
    const val BASE_MILLIS = 2_000L

    /** 等待上限。官方 `r50`。 */
    const val MAX_MILLIS = 30_000L

    /** 指数上限。官方 `r55`。 */
    private const val MAX_SHIFT = 4

    /**
     * 第 [attempt] 次重试（**从 1 起**）应等待的毫秒数。
     *
     * @param attempt 1 = 第一次重试。小于 1 按 1 处理，避免负数移位。
     */
    fun delayMillis(attempt: Int): Long {
        val shift = (attempt - 1).coerceIn(0, MAX_SHIFT)
        return minOf(BASE_MILLIS shl shift, MAX_MILLIS)
    }
}
