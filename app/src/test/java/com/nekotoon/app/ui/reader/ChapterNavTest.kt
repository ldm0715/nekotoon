package com.nekotoon.app.ui.reader

import com.nekotoon.app.data.api.dto.ChapterBrief
import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.data.db.DownloadStatus
import com.nekotoon.app.ui.common.SeriesGroup
import com.nekotoon.app.ui.common.expandKeys
import com.nekotoon.app.ui.common.groupBySeries
import com.nekotoon.app.ui.common.pagesLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChapterNavTest {

    @Test
    fun `拉伸越拉越沉，往回推一比一退`() {
        val max = 100f
        // 第一步只吃掉阻力那一份
        assertEquals(100f * PULL_RESISTANCE, pullAfter(0f, 100f, max), 0.01f)
        // 已经拉到一半时，同样的位移只再前进一半那么多
        assertEquals(50f + 100f * PULL_RESISTANCE * 0.5f, pullAfter(50f, 100f, max), 0.01f)
        // 往回推不打折
        assertEquals(30f, pullAfter(50f, -20f, max), 0.01f)
        // 夹在 0..max
        assertEquals(0f, pullAfter(10f, -50f, max), 0.01f)
        assertEquals(0f, pullAfter(0f, 10f, 0f), 0.01f)
    }

    @Test
    fun `拉到切话线需要的手指位移明显长于拉伸上限`() {
        val max = 100f
        var pull = 0f
        var finger = 0f
        while (pull < max * PULL_COMMIT_FRACTION) {
            pull = pullAfter(pull, 1f, max)
            finger += 1f
        }
        // 线性衰减下约 1.6 倍
        assertEquals(true, finger > max * 1.5f)
    }

    @Test
    fun `从章节列表推相邻两话`() {
        val list = listOf(
            ChapterBrief(id = 30, idx = 3),
            ChapterBrief(id = 10, idx = 1),
            ChapterBrief(id = 20, idx = 2),
        )
        val nav = seriesNavOf(1, list, 20)!!
        assertEquals(2, nav.idx)
        assertEquals(10L, nav.prevAid)
        assertEquals(30L, nav.nextAid)
        assertNull(seriesNavOf(1, list, 10)!!.prevAid)
        assertNull(seriesNavOf(1, list, 99))
    }

    @Test
    fun `同一合集收成一张卡且位置取第一话`() {
        data class R(val aid: Long, val sid: Long?)
        val rows = listOf(R(1, null), R(11, 100), R(2, null), R(12, 100))
        val groups = groupBySeries(rows, { it.aid }, { it.sid })
        assertEquals(listOf(1L, 100L, 2L), groups.map { it.key })
        assertEquals(2, (groups[1] as SeriesGroup.Series).rows.size)
        assertEquals(listOf(11L, 12L), groups.expandKeys(listOf(100L)) { it.aid })
    }

    @Test
    fun `页数写法`() {
        assertEquals("24P", pagesLabel(24, false))
        assertEquals("5话", pagesLabel(5, true))
        assertNull(pagesLabel(0, true))
    }

    @Test
    fun offlineChaptersFilterDoneAndSortByIndex() {
        val rows = listOf(
            DownloadEntity(aid = 30L, title = "c3", cover = "3", pageCount = 10, doneCount = 10, status = DownloadStatus.DONE, chapterIdx = 3),
            DownloadEntity(aid = 20L, title = "c2", cover = "2", pageCount = 10, doneCount = 4, status = DownloadStatus.PAUSED, chapterIdx = 2),
            DownloadEntity(aid = 10L, title = "c1", cover = "1", pageCount = 12, doneCount = 12, status = DownloadStatus.DONE, chapterIdx = 1),
            DownloadEntity(aid = 40L, title = "c0", cover = "0", pageCount = 8, doneCount = 8, status = DownloadStatus.DONE, chapterIdx = 0),
        )
        val result = offlineChaptersOf(rows)
        assertEquals(listOf(10L, 30L, 40L), result.map { it.id })
        assertEquals(listOf(1, 3, 0), result.map { it.idx })
        assertEquals(listOf(12, 10, 8), result.map { it.pages })
    }
}
