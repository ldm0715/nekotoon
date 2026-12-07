package com.nekotoon.app.data.db

import androidx.room.ColumnInfo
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
    /** 合集。为真时 [pages] 是话数。`defaultValue` 与 `MIGRATION_4_5` 对齐，不能删。 */
    @ColumnInfo(defaultValue = "0")
    val isSeries: Boolean = false,
    /** 1 连载中 / 2 完结 / 0 未知 */
    @ColumnInfo(defaultValue = "0")
    val seriesStatus: Int = 0,
    /** 已有 AI 翻译成品。`defaultValue` 与 `MIGRATION_7_8` 对齐，不能删。 */
    @ColumnInfo(defaultValue = "0")
    val hasMtr: Boolean = false,
    /** 已有 AI 上色成品。`defaultValue` 与 `MIGRATION_7_8` 对齐，不能删。 */
    @ColumnInfo(defaultValue = "0")
    val hasMcolor: Boolean = false,
)

/** 收藏。写入者只有详情页 / 阅读器的收藏按钮，以及 `setGroups` 的补写。 */
@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val aid: Long,
    val addedAt: Long,
)

/**
 * 收藏标签（详情页标签区里的字符串，通常就是画师名）。
 *
 * ⚠️ **只有标签本身，没有「哪本作品带来的」** —— 标签是全局集合，同一标签只占一行。
 * 因此取消收藏也是全局的，同 `RemoveFavoriteDialog` 那种「连带丢分组」的隐藏后果不同。
 *
 * ⚠️ 一个标签**只属于一个分组**（[groupId]，`null` = 未分组）。与作品分组的多对多
 * 不同：抽屉里重复出现同一个标签只会让人以为收藏了两份。
 *
 * ⚠️ 按 [addedAt] 倒序，不按名字排：中日文在 SQLite 里按 Unicode 码位排，对人等于乱序。
 */
@Entity(tableName = "favorite_tags")
data class FavoriteTagEntity(
    @PrimaryKey val name: String,
    val addedAt: Long,
    val groupId: Long? = null,
)

/**
 * 标签分组。**用户自己建的抽屉**。
 *
 * ⚠️ 不加外键：「解散分组 → 标签退回未分组」由 `LibraryDao.deleteTagGroup` 显式两步维护，
 * 同 `FavoriteGroupEntity` 的理由（本项目的单测是纯 JVM，级联失效没人会发现）。
 */
@Entity(tableName = "favorite_tag_groups")
data class FavoriteTagGroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** 决定抽屉顺序（升序）。不按名字排 —— 建分组的顺序就是用户脑子里的顺序。 */
    val createdAt: Long,
)

/**
 * 收藏分组。**只有用户自己建的那些** ——
 * 「全部」「未分组」是合成的，不在这张表里，也就没有「默认被删掉」这个状态。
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
    /**
     * 是否钉在书架顶部的胶囊条上。
     *
     * **默认为 `true`**：新建一个分组是用户的主动动作，建完就该在条上看得见。
     * 不想让它占位再去弹层里取消钉住 —— 「建完就凭空消失」比「多占一格」难理解得多。
     *
     * ⚠️ **`@ColumnInfo(defaultValue = "1")` 不能删。** Room 的 schema 校验会把
     * `PRAGMA table_info` 里的 `dflt_value` 和导出的 schema 逐项比对 ——
     * 这里不声明 SQL 默认值，导出的 `createSql` 就是 `` `pinned` INTEGER NOT NULL ``（无默认），
     * 而 `MIGRATION_3_4` 那条 `ADD COLUMN ... NOT NULL DEFAULT 1` 建出来的列**有**默认值，
     * 两者对不上 → 首次打开数据库时抛 `Migration didn't properly handle ...`。
     * 编译期完全发现不了，装机才崩。
     *
     * 而 `DEFAULT` 本身也是必须的：SQLite 不允许往非空表上加 `NOT NULL` 且无默认值的列。
     */
    @ColumnInfo(defaultValue = "1")
    val pinned: Boolean = true,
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
 * 同一本作品在「全部」和各个分组里的相对位置一致 —— 加个分组不会让列表重排。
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

/**
 * 合集读到哪一话，每个合集一行（对应官方的 `saveSeriesLast`）。
 * 这一话里读到第几页仍在 [ProgressEntity]（按章节 aid）。
 */
@Entity(tableName = "series_progress")
data class SeriesProgressEntity(
    @PrimaryKey val sid: Long,
    val chapterAid: Long,
    /** 话序，从 1 开始 */
    val chapterIdx: Int,
    val updatedAt: Long,
)

/** 浏览记录。写入者有**两处**：详情页加载成功、阅读器页列表就位（进过详情页或读过都算一笔）。 */
@Entity(tableName = "browse_history")
data class HistoryEntity(
    @PrimaryKey val aid: Long,
    val viewedAt: Long,
)

/**
 * 导出备份时读到的本地状态。
 *
 * ⚠️ 这里**不是一张表**，是六条查询的结果捆在一起（`LibraryDao.backupSnapshot`）。
 * 之所以定在这个包而不是 `data/repo`：它是「几张实体表的合影」，
 * 放 `repo` 会让 `data.db` → `data.repo` 出现反向依赖。
 */
data class BackupSnapshot(
    val favorites: List<FavoriteEntity> = emptyList(),
    val groups: List<FavoriteGroupEntity> = emptyList(),
    val memberships: List<FavoriteGroupMemberEntity> = emptyList(),
    val albums: List<AlbumEntity> = emptyList(),
    val tags: List<FavoriteTagEntity> = emptyList(),
    val tagGroups: List<FavoriteTagGroupEntity> = emptyList(),
)
