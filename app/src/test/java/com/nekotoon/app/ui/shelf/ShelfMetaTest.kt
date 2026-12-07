package com.nekotoon.app.ui.shelf

import com.nekotoon.app.data.db.AlbumEntity
import com.nekotoon.app.data.db.DoneRow
import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.data.db.DownloadStatus
import com.nekotoon.app.data.db.ShelfRow
import com.nekotoon.app.ui.common.AlbumRowMeta
import com.nekotoon.app.ui.common.RowMetric
import com.nekotoon.app.ui.common.RowMetricIcon
import com.nekotoon.app.ui.common.RowTag
import com.nekotoon.app.ui.common.RowTagIcon
import org.junit.Assert.assertEquals
import org.junit.Test

class ShelfMetaTest {

    @Test
    fun favoriteSingleAlbumIncludesCategoryGroupProgressAndDateWithoutUploader() {
        val row = ShelfRow(
            album = AlbumEntity(
                aid = 1L,
                title = "t",
                cover = "c",
                category = "同人誌／漢化",
                pages = 67,
                author = "汉化组",
            ),
            pageIndex = 11,
            pageCount = 67,
        )
        val meta = shelfRowMeta(row, groupLabel = "最爱", date = "2026-09-17")
        assertEquals(
            AlbumRowMeta(
                tags = listOf(
                    RowTag("同人誌／漢化"),
                    RowTag("最爱", RowTagIcon.FOLDER),
                ),
                metrics = listOf(
                    RowMetric(RowMetricIcon.PROGRESS, "12/67"),
                ),
                date = "2026-09-17",
            ),
            meta,
        )
    }

    @Test
    fun unreadSingleAlbumFallsBackToPageCount() {
        val row = ShelfRow(
            album = AlbumEntity(aid = 1L, title = "t", cover = "c", pages = 40),
        )
        val meta = shelfRowMeta(row, groupLabel = null, date = "2026-09-17")
        assertEquals(
            AlbumRowMeta(
                tags = listOf(RowTag("未分类")),
                metrics = listOf(RowMetric(RowMetricIcon.PAGES, "40P")),
                date = "2026-09-17",
            ),
            meta,
        )
    }

    @Test
    fun shelfSeriesShowsChapterProgressAndStatus() {
        val readSeries = ShelfRow(
            album = AlbumEntity(
                aid = 2L,
                title = "s",
                cover = "c",
                category = "單行本",
                pages = 12,
                isSeries = true,
                seriesStatus = 2,
            ),
            seriesChapterIdx = 3,
        )
        assertEquals(
            AlbumRowMeta(
                tags = listOf(RowTag("單行本"), RowTag("完结")),
                metrics = listOf(RowMetric(RowMetricIcon.PROGRESS, "第 3/12 话")),
                date = null,
            ),
            shelfRowMeta(readSeries, groupLabel = null, date = null),
        )

        val unreadSeries = ShelfRow(
            album = AlbumEntity(
                aid = 2L,
                title = "s",
                cover = "c",
                category = "單行本",
                pages = 12,
                isSeries = true,
                seriesStatus = 1,
            ),
        )
        assertEquals(
            AlbumRowMeta(
                tags = listOf(RowTag("單行本"), RowTag("连载中")),
                metrics = listOf(RowMetric(RowMetricIcon.SERIES, "12话")),
                date = null,
            ),
            shelfRowMeta(unreadSeries, groupLabel = null, date = null),
        )
    }

    @Test
    fun cachedSingleDistinguishesReadAndUnread() {
        val read = DoneRow(
            download = DownloadEntity(
                aid = 1L,
                title = "t",
                cover = "c",
                pageCount = 50,
                doneCount = 50,
                status = DownloadStatus.DONE,
                bytes = 1024L * 1024L * 12L,
                updatedAt = 0L,
            ),
            readPageIndex = 9,
            category = "同人誌",
        )
        assertEquals(
            AlbumRowMeta(
                tags = listOf(RowTag("同人誌"), RowTag("12.0M")),
                metrics = listOf(RowMetric(RowMetricIcon.PROGRESS, "10/50")),
                date = null,
            ),
            cachedRowMeta(read, chapterText = null),
        )

        val unread = read.copy(readPageIndex = null, category = null)
        assertEquals(
            AlbumRowMeta(
                tags = listOf(RowTag("12.0M")),
                metrics = listOf(RowMetric(RowMetricIcon.PAGES, "50P")),
                date = null,
            ),
            cachedRowMeta(unread, chapterText = null),
        )
    }

    @Test
    fun cachedSeriesShowsCachedCountAndResumeChapter() {
        val series = DoneRow(
            download = DownloadEntity(
                aid = 9L,
                title = "s",
                cover = "c",
                pageCount = 3,
                doneCount = 3,
                status = DownloadStatus.DONE,
                bytes = 1024L * 512L,
                updatedAt = 0L,
                seriesId = SERIES_CARD,
            ),
            category = "單行本",
            seriesTotal = 5,
        )
        assertEquals(
            AlbumRowMeta(
                tags = listOf(RowTag("單行本"), RowTag("512K")),
                metrics = listOf(
                    RowMetric(RowMetricIcon.SERIES, "3/5 话"),
                    RowMetric(RowMetricIcon.PROGRESS, "第 2 话"),
                ),
                date = null,
            ),
            cachedRowMeta(series, chapterText = "第 2 话"),
        )
    }

    @Test
    fun cachedChapterDetailTextFormatsProgressAndBytes() {
        val read = DoneRow(
            download = DownloadEntity(
                aid = 10L,
                title = "ch1",
                cover = "c",
                pageCount = 24,
                doneCount = 24,
                status = DownloadStatus.DONE,
                bytes = 1024L * 1024L * 8L,
            ),
            readPageIndex = 11,
        )
        assertEquals("读到 12/24 · 8.0M", cachedChapterDetailText(read))

        val unread = read.copy(readPageIndex = null)
        assertEquals("24P · 8.0M", cachedChapterDetailText(unread))
    }
}
