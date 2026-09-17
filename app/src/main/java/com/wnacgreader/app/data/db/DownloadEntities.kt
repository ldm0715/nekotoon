package com.wnacgreader.app.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class DownloadStatus {
    /** 已入队，等 WorkManager 调度 */
    QUEUED,
    RUNNING,
    PAUSED,
    DONE,
    FAILED,
    CANCELLED,
    ;

    /** 终态：不会再自己动。 */
    val isTerminal: Boolean get() = this == DONE || this == FAILED || this == CANCELLED

    val isActive: Boolean get() = this == QUEUED || this == RUNNING
}

/**
 * 一本下载。
 *
 * ⚠️ **这本书每一页下没下，不在这张表里** —— 那要看磁盘上有没有 `page_XXXXX.img`。
 * 磁盘才是唯一事实来源：DB 和文件不同步时（用户清了缓存、写入中断、备份恢复）
 * 表会撒谎，文件不会。这里只做「有哪些本子、进度多少」的索引。
 */
@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val aid: Long,
    val title: String,
    /** 原始 `*.wnacg.download` URL。渲染时过 `coverUrl()`，不要存换过域名的值。 */
    val cover: String,
    val pageCount: Int,
    val doneCount: Int,
    val status: DownloadStatus,
    val error: String? = null,
    /** 已落盘字节数，用于显示占用 */
    val bytes: Long = 0,
    val updatedAt: Long = 0,
) {
    val progress: Float
        get() = if (pageCount <= 0) 0f else (doneCount.toFloat() / pageCount).coerceIn(0f, 1f)
}
