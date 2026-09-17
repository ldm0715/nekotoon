package com.wnacgreader.app.data.repo

import com.wnacgreader.app.data.api.dto.AlbumBrief
import com.wnacgreader.app.data.api.dto.AlbumDetail
import com.wnacgreader.app.data.db.AlbumEntity
import com.wnacgreader.app.data.db.LibraryDao
import com.wnacgreader.app.data.db.ProgressEntity
import com.wnacgreader.app.data.db.ShelfRow
import kotlinx.coroutines.flow.Flow

/** 详情的元数据 → 落库实体。 */
fun AlbumDetail.toEntity(now: Long) = AlbumEntity(
    aid = id,
    title = title,
    cover = cover,
    category = category,
    pages = pages,
    author = author,
    updatedAt = now,
)

/** 落库实体 → 列表项，喂给 `AlbumGrid` / `AlbumCard`。 */
fun AlbumEntity.toBrief() = AlbumBrief(
    id = aid,
    title = title,
    cover = cover,
    category = category,
    pages = pages,
)

/**
 * 书架的读写入口。把 DAO 的实体翻成 UI 友好的模型，并**把时间源做成可注入的**，
 * 这样这些逻辑能在 JVM 单测里跑，不需要设备。
 */
class LibraryRepo(
    private val dao: LibraryDao,
    private val now: () -> Long = System::currentTimeMillis,
) {

    fun observeHistory(): Flow<List<ShelfRow>> = dao.observeHistory()

    fun observeFavorites(): Flow<List<ShelfRow>> = dao.observeFavorites()

    fun observeFavorite(aid: Long): Flow<Boolean> = dao.observeFavorite(aid)

    suspend fun progressOf(aid: Long): ProgressEntity? = dao.progressOf(aid)

    suspend fun albumOf(aid: Long): AlbumEntity? = dao.albumOf(aid)

    /** 详情页加载成功时调一次：写元数据 + 记浏览，同事务。 */
    suspend fun recordViewed(detail: AlbumDetail) = dao.recordViewed(detail.toEntity(now()), now())

    /**
     * 进入阅读器、页列表就位后调一次。
     *
     * ⚠️ **只补 `pageIndex = 0` 的空进度行，不覆盖已有进度值** —— 这个方法在 `load()`
     * 成功之后被调用，而 `load()` 已经把恢复值写进 `_pageIndex` 了；这里若无条件写 0，
     * 会把刚从库里读出来的进度原样重置回去。
     */
    suspend fun recordRead(aid: Long, meta: AlbumEntity?, pageCount: Int) {
        if (meta != null) dao.upsertAlbum(meta)
        val existing = dao.progressOf(aid)
        dao.upsertProgress(
            ProgressEntity(
                aid = aid,
                pageIndex = existing?.pageIndex ?: 0,
                pageCount = pageCount,
                updatedAt = now(),
            ),
        )
    }

    suspend fun saveProgress(aid: Long, pageIndex: Int, pageCount: Int) =
        dao.upsertProgress(ProgressEntity(aid, pageIndex, pageCount, now()))

    suspend fun setFavorite(aid: Long, album: AlbumEntity?, favorite: Boolean) =
        dao.setFavorite(album, aid, favorite, now())
}
