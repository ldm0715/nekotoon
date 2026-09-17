package com.wnacgreader.app.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 作品元数据。**收藏 / 历史 / 进度都只存 aid，靠这张表取标题和封面。**
 *
 * ⚠️ [cover] 存的是 API **原样**返回的 `//img*.wnacg.download/...`，
 * **绝不存换过域名的值** —— `imgDomains` 会随服务端下发和用户手选变化，
 * 换过域名的 URL 一存进库就死了。渲染时一律过 `coverUrl(cover, imgDomains)`。
 *
 * ⚠️ 同理**不存页图 URL**：`verify` 签名按 6 小时 UTC 网格轮换（实测），
 * 落库必然过期。进度只存页索引，URL 每次进阅读器重拉。
 */
@Entity(tableName = "albums")
data class AlbumEntity(
    @PrimaryKey val aid: Long,
    val title: String,
    val cover: String,
    val category: String = "",
    val pages: Int = 0,
    val author: String = "",
    /** 最后一次写入元数据的时间 */
    val updatedAt: Long = 0,
)

/** 收藏。写入者只有详情页的收藏按钮。 */
@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val aid: Long,
    val addedAt: Long,
)

/**
 * 阅读进度，每本一行。写入者**只有** `ReaderViewModel` 的防抖保存。
 *
 * 刻意不和 [HistoryEntity] 合并成一张表：语义不同 ——
 * 「浏览记录」按 `viewedAt` 排序，「继续阅读」按 `updatedAt` 排序且要求 `pageIndex > 0`。
 * 合并后每次翻页保存都会顺手刷掉 `viewedAt`，两条查询互相干扰。
 */
@Entity(tableName = "reading_progress")
data class ProgressEntity(
    @PrimaryKey val aid: Long,
    val pageIndex: Int,
    val pageCount: Int,
    val updatedAt: Long,
)

/** 浏览记录。写入者**只有** `DetailViewModel`（进过详情页就记一笔）。 */
@Entity(tableName = "browse_history")
data class HistoryEntity(
    @PrimaryKey val aid: Long,
    val viewedAt: Long,
)
