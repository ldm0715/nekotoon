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

/** 收藏。写入者只有详情页 / 阅读器的收藏按钮，以及 `setGroups` 的补写。 */
@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val aid: Long,
    val addedAt: Long,
)

/**
 * 收藏分组。**只有用户自己建的那些** ——
 * 「默认」是虚拟的（= 全部收藏），不在这张表里，也就没有「默认被删掉」这个状态。
 *
 * ⚠️ **不加 `name` 唯一索引**：查重放在 UI 层做（要给出「重名了」的行内提示），
 * 加了 DB 唯一约束反而会在竞态时抛未捕获的 `SQLiteConstraintException`。
 */
@Entity(tableName = "favorite_groups")
data class FavoriteGroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** 决定弹层里的顺序（升序）。不按名字排 —— 用户建分组的顺序就是他脑子里的顺序。 */
    val createdAt: Long,
)

/**
 * 作品 ↔ 分组。一本作品可以进多个分组。
 *
 * ⚠️ 刻意**不加外键**：级联要靠 `PRAGMA foreign_keys = ON` 才生效，那是 Room 的
 * 隐式运行时行为，而本项目单测是纯 JVM、没有 Room / Robolectric 基建 ——
 * 级联哪天失效没有任何测试会发现。改由 `LibraryDao` 里两个显式的 `@Transaction`
 * 方法维护（`setFavorite` / `setGroups`）。
 *
 * ⚠️ 刻意**不存 `addedAt`**：分组列表是收藏列表的子集，排序统一走 `favorites.addedAt`，
 * 同一本作品在「默认」和各个分组里的相对位置一致 —— 加个分组不会让列表重排。
 */
@Entity(tableName = "favorite_group_members", primaryKeys = ["groupId", "aid"])
data class FavoriteGroupMemberEntity(
    val groupId: Long,
    val aid: Long,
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
