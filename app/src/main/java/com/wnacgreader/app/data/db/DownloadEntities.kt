package com.wnacgreader.app.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 下载状态。
 *
 * ## 「在队列里」和「已开始」是两件事
 *
 * 详情页那个开关只负责**把书加进队列**，不等于开跑 —— 用户到下载页点「开始」才动。
 * 所以 `PAUSED` 承担了两种情形：刚加进来还没开始、和跑到一半被停下来，
 * 两者对用户是同一句话：**「等待下载」**。
 *
 * ## ⚠️ 不要往这个枚举里加值
 *
 * 加值**不需要** DB 迁移（列是 TEXT，Room 存 `enum.name`，schema 里没有白名单）。
 * 真正的理由在别处：**用户降级回旧版本时 `valueOf("新名字")` 会抛异常，
 * Room 那条 Flow 直接崩**，而这不是「读不到就算了」的场景。
 */
enum class DownloadStatus {
    /** 已开始，等 WorkManager 调度或等并发坑位 */
    QUEUED,
    RUNNING,

    /** 在队列里但没在跑：刚加入等开始，或跑到一半被暂停。UI 一律叫「等待下载」。 */
    PAUSED,
    DONE,
    FAILED,

    /** **历史遗留，新代码不再产生。** 归入下载页的「未下载」筛选，同 PAUSED / FAILED。 */
    CANCELLED,
    ;

    /** 终态：不会再自己动。 */
    val isTerminal: Boolean get() = this == DONE || this == FAILED || this == CANCELLED

    /** 下完了 —— 书架「已缓存」那一栏，也是下载页把条目移除的门槛。 */
    val isDownloaded: Boolean get() = this == DONE

    /**
     * 「开始下载」能对它生效的状态。
     *
     * ⚠️ **必须和 `DownloadDao.markQueuedById` 的 `WHERE` 条件逐字对应**。
     * 这里是界面用来决定按钮禁不禁用的，那边是真正写入时的兜底 ——
     * 两边漂移的表现是「按钮亮着但点了没反应」，很难查。
     * `DownloadStatusTest` 把这一组状态钉住了，加新状态时会红。
     */
    val canStart: Boolean get() = this == PAUSED || this == FAILED || this == CANCELLED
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
