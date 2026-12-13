package com.nekotoon.app.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** 官方书架收藏镜像表，独立于本地 `favorites` / `albums`。 */
@Entity(tableName = "official_favorites")
data class OfficialFavoriteEntity(
    @PrimaryKey val aid: Long,
    val title: String,
    val cover: String,
    val category: String = "",
    val pages: Int = 0,
    val isSeries: Boolean = false,
    val seriesStatus: Int = 0,
    val hasMtr: Boolean = false,
    val hasMcolor: Boolean = false,
    /** 官方单分组 ID；0 表示未分组（默认收藏夹）。 */
    val favcid: Long = 0L,
    /** 收藏时间（毫秒）。 */
    val favTime: Long = 0L,
)

/** 官方收藏分类镜像表，独立于本地 `favorite_groups`。 */
@Entity(tableName = "official_favclasses")
data class OfficialFavClassEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val sortOrder: Int = 0,
)

/** 官方浏览记录镜像表，独立于本地 `browse_history`。 */
@Entity(tableName = "official_history")
data class OfficialHistoryEntity(
    @PrimaryKey val aid: Long,
    val title: String,
    val cover: String,
    val category: String = "",
    val pages: Int = 0,
    val isSeries: Boolean = false,
    val seriesStatus: Int = 0,
    val hasMtr: Boolean = false,
    val hasMcolor: Boolean = false,
    val viewedAt: Long = 0L,
    /** 服务端返回的顺序序号（越小越新），用于在 viewedAt 缺失或相同时保持服务端顺序。 */
    val sortOrder: Int = 0,
    val readChIdx: Int = 0,
)

@Dao
abstract class OfficialShelfDao {

    // ---- 收藏 ----

    @Query("SELECT * FROM official_favorites ORDER BY favTime DESC, aid DESC")
    abstract fun observeFavorites(): Flow<List<OfficialFavoriteEntity>>

    /** 官方收藏列表（附带本地阅读进度与合集进度，供书架卡片显示进度条）。 */
    @Query(
        """
        SELECT f.aid AS aid, f.title AS title, f.cover AS cover, f.category AS category,
               f.pages AS pages, '' AS author, f.favTime AS updatedAt,
               f.isSeries AS isSeries, f.seriesStatus AS seriesStatus,
               f.hasMtr AS hasMtr, f.hasMcolor AS hasMcolor,
               p.pageIndex AS pageIndex, p.pageCount AS pageCount,
               COALESCE(sp.updatedAt, p.updatedAt) AS readAt,
               h.viewedAt AS viewedAt,
               CASE WHEN f.favTime > 0 THEN f.favTime ELSE NULL END AS addedAt,
               sp.chapterAid AS seriesChapterAid, sp.chapterIdx AS seriesChapterIdx,
               cp.pageIndex AS seriesPageIndex, cp.pageCount AS seriesPageCount
        FROM official_favorites f
        LEFT JOIN reading_progress p ON p.aid = f.aid
        LEFT JOIN official_history h ON h.aid = f.aid
        LEFT JOIN series_progress sp ON sp.sid = f.aid
        LEFT JOIN reading_progress cp ON cp.aid = sp.chapterAid
        ORDER BY f.favTime DESC, f.aid DESC
        """,
    )
    abstract fun observeFavoriteRows(): Flow<List<ShelfRow>>

    @Query("SELECT aid FROM official_favorites")
    abstract fun observeFavoriteIds(): Flow<List<Long>>

    @Query("SELECT EXISTS(SELECT 1 FROM official_favorites WHERE aid = :aid)")
    abstract fun observeFavorite(aid: Long): Flow<Boolean>

    @Query("SELECT favcid FROM official_favorites WHERE aid = :aid")
    abstract fun observeFavcidOf(aid: Long): Flow<Long?>

    @Query("SELECT * FROM official_favorites WHERE aid = :aid")
    abstract suspend fun favoriteOf(aid: Long): OfficialFavoriteEntity?

    @Query("SELECT aid FROM official_favorites")
    abstract suspend fun allFavoriteIdsOnce(): List<Long>

    @Upsert
    abstract suspend fun upsertFavorites(items: List<OfficialFavoriteEntity>)

    @Upsert
    abstract suspend fun upsertFavorite(item: OfficialFavoriteEntity)

    @Query("DELETE FROM official_favorites WHERE aid = :aid")
    abstract suspend fun deleteFavorite(aid: Long)

    @Query("DELETE FROM official_favorites WHERE aid IN (:aids)")
    abstract suspend fun deleteFavorites(aids: List<Long>)

    @Query("UPDATE official_favorites SET favcid = :favcid WHERE aid = :aid")
    abstract suspend fun updateFavcid(aid: Long, favcid: Long)

    @Query("UPDATE official_favorites SET favcid = 0 WHERE favcid = :favcid")
    abstract suspend fun clearFavcid(favcid: Long)

    @Query("DELETE FROM official_favorites")
    abstract suspend fun clearAllFavorites()

    @Transaction
    open suspend fun replaceAllFavorites(items: List<OfficialFavoriteEntity>) {
        clearAllFavorites()
        if (items.isNotEmpty()) upsertFavorites(items)
    }

    /** 增量合并：写入变更项，按服务端返回的当前全量 id 映射删除已移除项并校正分类归属。 */
    @Transaction
    open suspend fun mergeIncrementalFavorites(
        changed: List<OfficialFavoriteEntity>,
        serverIdMap: Map<Long, Long?>?,
    ) {
        if (changed.isNotEmpty()) upsertFavorites(changed)
        if (serverIdMap != null) {
            val localIds = allFavoriteIdsOnce()
            val removed = localIds.filter { it !in serverIdMap }
            // 分批删除，避开 SQLite 999 绑定参数上限
            removed.chunked(500).forEach { batch -> deleteFavorites(batch) }
            serverIdMap.forEach { (aid, favcid) ->
                if (favcid != null) updateFavcid(aid, favcid)
            }
        }
    }

    // ---- 收藏分类 ----

    @Query("SELECT * FROM official_favclasses ORDER BY sortOrder ASC, id ASC")
    abstract fun observeFavClasses(): Flow<List<OfficialFavClassEntity>>

    @Query("SELECT * FROM official_favclasses ORDER BY sortOrder ASC, id ASC")
    abstract suspend fun allFavClassesOnce(): List<OfficialFavClassEntity>

    @Query("DELETE FROM official_favclasses")
    abstract suspend fun clearAllFavClasses()

    @Upsert
    abstract suspend fun upsertFavClasses(items: List<OfficialFavClassEntity>)

    @Transaction
    open suspend fun replaceAllFavClasses(items: List<OfficialFavClassEntity>) {
        clearAllFavClasses()
        if (items.isNotEmpty()) upsertFavClasses(items)
    }

    // ---- 浏览记录 ----

    @Query("SELECT * FROM official_history ORDER BY sortOrder ASC, viewedAt DESC, aid DESC")
    abstract fun observeHistory(): Flow<List<OfficialHistoryEntity>>

    /** 官方浏览记录列表（附带本地阅读进度与合集进度，供书架卡片显示进度条与续读）。 */
    @Query(
        """
        SELECT h.aid AS aid, h.title AS title, h.cover AS cover, h.category AS category,
               h.pages AS pages, '' AS author, h.viewedAt AS updatedAt,
               h.isSeries AS isSeries, h.seriesStatus AS seriesStatus,
               h.hasMtr AS hasMtr, h.hasMcolor AS hasMcolor,
               p.pageIndex AS pageIndex, p.pageCount AS pageCount,
               COALESCE(sp.updatedAt, p.updatedAt) AS readAt,
               CASE WHEN h.viewedAt > 0 THEN h.viewedAt ELSE NULL END AS viewedAt,
               NULL AS addedAt,
               sp.chapterAid AS seriesChapterAid,
               COALESCE(sp.chapterIdx, CASE WHEN h.isSeries = 1 AND h.readChIdx > 0 THEN h.readChIdx ELSE NULL END) AS seriesChapterIdx,
               cp.pageIndex AS seriesPageIndex, cp.pageCount AS seriesPageCount
        FROM official_history h
        LEFT JOIN reading_progress p ON p.aid = h.aid
        LEFT JOIN series_progress sp ON sp.sid = h.aid
        LEFT JOIN reading_progress cp ON cp.aid = sp.chapterAid
        ORDER BY h.sortOrder ASC, h.viewedAt DESC, h.aid DESC
        """,
    )
    abstract fun observeHistoryRows(): Flow<List<ShelfRow>>

    @Query("SELECT * FROM official_history WHERE aid = :aid")
    abstract suspend fun historyOf(aid: Long): OfficialHistoryEntity?

    @Query("SELECT MIN(sortOrder) FROM official_history")
    abstract suspend fun minHistorySortOrder(): Int?

    @Upsert
    abstract suspend fun upsertHistoryOne(item: OfficialHistoryEntity)

    @Upsert
    abstract suspend fun upsertHistory(items: List<OfficialHistoryEntity>)

    /** 将刚看过/读过的作品置顶写入官方浏览记录镜像（sortOrder 取当前最小值 - 1）。 */
    @Transaction
    open suspend fun touchHistory(item: OfficialHistoryEntity) {
        val topOrder = (minHistorySortOrder() ?: 0) - 1
        upsertHistoryOne(item.copy(sortOrder = topOrder))
    }

    @Query("DELETE FROM official_history WHERE aid = :aid")
    abstract suspend fun deleteHistory(aid: Long)

    @Query("DELETE FROM official_history WHERE aid IN (:aids)")
    abstract suspend fun deleteHistoryMany(aids: List<Long>)

    @Query("DELETE FROM official_history")
    abstract suspend fun clearAllHistory()

    @Transaction
    open suspend fun replaceAllHistory(items: List<OfficialHistoryEntity>) {
        clearAllHistory()
        if (items.isNotEmpty()) upsertHistory(items)
    }

    @Transaction
    open suspend fun clearAll() {
        clearAllFavorites()
        clearAllFavClasses()
        clearAllHistory()
    }
}
