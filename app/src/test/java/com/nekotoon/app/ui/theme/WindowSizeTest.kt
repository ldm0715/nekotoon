package com.nekotoon.app.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 窗口宽度分档。
 *
 * 阈值是整套宽屏适配的根 —— 差 1dp 就会让某个尺寸的机器落错档，而表现只是
 * 「布局和别的同尺寸设备不一样」，很难自查。所以边界值一个不落地钉住。
 */
class WindowSizeTest {

    @Test
    fun windowBreakpoints() {
        assertEquals(WindowWidth.COMPACT, windowWidthOf(0))
        assertEquals(WindowWidth.COMPACT, windowWidthOf(599))
        assertEquals(WindowWidth.MEDIUM, windowWidthOf(600))
        assertEquals(WindowWidth.MEDIUM, windowWidthOf(711))
        assertEquals(WindowWidth.MEDIUM, windowWidthOf(839))
        assertEquals(WindowWidth.EXPANDED, windowWidthOf(840))
        assertEquals(WindowWidth.EXPANDED, windowWidthOf(1280))
    }

    @Test
    fun shortPhoneWindowsKeepLegacyBreakpoints() {
        assertEquals(WindowWidth.COMPACT, windowWidthOf(800, 411))
        assertEquals(WindowWidth.COMPACT, windowWidthOf(839, 479))
        assertEquals(WindowWidth.MEDIUM, windowWidthOf(800, 480))
        assertEquals(WindowWidth.EXPANDED, windowWidthOf(914, 411))
    }
}
