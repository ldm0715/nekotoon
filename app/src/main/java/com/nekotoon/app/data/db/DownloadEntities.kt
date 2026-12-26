package com.nekotoon.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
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

    /**
     * 「全部暂停」能对它生效的状态。
     *
     * ⚠️ **必须和 `DownloadDao.pauseAll` 的 `WHERE` 条件逐字对应**（同 [canStart] 的约定）。
     * `QUEUED` 也算 —— 它在用户眼里是「排队中」，点暂停就该停下来。
     * 这里是界面用来决定「全部暂停」禁不禁用的。
     */
    val canPause: Boolean get() = this == QUEUED || this == RUNNING
}

/** 画面和文字可独立选择。未选上色时使用原画。 */
data class DownloadVersion(
    val translated: Boolean = false,
    val colorStyle: String? = null,
) {
    val includesAi: Boolean get() = translated || colorStyle != null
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
    /** 所属合集的 aid；`null` = 普通作品。缓存页 / 下载页按它把各话收成一张卡。 */
    val seriesId: Long? = null,
    /** 话序，从 1 开始；普通作品为 0 */
    @ColumnInfo(defaultValue = "0")
    val chapterIdx: Int = 0,
    /** 旧记录没有指定版本，沿用原来的阅读偏好。 */
    @Embedded(prefix = "version_")
    val version: DownloadVersion? = null,
) {
    val progress: Float
        get() = if (pageCount <= 0) 0f else (doneCount.toFloat() / pageCount).coerceIn(0f, 1f)
}

/**
 * 下载页「队列」的一行 = 下载记录 + 可选的类别。
 *
 * 和 [DoneRow] 同一个形状、同一个理由：**类别不在 `downloads` 表里**，
 * 只存在 `albums`。而 `downloads` 是 `@Entity`，不能直接多一个非列字段，
 * 所以包一层。
 */
data class QueueRow(
    @Embedded val download: DownloadEntity,
    /**
     * 作品类别。来自 `LEFT JOIN albums`，**可能为 `null`** ——
     * 那张表由详情页 / 阅读器写，理论上仍可能没有（老数据、
     * 或从别的入口直接入队的）。那时调用方要**整块不显示**，
     * **不能**写「未分类」—— 那是在陈述一个我们并不掌握的字段。同 [DoneRow.category]。
     */
    val category: String? = null,
    /** 所属合集的元数据（`LEFT JOIN albums ON seriesId`），普通作品为 `null`。 */
    val seriesTitle: String? = null,
    val seriesCover: String? = null,
    /** 合集总话数（`albums.pages`） */
    val seriesTotal: Int? = null,
)

/**
 * 通知栏那一行要的字段。
 *
 * **不是 `@Entity`** —— 只读投影，同 [QueueRow] / [DoneRow]：只取通知要的几个字段，
 * 不用为此把整行读出来。这条查询在下载过程中**每下一页都被叫醒一次**。
 */
data class ActiveRow(
    val aid: Long,
    val title: String,
    val doneCount: Int,
    val pageCount: Int,
    val status: DownloadStatus,
    val savingAi: Boolean = false,
)

/**
 * 书架「已缓存」的一行 = 下载记录 + 可选的阅读进度。
 *
 * 只取 `reading_progress` 的 `pageIndex` 与 `updatedAt`，**不取它那张表的 `pageCount`** ——
 * 那一列和 [DownloadEntity.pageCount] 同名，一起 `SELECT *` 过来会在 Room
 * 的列名映射上撞车。总页数用下载记录里那份就够了（下完时它等于实际页数）。
 */
data class DoneRow(
    @Embedded val download: DownloadEntity,
    /** 阅读进度里的页索引。**下完但从没打开过就是 `null`**（LEFT JOIN 的产物）。 */
    val readPageIndex: Int? = null,
    /** 阅读进度的更新时间。合集组用它找「最近读过的那一话」；没读过就是 `null`。 */
    val readUpdatedAt: Long? = null,
    /**
     * 作品类别。来自 `LEFT JOIN albums`。
     *
     * ⚠️ **可能为 `null`** —— 那张表由详情页 / 阅读器写，所以「打开过详情页或读过」
     * 的书都有；但没有的（老数据、或从别的入口直接入队的）这里是 `null`，
     * 调用方要**整块不显示**，**不能**写「未分类」—— 那是在陈述一个我们并不掌握的字段。
     */
    val category: String? = null,
    /** 同 [QueueRow.seriesTitle] */
    val seriesTitle: String? = null,
    val seriesCover: String? = null,
    val seriesTotal: Int? = null,
    val hasMtr: Boolean = false,
    val hasMcolor: Boolean = false,
) {
    /** 读过至少一页。「还没开始读」和「读到第 0 页」是两回事，同 `ShelfRow`。 */
    val hasProgress: Boolean get() = (readPageIndex ?: 0) > 0

    /**
     * 进度条用的 `0f..1f`。没读过就是 `null` ——
     * 一条几乎没动过的进度条只会让每一行都多出一道横线。
     */
    val progress: Float?
        get() = if (!hasProgress || download.pageCount <= 0) {
            null
        } else {
            ((readPageIndex ?: 0) + 1).toFloat() / download.pageCount
        }
}
