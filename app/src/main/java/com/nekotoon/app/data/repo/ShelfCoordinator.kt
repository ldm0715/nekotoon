package com.nekotoon.app.data.repo

import com.nekotoon.app.data.db.AlbumEntity
import com.nekotoon.app.data.db.FavoriteGroupEntity
import com.nekotoon.app.data.db.FavoriteGroupMemberEntity
import com.nekotoon.app.data.db.ShelfRow
import com.nekotoon.app.data.prefs.SettingsStore
import com.nekotoon.app.data.prefs.ShelfMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf

/**
 * 书架统一门面：按当前 [ShelfMode] 在本地书架（[LibraryRepo]）与官方书架（[OfficialShelfRepo]）
 * 之间完全独立路由，两边底层表互不干扰。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ShelfCoordinator(
    private val settings: SettingsStore,
    private val local: LibraryRepo,
    private val official: OfficialShelfRepo,
) {
    val mode: Flow<ShelfMode> = settings.shelfMode

    val officialSyncState: StateFlow<OfficialSyncState> = official.syncState

    val officialSyncMeta: Flow<SettingsStore.OfficialSyncMeta> = official.syncMeta

    suspend fun currentMode(): ShelfMode = settings.shelfMode.first()

    // ---- 响应式观测 ----

    fun observeFavorites(): Flow<List<ShelfRow>> = settings.shelfMode.flatMapLatest { m ->
        when (m) {
            ShelfMode.LOCAL -> local.observeFavorites()
            ShelfMode.OFFICIAL -> official.observeFavorites()
        }
    }

    fun observeFavoriteIds(): Flow<Set<Long>> = settings.shelfMode.flatMapLatest { m ->
        when (m) {
            ShelfMode.LOCAL -> local.observeFavoriteIds()
            ShelfMode.OFFICIAL -> official.observeFavoriteIds()
        }
    }

    fun observeFavorite(aid: Long): Flow<Boolean> = settings.shelfMode.flatMapLatest { m ->
        when (m) {
            ShelfMode.LOCAL -> local.observeFavorite(aid)
            ShelfMode.OFFICIAL -> official.observeFavorite(aid)
        }
    }

    fun observeGroups(): Flow<List<FavoriteGroupEntity>> = settings.shelfMode.flatMapLatest { m ->
        when (m) {
            ShelfMode.LOCAL -> local.observeGroups()
            ShelfMode.OFFICIAL -> official.observeGroups()
        }
    }

    fun observeMemberships(): Flow<List<FavoriteGroupMemberEntity>> = settings.shelfMode.flatMapLatest { m ->
        when (m) {
            ShelfMode.LOCAL -> local.observeMemberships()
            ShelfMode.OFFICIAL -> official.observeMemberships()
        }
    }

    fun observeGroupIdsOf(aid: Long): Flow<List<Long>> = settings.shelfMode.flatMapLatest { m ->
        when (m) {
            ShelfMode.LOCAL -> local.observeGroupIdsOf(aid)
            ShelfMode.OFFICIAL -> official.observeGroupIdsOf(aid)
        }
    }

    fun observeHistory(): Flow<List<ShelfRow>> = settings.shelfMode.flatMapLatest { m ->
        when (m) {
            ShelfMode.LOCAL -> local.observeHistory()
            ShelfMode.OFFICIAL -> official.observeHistory()
        }
    }

    /** 当前模式下的默认收藏分组 ID（仅官方单分组模式启用，本地模式恒为 0）。 */
    fun observeDefaultGroupId(): Flow<Long> = settings.shelfMode.flatMapLatest { m ->
        when (m) {
            ShelfMode.LOCAL -> flowOf(0L)
            ShelfMode.OFFICIAL -> settings.officialDefaultFavcid
        }
    }

    /** 当前模式下上次在分组弹窗中选中的分组 ID（仅官方单分组模式启用，本地模式恒为 0）。 */
    fun observeLastGroupId(): Flow<Long> = settings.shelfMode.flatMapLatest { m ->
        when (m) {
            ShelfMode.LOCAL -> flowOf(0L)
            ShelfMode.OFFICIAL -> settings.officialLastFavcid
        }
    }

    // ---- 写入动作（按模式分派） ----

    suspend fun setFavorite(aid: Long, album: AlbumEntity?, favorite: Boolean) {
        when (currentMode()) {
            ShelfMode.LOCAL -> local.setFavorite(aid, album, favorite)
            ShelfMode.OFFICIAL -> official.setFavorite(aid, album, favorite)
        }
    }

    suspend fun setGroups(
        aid: Long,
        album: AlbumEntity?,
        ids: Set<Long>,
        newNames: List<String> = emptyList(),
    ) {
        when (currentMode()) {
            ShelfMode.LOCAL -> local.setGroups(aid, album, ids, newNames)
            ShelfMode.OFFICIAL -> official.setSingleGroup(
                aid = aid,
                album = album,
                groupId = ids.firstOrNull(),
                newGroupName = newNames.firstOrNull(),
            )
        }
    }

    suspend fun addFavorites(
        aids: List<Long>,
        albums: List<AlbumEntity> = emptyList(),
        ids: Set<Long> = emptySet(),
        newNames: List<String> = emptyList(),
    ) {
        when (currentMode()) {
            ShelfMode.LOCAL -> local.addFavorites(aids, albums, ids, newNames)
            ShelfMode.OFFICIAL -> official.addFavoritesBatch(
                aids = aids,
                albums = albums,
                groupId = ids.firstOrNull(),
                newGroupName = newNames.firstOrNull(),
            )
        }
    }

    suspend fun removeFromGroup(groupId: Long, aids: List<Long>) {
        when (currentMode()) {
            ShelfMode.LOCAL -> local.removeFromGroup(groupId, aids)
            ShelfMode.OFFICIAL -> official.removeFromGroupBatch(aids)
        }
    }

    suspend fun unfavorite(aids: List<Long>) {
        when (currentMode()) {
            ShelfMode.LOCAL -> local.unfavorite(aids)
            ShelfMode.OFFICIAL -> official.unfavoriteBatch(aids)
        }
    }

    suspend fun createGroup(name: String): Long = when (currentMode()) {
        ShelfMode.LOCAL -> local.createGroup(name)
        ShelfMode.OFFICIAL -> official.createGroup(name)
    }

    suspend fun renameGroup(id: Long, name: String) {
        when (currentMode()) {
            ShelfMode.LOCAL -> local.renameGroup(id, name)
            ShelfMode.OFFICIAL -> official.renameGroup(id, name)
        }
    }

    suspend fun deleteGroup(id: Long) {
        when (currentMode()) {
            ShelfMode.LOCAL -> local.deleteGroup(id)
            ShelfMode.OFFICIAL -> official.deleteGroup(id)
        }
    }

    suspend fun forgetHistory(aids: List<Long>) {
        when (currentMode()) {
            ShelfMode.LOCAL -> local.forget(aids)
            ShelfMode.OFFICIAL -> official.deleteHistory(aids)
        }
    }

    suspend fun clearOfficialHistory() {
        official.clearHistory()
    }

    suspend fun syncOfficialFavorites(forceFull: Boolean = false): Result<Unit> =
        official.syncFavorites(forceFull = forceFull)

    suspend fun syncOfficialHistory(): Result<Unit> =
        official.syncHistory()

    suspend fun reportReadMarkIfOfficial(
        aid: Long,
        page: Int,
        album: AlbumEntity? = null,
        readChIdx: Int = 0,
    ) {
        if (currentMode() == ShelfMode.OFFICIAL) {
            official.reportReadMark(aid, page, album = album, readChIdx = readChIdx)
        }
    }

    suspend fun restoreMissingFavoriteIfOfficial(album: AlbumEntity, uid: Long) {
        if (currentMode() == ShelfMode.OFFICIAL) official.restoreMissingFavorite(album, uid)
    }

    /** 详情页拉取成功（服务端已记入官方浏览记录）时同步更新官方浏览记录镜像。 */
    suspend fun recordViewedIfOfficial(album: AlbumEntity) {
        if (currentMode() == ShelfMode.OFFICIAL) {
            official.recordHistoryLocally(album)
        }
    }

    suspend fun clearOfficialMirror() = official.clearMirror()

    /** 从本地或官方镜像表取元数据（不联网），供阅读器顶栏与收藏动作兜底。 */
    suspend fun albumOf(aid: Long): AlbumEntity? =
        local.albumOf(aid) ?: official.albumOf(aid)
}
