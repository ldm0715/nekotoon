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
    fun `两档的边界`() {
        assertEquals(WindowWidth.COMPACT, windowWidthOf(0))
        assertEquals(WindowWidth.COMPACT, windowWidthOf(839))
        assertEquals(WindowWidth.EXPANDED, windowWidthOf(840))
        // 10 寸横屏的典型值，落在 expanded。
        assertEquals(WindowWidth.EXPANDED, windowWidthOf(1280))
        // ⚠️ 平板**竖持**（约 711~800dp）落回 COMPACT —— 竖着拿的平板走手机那套显示，
        //    不给它单独一档。这条是产品决定，改之前先确认。
        assertEquals(WindowWidth.COMPACT, windowWidthOf(711))
        assertEquals(WindowWidth.COMPACT, windowWidthOf(800))
    }

    // 网格 / 列表的列数不在这里 —— 它们按可用宽度自适应（`GridCells.Adaptive` /
    // `listColumns`），与导航分档解耦，所以没有「按档取列数」这条测试。
}
