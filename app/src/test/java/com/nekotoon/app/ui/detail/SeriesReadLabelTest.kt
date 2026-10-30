package com.nekotoon.app.ui.detail

import com.nekotoon.app.data.api.dto.ChapterBrief
import org.junit.Assert.assertEquals
import org.junit.Test

class SeriesReadLabelTest {

    private fun chapter(id: Long, idx: Int) = ChapterBrief(id = id, idx = idx)

    @Test
    fun `选中话有页进度时带页码`() {
        assertEquals(
            "继续阅读 第 5 话 · 第 3 页",
            seriesReadLabel(chapter(5, 5), firstChapterId = 1, page = 2),
        )
    }

    @Test
    fun `第一话没读过是开始阅读`() {
        assertEquals(
            "开始阅读 第 1 话",
            seriesReadLabel(chapter(1, 1), firstChapterId = 1, page = null),
        )
    }

    @Test
    fun `非第一话没读过仍是继续阅读`() {
        assertEquals(
            "继续阅读 第 5 话",
            seriesReadLabel(chapter(5, 5), firstChapterId = 1, page = null),
        )
    }

    @Test
    fun `章节未加载时开始阅读`() {
        assertEquals("开始阅读", seriesReadLabel(null, firstChapterId = 1, page = null))
    }
}
