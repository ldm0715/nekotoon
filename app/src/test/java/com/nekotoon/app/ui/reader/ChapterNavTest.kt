package com.nekotoon.app.ui.reader

import com.nekotoon.app.data.api.dto.ChapterBrief
import com.nekotoon.app.data.db.AlbumEntity
import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.data.db.DownloadStatus
import com.nekotoon.app.data.db.ShelfRow
import com.nekotoon.app.ui.common.SeriesGroup
import com.nekotoon.app.ui.common.expandKeys
import com.nekotoon.app.ui.common.groupBySeries
import com.nekotoon.app.ui.common.pagesLabel
import com.nekotoon.app.ui.detail.buildOfflineDetail
import com.nekotoon.app.ui.shelf.shelfGridSubtitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test
    fun sparseCachedChaptersExposeGapsAndHints() {
        val list = listOf(
            ChapterBrief(id = 10, idx = 1),
            ChapterBrief(id = 20, idx = 2),
            ChapterBrief(id = 50, idx = 5),
            ChapterBrief(id = 80, idx = 8),
        )
        val navAt2 = seriesNavOf(sid = 1, chapters = list, aid = 20, total = 10, localOnly = true)!!
        assertEquals(1, navAt2.prevIdx)
        assertEquals(5, navAt2.nextIdx)
        assertFalse(navAt2.hasPrevGap)
        assertTrue(navAt2.hasNextGap)
        assertEquals("上一话", chapterEndPrevLabel(navAt2))
        assertEquals("第 5 话", chapterEndNextLabel(navAt2))
        assertEquals("第 3-4 话未下载，继续拉动将跳至第 5 话", chapterEndHint(navAt2))
        assertEquals("松手跳至第 5 话", chapterPullHint(navAt2, next = true, armed = true))
        assertEquals("继续拉动进入上一话", chapterPullHint(navAt2, next = false, armed = false))

        val navAt8 = seriesNavOf(sid = 1, chapters = list, aid = 80, total = 10, localOnly = true)!!
        assertEquals(5, navAt8.prevIdx)
        assertNull(navAt8.nextAid)
        assertTrue(navAt8.hasPrevGap)
        assertEquals("第 5 话", chapterEndPrevLabel(navAt8))
        assertEquals("已是最后下载的一话（后续章节未下载）", chapterEndHint(navAt8))

        val navAtLastOnline = seriesNavOf(sid = 1, chapters = list, aid = 80, total = 8, localOnly = true)!!
        assertEquals("已是最新一话", chapterEndHint(navAtLastOnline))
    }

    @Test
    fun chapterGapLabelHandlesAscendingDescendingSingleAndInvalid() {
        assertNull(chapterGapLabel(1, 2))
        assertNull(chapterGapLabel(2, 1))
        assertNull(chapterGapLabel(0, 5))
        assertEquals("第 3 话未下载", chapterGapLabel(2, 4))
        assertEquals("第 3-4 话未下载", chapterGapLabel(2, 5))
        assertEquals("第 3-4 话未下载", chapterGapLabel(5, 2))
    }

    @Test
    fun buildOfflineDetailSupportsSeriesSingleAndEmptyFallback() {
        val seriesAlbum = AlbumEntity(
            aid = 100L,
            title = "合集名",
            cover = "//c/series.webp",
            category = "单行本",
            pages = 12,
            isSeries = true,
            seriesStatus = 1,
        )
        val rows = listOf(
            DownloadEntity(aid = 105L, title = "c5", cover = "//c/5.webp", pageCount = 20, doneCount = 20, status = DownloadStatus.DONE, seriesId = 100L, chapterIdx = 5),
            DownloadEntity(aid = 102L, title = "c2", cover = "//c/2.webp", pageCount = 18, doneCount = 4, status = DownloadStatus.PAUSED, seriesId = 100L, chapterIdx = 2),
            DownloadEntity(aid = 101L, title = "c1", cover = "//c/1.webp", pageCount = 22, doneCount = 22, status = DownloadStatus.DONE, seriesId = 100L, chapterIdx = 1),
        )
        val seriesFallback = buildOfflineDetail(100L, seriesAlbum, null, rows)
        assertNotNull(seriesFallback)
        assertEquals("合集名", seriesFallback!!.detail.title)
        assertEquals(12, seriesFallback.detail.chapterCount)
        assertTrue(seriesFallback.detail.is_series)
        assertEquals(listOf(101L, 105L), seriesFallback.chapters!!.map { it.id })

        val singleDone = DownloadEntity(
            aid = 200L,
            title = "单本",
            cover = "//c/200.webp",
            pageCount = 30,
            doneCount = 30,
            status = DownloadStatus.DONE,
        )
        val singleFallback = buildOfflineDetail(200L, null, singleDone, emptyList())
        assertNotNull(singleFallback)
        assertFalse(singleFallback!!.detail.is_series)
        assertEquals(30, singleFallback.detail.pages)
        assertNull(singleFallback.chapters)

        val emptyFallback = buildOfflineDetail(
            300L,
            seriesAlbum.copy(aid = 300L),
            singleDone.copy(aid = 300L, status = DownloadStatus.PAUSED),
            emptyList(),
        )
        assertNull(emptyFallback)
    }

    @Test
    fun readerChapterBadgeAndCleanTitleAvoidDuplicateChapterPrefix() {
        assertNull(readerChapterBadge(null))
        val navWithTotal = SeriesNav(sid = 1L, idx = 3, total = 12, title = "合集名 · 第 3 话 副标题", prevAid = null, nextAid = null)
        assertEquals("第 3/12 话", readerChapterBadge(navWithTotal))
        assertEquals("副标题", readerCleanTitle(navWithTotal, "合集名 · 第 3 话 副标题", "合集名"))

        val navNoSub = SeriesNav(sid = 1L, idx = 3, total = 0, title = "第 3 话", prevAid = null, nextAid = null)
        assertEquals("第 3 话", readerChapterBadge(navNoSub))
        assertEquals("合集名", readerCleanTitle(navNoSub, "第 3 话", "合集名"))

        assertEquals("普通本子", readerCleanTitle(null, "普通本子", ""))
    }

    @Test
    fun shelfGridSubtitleShowsSeriesChapterProgressOnly() {
        val series = AlbumEntity(aid = 1L, title = "S", cover = "", pages = 12, isSeries = true)
        assertEquals("读到第 3/12 话", shelfGridSubtitle(ShelfRow(album = series, seriesChapterIdx = 3)))
        assertEquals("读到第 3 话", shelfGridSubtitle(ShelfRow(album = series.copy(pages = 0), seriesChapterIdx = 3)))
        assertNull(shelfGridSubtitle(ShelfRow(album = series, seriesChapterIdx = null)))

        val single = AlbumEntity(aid = 2L, title = "A", cover = "", pages = 40, isSeries = false)
        assertNull(shelfGridSubtitle(ShelfRow(album = single, pageIndex = 10, pageCount = 40)))
    }
}
