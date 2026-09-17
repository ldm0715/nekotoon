package com.wnacgreader.app.data.db

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * 书架一行 = 作品元数据 + 可选的进度/时间。
 *
 * 用**左连接**取进度：没读过 / 没记录过的作品也要出现在列表里。
 */
data class ShelfRow(
    @Embedded val album: AlbumEntity,
    val pageIndex: Int? = null,
    val pageCount: Int? = null,
    /** 进度最后更新时间 */
    val readAt: Long? = null,
    /** 浏览记录时间 */
    val viewedAt: Long? = null,
) {
    /** 读过至少一页。「还没开始读」和「读到第 0 页」是两回事。 */
    val hasProgress: Boolean get() = (pageIndex ?: 0) > 0
}

/**
 * ⚠️ 用 `abstract class` 而不是 `interface`：Room 对接口默认方法上的 `@Transaction`
 * 支持依赖编译选项（`-Xjvm-default`），abstract class 上的 `open` 方法则是稳定路径。
 *
 * ⚠️ 全程用 `@Upsert` / `@Insert(IGNORE)`，**不要手写 SQL 的 `ON CONFLICT ... DO UPDATE`**：
 * `minSdk 26` 对应 SQLite 3.18，UPSERT 语法要 3.24（API 30），手写会在 Android 8/9 上直接崩。
 * `@Upsert` 生成的是「先 INSERT 捕获约束冲突再 UPDATE」的 Kotlin 代码，没有这个限制。
 */
@Dao
abstract class LibraryDao {

    // ---- 元数据 ----

    @Upsert
    abstract suspend fun upsertAlbum(album: AlbumEntity)

    @Query("SELECT * FROM albums WHERE aid = :aid")
    abstract suspend fun albumOf(aid: Long): AlbumEntity?

    // ---- 浏览记录 ----

    @Upsert
    abstract suspend fun upsertHistory(history: HistoryEntity)

    /**
     * 记一笔浏览。两步必须同事务 —— 否则并发下可能留下「有历史但没有元数据」的行，
     * 而列表用的是内连接，那一行会被整个丢掉。
     */
    @Transaction
    open suspend fun recordViewed(album: AlbumEntity, at: Long) {
        upsertAlbum(album)
        upsertHistory(HistoryEntity(album.aid, at))
    }

    // ---- 进度 ----

    @Upsert
    abstract suspend fun upsertProgress(progress: ProgressEntity)

    @Query("SELECT * FROM reading_progress WHERE aid = :aid")
    abstract suspend fun progressOf(aid: Long): ProgressEntity?

    // ---- 收藏 ----

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertFavorite(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE aid = :aid")
    abstract suspend fun deleteFavorite(aid: Long)

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE aid = :aid)")
    abstract fun observeFavorite(aid: Long): Flow<Boolean>

    /** 收藏一个还没进过详情页的作品时，也得先把元数据补上，否则列表里看不到它。 */
    @Transaction
    open suspend fun setFavorite(album: AlbumEntity?, aid: Long, favorite: Boolean, at: Long) {
        if (album != null) upsertAlbum(album)
        if (favorite) {
            insertFavorite(FavoriteEntity(aid, at))
        } else {
            deleteFavorite(aid)
        }
    }

    // ---- 三条列表 ----

    /**
     * 浏览记录。**按「最近读过」排**：读过就按进度更新时间，没读过才回落到进详情页的时间。
     * 这样「继续阅读」和「刚看过的」自然浮到顶上，不需要再单开一条查询。
     */
    @Query(
        """
        SELECT a.*, p.pageIndex AS pageIndex, p.pageCount AS pageCount,
               p.updatedAt AS readAt, h.viewedAt AS viewedAt
        FROM browse_history h
        JOIN albums a ON a.aid = h.aid
        LEFT JOIN reading_progress p ON p.aid = a.aid
        ORDER BY COALESCE(p.updatedAt, h.viewedAt) DESC
        """,
    )
    abstract fun observeHistory(): Flow<List<ShelfRow>>

    @Query(
        """
        SELECT a.*, p.pageIndex AS pageIndex, p.pageCount AS pageCount,
               p.updatedAt AS readAt, h.viewedAt AS viewedAt
        FROM favorites f
        JOIN albums a ON a.aid = f.aid
        LEFT JOIN reading_progress p ON p.aid = a.aid
        LEFT JOIN browse_history h ON h.aid = a.aid
        ORDER BY f.addedAt DESC
        """,
    )
    abstract fun observeFavorites(): Flow<List<ShelfRow>>
}
