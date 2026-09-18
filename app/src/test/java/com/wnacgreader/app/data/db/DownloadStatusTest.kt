package com.wnacgreader.app.data.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `DownloadStatus` 上那两个派生属性的契约。
 *
 * 它们看起来是废话（`this == DONE` 有什么好测的），但**每一条都对应一处别处的
 * 硬编码**：`canStart` 对应 `DownloadDao.markQueuedById` 的 `WHERE` 条件，
 * `isDownloaded` 对应 `observeQueue` / `observeDone` 的分界线。
 * 那两处都在 SQL 字符串里、编译器管不着，漂移的表现是「按钮亮着但点了没反应」
 * 或者「一本书在两个列表里都看不到」—— 都很难查。
 *
 * 所以这里把「这个状态归哪一边」显式钉住。**加新状态时这个文件会红**，
 * 那时要做的不是改断言，而是回三个 SQL 里确认新状态该落在哪边。
 */
class DownloadStatusTest {

    @Test
    fun `能开始的是暂停 失败 和历史的已取消`() {
        val startable = DownloadStatus.entries.filter { it.canStart }
        assertEquals(
            listOf(DownloadStatus.PAUSED, DownloadStatus.FAILED, DownloadStatus.CANCELLED),
            startable,
        )
    }

    @Test
    fun `已经在跑和已经排队的不算能开始`() {
        // 这两个被重新标成 QUEUED 会让调度器误判多占一个坑位 ——
        // 也正是 markQueuedById 把它们排除在外的理由
        assertFalse(DownloadStatus.QUEUED.canStart)
        assertFalse(DownloadStatus.RUNNING.canStart)
    }

    @Test
    fun `下完的不算能开始`() {
        assertFalse(DownloadStatus.DONE.canStart)
    }

    @Test
    fun `只有 DONE 算已下载`() {
        val downloaded = DownloadStatus.entries.filter { it.isDownloaded }
        assertEquals(listOf(DownloadStatus.DONE), downloaded)
    }

    @Test
    fun `能开始和已下载不重叠 且都不含在跑的`() {
        // 下载页的队列 = 除 DONE 之外的一切，所以能开始的一定在队列里
        for (status in DownloadStatus.entries) {
            assertFalse("$status 不该同时是 canStart 和 isDownloaded", status.canStart && status.isDownloaded)
        }
        assertTrue(DownloadStatus.entries.any { it.canStart })
    }
}
