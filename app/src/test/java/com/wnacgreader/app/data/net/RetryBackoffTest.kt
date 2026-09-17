package com.wnacgreader.app.data.net

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 官方 `doPage` 的退避时刻表（`office/work/wnacg.js` Fn #22176）。
 *
 * 期望值就是官方公式 `min(30000, 2000 × 2^min(attempt-1, 4))` 本身 ——
 * 这里钉的是**它被实现成了什么**，防止有人「顺手」改成别的曲线。
 */
class RetryBackoffTest {

    @Test
    fun `前四次逐级翻倍`() {
        assertEquals(2_000L, RetryBackoff.delayMillis(1))
        assertEquals(4_000L, RetryBackoff.delayMillis(2))
        assertEquals(8_000L, RetryBackoff.delayMillis(3))
        assertEquals(16_000L, RetryBackoff.delayMillis(4))
    }

    @Test
    fun `第五次起被 30000 封顶`() {
        // 第 5 次理论值是 2000 × 2^4 = 32000，被 MAX 截到 30000
        assertEquals(30_000L, RetryBackoff.delayMillis(5))
        assertEquals(30_000L, RetryBackoff.delayMillis(6))
        assertEquals(30_000L, RetryBackoff.delayMillis(50))
    }

    @Test
    fun `指数被夹在 4 所以不会溢出`() {
        // 没有这个夹子的话 attempt=33 就会移位溢出成负数
        assertEquals(30_000L, RetryBackoff.delayMillis(1_000_000))
    }

    @Test
    fun `非法 attempt 退回首次重试的值`() {
        assertEquals(2_000L, RetryBackoff.delayMillis(0))
        assertEquals(2_000L, RetryBackoff.delayMillis(-5))
    }
}
