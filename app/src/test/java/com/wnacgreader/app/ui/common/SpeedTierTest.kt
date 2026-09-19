package com.wnacgreader.app.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 测速三档的落档。
 *
 * 边界（正好 300 / 正好 800）是最容易写反的地方 —— `<` 还是 `<=` 决定了一个
 * 卡在临界值上的线路显示成绿色还是橙色。这两个数是**估的**（没有实测数据支撑，
 * 见常量上的注释），将来调了值，这个文件也要跟着改。
 */
class SpeedTierTest {

    @Test
    fun `没测过的不属于任何一档`() {
        // 「未测速」不是"慢"。给它一个颜色等于陈述一个我们并不掌握的事实。
        assertNull(speedTierOf(null))
    }

    @Test
    fun `300 以下是快`() {
        assertEquals(SpeedTier.FAST, speedTierOf(0))
        assertEquals(SpeedTier.FAST, speedTierOf(120))
        assertEquals(SpeedTier.FAST, speedTierOf(299))
    }

    @Test
    fun `正好 300 归中档`() {
        // 边界归上一档：300 本身已经算"不是立刻"了
        assertEquals(SpeedTier.MEDIUM, speedTierOf(300))
    }

    @Test
    fun `300 到 800 之间是中`() {
        assertEquals(SpeedTier.MEDIUM, speedTierOf(301))
        assertEquals(SpeedTier.MEDIUM, speedTierOf(550))
        assertEquals(SpeedTier.MEDIUM, speedTierOf(799))
    }

    @Test
    fun `正好 800 归慢档`() {
        assertEquals(SpeedTier.SLOW, speedTierOf(800))
    }

    @Test
    fun `800 以上是慢`() {
        assertEquals(SpeedTier.SLOW, speedTierOf(801))
        // 探测超时是 5s，所以 4999 是能测出来的最差值
        assertEquals(SpeedTier.SLOW, speedTierOf(4999))
    }
}
