package com.wnacgreader.app.data.download

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * `DownloadScheduler.pump` 的挑选逻辑。
 *
 * 并发控制全靠这个函数，而它错起来是**静默**的 —— 挑多了就是偷偷多发请求，
 * 挑少了是队列卡住不动，两个都不会报错。所以边界都在这里钉死。
 */
class DownloadQueueTest {

    @Test
    fun `空位足够时按顺序全取`() {
        val picked = pickToStart(queued = listOf(1L, 2L), inFlight = emptySet(), max = 2)
        assertEquals(listOf(1L, 2L), picked)
    }

    @Test
    fun `空位不够时只取前几个`() {
        // queued 已经是「先加进来的在前」的顺序，截断要保住这个顺序
        val picked = pickToStart(queued = listOf(7L, 8L, 9L), inFlight = emptySet(), max = 2)
        assertEquals(listOf(7L, 8L), picked)
    }

    @Test
    fun `坑位被占满时一个都不取`() {
        val picked = pickToStart(queued = listOf(1L, 2L), inFlight = setOf(5L, 6L), max = 2)
        assertEquals(emptyList<Long>(), picked)
    }

    @Test
    fun `占用的坑比上限还多时也只返回空`() {
        // 理论上不该发生（软上限会瞬时超额），但不能因此算出负数空位去越界取
        val picked = pickToStart(queued = listOf(1L, 2L), inFlight = setOf(5L, 6L, 7L), max = 2)
        assertEquals(emptyList<Long>(), picked)
    }

    @Test
    fun `空位按 inFlight 的个数算而不是按它出现在 queued 里的次数算`() {
        // 正在跑的書状态已经不是 QUEUED 了，queued 里根本没有它 ——
        // 但它照样占着坑。按「queued 里还剩几条」算会超额。
        //
        // 这里 max = 2、inFlight 有一本（99 不在 queued 里），所以只剩 1 个空位。
        val picked = pickToStart(queued = listOf(1L, 2L, 3L), inFlight = setOf(99L), max = 2)
        assertEquals(listOf(1L), picked)
    }

    @Test
    fun `已经在飞的 aid 会被跳过`() {
        // 「全部暂停」再「全部开始」这类操作会让 DB 先于内存状态变化，
        // 同一个 aid 可能既在 queued 里又在 inFlight 里。
        // 它在 queued 里出现不该让它多占一个空位，但自己要被跳过。
        val picked = pickToStart(queued = listOf(1L, 2L, 3L), inFlight = setOf(1L), max = 3)
        assertEquals(listOf(2L, 3L), picked)
    }

    @Test
    fun `跳过在飞的 aid 之后仍受空位约束`() {
        val picked = pickToStart(queued = listOf(1L, 2L, 3L), inFlight = setOf(1L, 2L), max = 3)
        assertEquals(listOf(3L), picked)
    }

    @Test
    fun `max 为零时一个都不取`() {
        val picked = pickToStart(queued = listOf(1L, 2L), inFlight = emptySet(), max = 0)
        assertEquals(emptyList<Long>(), picked)
    }

    @Test
    fun `队列为空时返回空`() {
        val picked = pickToStart(queued = emptyList(), inFlight = emptySet(), max = 2)
        assertEquals(emptyList<Long>(), picked)
    }
}
