package com.nekotoon.app.ui.downloads

import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.data.db.DownloadStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeriesQueueSummaryTest {

    private fun row(
        aid: Long,
        status: DownloadStatus,
        idx: Int = 1,
        done: Int = 0,
        total: Int = 10,
    ) = DownloadEntity(
        aid = aid,
        title = "测试",
        cover = "",
        pageCount = total,
        doneCount = done,
        status = status,
        chapterIdx = idx,
        seriesId = 9L,
    )

    @Test
    fun `正在下载的那一话优先出现在状态行`() {
        val summary = seriesQueueSummary(
            listOf(
                row(1, DownloadStatus.QUEUED, idx = 1),
                row(2, DownloadStatus.RUNNING, idx = 3, done = 5),
                row(3, DownloadStatus.PAUSED, idx = 4),
            ),
        )

        assertEquals(3, summary.running?.chapterIdx)
        assertEquals("第 3 话下载中 · 5/10", summary.text)
    }

    @Test
    fun `没有在下的报排队数`() {
        val summary = seriesQueueSummary(
            listOf(
                row(1, DownloadStatus.QUEUED, idx = 1),
                row(2, DownloadStatus.QUEUED, idx = 2),
            ),
        )

        assertNull(summary.running)
        assertEquals("2 话排队中", summary.text)
    }

    @Test
    fun `只有失败时报失败数`() {
        val summary = seriesQueueSummary(
            listOf(row(1, DownloadStatus.FAILED, idx = 1)),
        )

        assertEquals("1 话下载失败", summary.text)
    }

    @Test
    fun `其余都算等待下载`() {
        val summary = seriesQueueSummary(
            listOf(
                row(1, DownloadStatus.PAUSED, idx = 1),
                row(2, DownloadStatus.CANCELLED, idx = 2),
            ),
        )

        assertEquals(2, summary.pausedCount)
        assertEquals("2 话等待下载", summary.text)
    }

    @Test
    fun `空列表按零话等待处理`() {
        assertEquals("0 话等待下载", seriesQueueSummary(emptyList()).text)
    }

    @Test
    fun hasActiveReflectsRunningOrQueuedChapters() {
        assertTrue(seriesQueueSummary(listOf(row(1, DownloadStatus.RUNNING))).hasActive)
        assertTrue(seriesQueueSummary(listOf(row(1, DownloadStatus.QUEUED))).hasActive)
        assertFalse(seriesQueueSummary(listOf(row(1, DownloadStatus.PAUSED))).hasActive)
        assertFalse(seriesQueueSummary(listOf(row(1, DownloadStatus.FAILED))).hasActive)
        assertFalse(seriesQueueSummary(emptyList()).hasActive)
    }
}
