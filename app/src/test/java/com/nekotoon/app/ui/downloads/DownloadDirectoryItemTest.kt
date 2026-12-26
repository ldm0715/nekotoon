package com.nekotoon.app.ui.downloads

import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.data.db.DownloadStatus
import com.nekotoon.app.data.db.QueueRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadDirectoryItemTest {
    private fun row(
        status: DownloadStatus,
        chapter: Int = 0,
        done: Int = 0,
        pages: Int = 40,
    ) = QueueRow(
        download = DownloadEntity(
            aid = chapter + 100L,
            title = "测试",
            cover = "",
            pageCount = pages,
            doneCount = done,
            status = status,
            seriesId = if (chapter > 0) 9L else null,
            chapterIdx = chapter,
        ),
    )

    @Test
    fun waitingBookShowsPageCountBeforeStarting() {
        val task = directoryTask(listOf(row(DownloadStatus.PAUSED)))
        assertEquals("等待下载", task.directoryStatus())
        assertEquals("0 / 40 页", task.directoryPages())
        assertEquals("0%", task.directoryPercent())
    }

    @Test
    fun seriesShowsTheRunningChapterAndItsProgress() {
        val task = directoryTask(
            listOf(
                row(DownloadStatus.QUEUED, chapter = 1),
                row(DownloadStatus.RUNNING, chapter = 3, done = 10),
                row(DownloadStatus.FAILED, chapter = 5, done = 14),
            ),
        )
        assertEquals("第 3 话下载中", task.directoryStatus())
        assertEquals("10 / 40 页", task.directoryPages())
        assertEquals("25%", task.directoryPercent())
        assertEquals(0.25f, task.progress, 0f)
    }

    @Test
    fun queuedChaptersRespectSchedulerOrder() {
        val next = row(DownloadStatus.QUEUED, chapter = 4)
        val later = row(DownloadStatus.QUEUED, chapter = 1, done = 10)
        assertEquals(next.download, directoryTask(listOf(next, later)))
    }

    @Test
    fun stoppedSeriesPreservesPartialProgressAndSurfacesFailures() {
        val waiting = row(DownloadStatus.PAUSED, chapter = 1)
        val partial = row(DownloadStatus.PAUSED, chapter = 3, done = 15)
        val failed = row(DownloadStatus.FAILED, chapter = 4, done = 8)
        assertEquals(partial.download, directoryTask(listOf(waiting, partial)))
        val task = directoryTask(listOf(waiting, partial, failed))
        assertEquals("第 4 话下载失败", task.directoryStatus())
        assertEquals("20%", task.directoryPercent())
    }

    @Test
    fun unknownPageCountDoesNotShowFalsePercentage() {
        val task = row(DownloadStatus.RUNNING, pages = 0).download
        assertEquals("页数待定", task.directoryPages())
        assertEquals("已下 2 页", task.copy(doneCount = 2).directoryPages())
        assertNull(task.directoryPercent())
    }
}
