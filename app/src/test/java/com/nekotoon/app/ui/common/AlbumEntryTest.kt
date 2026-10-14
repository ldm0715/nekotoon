package com.nekotoon.app.ui.common

import com.nekotoon.app.ui.theme.Motion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 入场时间轴按行号切窗。期望值全部由 `Motion.EntryStagger` 推出来、不写死 ——
 * 调那三个常量时这份跟着走。
 */
class AlbumEntryTest {

    private val total = Motion.EntryStagger.TotalMillis.toFloat()
    private val item = Motion.EntryStagger.ItemMillis
    private val step = Motion.EntryStagger.RowStepMillis
    private val cap = Motion.EntryStagger.MaxRowSteps

    @Test
    fun `时间轴起步时每一项都还在起点`() {
        for (row in 0..cap + 4) {
            assertEquals(0f, entryProgress(0f, row), TOLERANCE)
        }
    }

    @Test
    fun `时间轴走完时每一项都已就位`() {
        for (row in 0..cap + 4) {
            assertEquals(1f, entryProgress(1f, row), TOLERANCE)
        }
    }

    @Test
    fun `第一行在自己的时长内就走完 之后不再变`() {
        assertEquals(0.5f, entryProgress(item / 2f / total, 0), TOLERANCE)
        assertEquals(1f, entryProgress(item / total, 0), TOLERANCE)
        // 剩余的时间轴不该把已经落位的项再推回去
        assertEquals(1f, entryProgress(0.8f, 0), TOLERANCE)
    }

    @Test
    fun `每一行按行号往后错开一步`() {
        val start = step * 3f
        assertEquals(0f, entryProgress(start / total, 3), TOLERANCE)
        assertEquals(0.5f, entryProgress((start + item / 2f) / total, 3), TOLERANCE)
        assertEquals(1f, entryProgress((start + item) / total, 3), TOLERANCE)
    }

    @Test
    fun `超过封顶行数的行不再往后排`() {
        for (t in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
            assertEquals(entryProgress(t, cap), entryProgress(t, cap + 7), TOLERANCE)
        }
    }

    @Test
    fun `同一时刻行号越大进度越小`() {
        val t = 0.4f
        for (row in 0 until cap + 4) {
            assertTrue(
                "row $row 应当不晚于 row ${row + 1}",
                entryProgress(t, row) >= entryProgress(t, row + 1) - TOLERANCE,
            )
        }
    }

    private companion object {
        const val TOLERANCE = 1e-4f
    }
}
