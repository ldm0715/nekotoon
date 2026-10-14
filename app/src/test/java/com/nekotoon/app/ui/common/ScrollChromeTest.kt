package com.nekotoon.app.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 底栏「随滚动收起」的累计与门限。
 *
 * 符号约定：`consumed.y` **负值 = 往下读**（内容往上走），正值 = 往回看。
 */
class ScrollChromeTest {

    private val threshold = 100f

    @Test
    fun `同一方向累计 不够阈值就不动`() {
        val step = stepChromeScroll(accumulated = 40f, delta = 30f, threshold = threshold)
        assertEquals(70f, step.accumulated, TOLERANCE)
        assertNull(step.hidden)
    }

    @Test
    fun `往下读够阈值就收起来`() {
        val step = stepChromeScroll(accumulated = -60f, delta = -50f, threshold = threshold)
        assertEquals(0f, step.accumulated, TOLERANCE)
        assertEquals(true, step.hidden)
    }

    @Test
    fun `往回看够阈值就显示出来`() {
        val step = stepChromeScroll(accumulated = 60f, delta = 50f, threshold = threshold)
        assertEquals(0f, step.accumulated, TOLERANCE)
        assertEquals(false, step.hidden)
    }

    /** 方向一反**清零重来**，不是反着减 —— 否则来回晃两下就把阈值凑够了。 */
    @Test
    fun `方向反了从这一次重新开始`() {
        val step = stepChromeScroll(accumulated = -80f, delta = 50f, threshold = threshold)
        assertEquals(50f, step.accumulated, TOLERANCE)
        assertNull(step.hidden)
    }

    @Test
    fun `来回小幅晃动永远凑不够阈值`() {
        var acc = 0f
        repeat(6) {
            val down = stepChromeScroll(acc, -60f, threshold)
            assertNull(down.hidden)
            val up = stepChromeScroll(down.accumulated, 55f, threshold)
            assertNull(up.hidden)
            acc = up.accumulated
        }
    }

    /** 切换后累计归零，紧接着再滚一点点不该又切一次。 */
    @Test
    fun `切换之后不会连着切第二次`() {
        val first = stepChromeScroll(accumulated = 0f, delta = -120f, threshold = threshold)
        assertEquals(true, first.hidden)

        val second = stepChromeScroll(first.accumulated, -10f, threshold)
        assertNull(second.hidden)
    }

    @Test
    fun `没真的滚动就不动`() {
        val step = stepChromeScroll(accumulated = -40f, delta = 0f, threshold = threshold)
        assertEquals(-40f, step.accumulated, TOLERANCE)
        assertNull(step.hidden)
    }

    private companion object {
        const val TOLERANCE = 1e-4f
    }
}
