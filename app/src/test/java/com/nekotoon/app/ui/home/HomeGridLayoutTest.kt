package com.nekotoon.app.ui.home

import androidx.compose.ui.unit.dp
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.ui.common.tabletHeroHeight
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeGridLayoutTest {

    @Test
    fun homeGridColumnsMatchesPhoneFoldableAndTabletWidths() {
        // 360dp / 411dp 手机扣掉左右 32dp 页边距后可用宽度 328dp / 379dp，保底 3 列（2x3 = 6 本）
        assertEquals(3, homeGridColumns(328.dp))
        assertEquals(3, homeGridColumns(379.dp))
        // 中等宽屏（约 580dp 扣边距后 548dp）落到 4 列（2x4 = 8 本）
        assertEquals(4, homeGridColumns(548.dp))
        // 平板竖持 711dp / 横屏 720dp 限宽后可用宽度 679dp / 688dp，落到 5 列（2x5 = 10 本）
        assertEquals(5, homeGridColumns(679.dp))
        assertEquals(5, homeGridColumns(688.dp))
        // 超宽上限封顶 5 列，避免 10 本排成 6 列后第二行留空
        assertEquals(5, homeGridColumns(900.dp))
    }

    @Test
    fun immersiveHeroFollowsThePaneHeightWithinTabletBounds() {
        assertEquals(360.dp, tabletHeroHeight(480.dp))
        assertEquals(512.dp, tabletHeroHeight(800.dp))
        assertEquals(640.dp, tabletHeroHeight(1280.dp))
    }

    @Test
    fun tabletColumnsFollowThePaneInsteadOfTheWindow() {
        assertEquals(2, tabletHomeColumns(328.dp))
        assertEquals(4, tabletHomeColumns(568.dp))
        assertEquals(8, tabletHomeColumns(1168.dp))
        assertEquals(10, tabletHomeColumns(2000.dp))
    }

    @Test
    fun tabletUsesTwoRowsAndKeepsTheSelectedCoverWhenSplit() {
        val items = (1L..20L).map { AlbumBrief(id = it, title = "Book $it", cover = "") }
        val wide = tabletHomeColumns(1040.dp)
        val narrow = tabletHomeColumns(504.dp)
        assertEquals(items.take(14), tabletSectionItems(items, wide, selected = null))
        assertEquals(items.take(5) + items[13], tabletSectionItems(items, narrow, selected = 14L))
        assertEquals(items.take(6), tabletSectionItems(items, narrow, selected = 3L))
        assertEquals(items.take(6), tabletSectionItems(items, narrow, selected = 99L))
        assertEquals(items.take(14), tabletSectionItems(items, wide, selected = null))
        assertEquals(items, tabletSectionItems(items, 10, selected = null))
    }

    @Test
    fun homeGridRowsCapsAtTwoAndAvoidsEmptyRows() {
        assertEquals(0, homeGridRows(itemCount = 0, columns = 3))
        assertEquals(1, homeGridRows(itemCount = 1, columns = 3))
        assertEquals(1, homeGridRows(itemCount = 3, columns = 3))
        assertEquals(2, homeGridRows(itemCount = 4, columns = 3))
        assertEquals(2, homeGridRows(itemCount = 6, columns = 3))
        assertEquals(2, homeGridRows(itemCount = 10, columns = 3))

        // 平板 5 列下 1~5 条画 1 行，6~10 条画 2 行
        assertEquals(1, homeGridRows(itemCount = 5, columns = 5))
        assertEquals(2, homeGridRows(itemCount = 6, columns = 5))
        assertEquals(2, homeGridRows(itemCount = 10, columns = 5))
    }
}
