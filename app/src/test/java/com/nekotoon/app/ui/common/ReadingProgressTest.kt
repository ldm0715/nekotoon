package com.nekotoon.app.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReadingProgressTest {

    @Test
    fun `话序加本话页数折成整部`() {
        // 第 12 话、20 页读到第 8 页，共 100 话 = (11 + 8/20) / 100
        assertEquals(0.114f, seriesReadProgress(12, 7, 20, 100)!!, 0.0001f)
    }

    @Test
    fun `最后一话读到最后是满进度`() {
        assertEquals(1f, seriesReadProgress(100, 19, 20, 100)!!, 0.0001f)
    }

    @Test
    fun `本话页码未知时等价于话序比总话数`() {
        assertEquals(0.12f, seriesReadProgress(12, null, null, 100)!!, 0.0001f)
        assertEquals(0.12f, seriesReadProgress(12, 7, 0, 100)!!, 0.0001f)
    }

    @Test
    fun `话序为零或总话数为零时不显示`() {
        assertNull(seriesReadProgress(0, 0, 20, 100))
        assertNull(seriesReadProgress(12, 7, 20, 0))
    }

    @Test
    fun `越界话序收在满进度`() {
        assertEquals(1f, seriesReadProgress(120, 0, 20, 100)!!, 0.0001f)
    }
}
