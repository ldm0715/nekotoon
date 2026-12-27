package com.nekotoon.app.ui.detail

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewGridTest {
    @Test
    fun phoneKeepsEightPreviewsAndOneAction() {
        for (width in listOf(328, 412, 800)) {
            val layout = previewLayout(width.dp, tablet = false, pageCount = MAX_PREVIEW_PAGES)
            assertEquals(PreviewLayout(3, 8), layout)
            assertEquals(0, layout.emptyCells)
        }
        assertEquals(1, previewLayout(328.dp, tablet = false, pageCount = 4).emptyCells)
    }

    @Test
    fun tabletUsesTheActualPaneWidthAndReservesTheLastCellForOpenAll() {
        val widths = mapOf(328 to 3, 439 to 3, 440 to 4, 568 to 5, 688 to 6, 800 to 7, 928 to 8, 1600 to 8)
        for ((width, columns) in widths) {
            val layout = previewLayout(width.dp, tablet = true, pageCount = MAX_PREVIEW_PAGES)
            assertEquals(PreviewLayout(columns, columns * 2 - 1), layout)
            assertEquals(0, layout.emptyCells)
            assertEquals(layout, previewLayout(width.dp, tablet = true, pageCount = 500))
        }
    }

    @Test
    fun shortChaptersKeepTheSameColumnWidthWithoutExtraRows() {
        for (pages in 0..16) {
            val layout = previewLayout(688.dp, tablet = true, pageCount = pages)
            assertEquals(6, layout.columns)
            assertEquals(minOf(11, pages), layout.thumbnails)
            assertTrue(layout.emptyCells in 0 until layout.columns)
            assertEquals(0, (layout.thumbnails + 1 + layout.emptyCells) % layout.columns)
        }
    }
}
