package com.nekotoon.app.data.repo

import com.nekotoon.app.data.api.ApiException
import com.nekotoon.app.data.api.WnacgService
import com.nekotoon.app.data.api.apiUrl
import com.nekotoon.app.data.api.dto.OfficialFavClassDto
import com.nekotoon.app.data.api.dto.OfficialFavItemDto
import com.nekotoon.app.data.api.dto.OfficialHistoryItemDto
import com.nekotoon.app.data.api.dto.parseEpochMillisString
import com.nekotoon.app.data.api.unwrap
import com.nekotoon.app.data.db.AlbumEntity
import com.nekotoon.app.data.db.FavoriteGroupEntity
import com.nekotoon.app.data.db.FavoriteGroupMemberEntity
import com.nekotoon.app.data.db.OfficialFavClassEntity
import com.nekotoon.app.data.db.OfficialFavoriteEntity
import com.nekotoon.app.data.db.OfficialHistoryEntity
import com.nekotoon.app.data.db.OfficialShelfDao
import com.nekotoon.app.data.db.ShelfRow
import com.nekotoon.app.data.net.LineManager
import com.nekotoon.app.data.prefs.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 官方书架同步状态（仅内存态，进程重启自动回落空闲）。 */
data class OfficialSyncState(
    val syncing: Boolean = false,
    val historyLoading: Boolean = false,
    val error: String? = null,
)

/**
 * 官方书架数据仓库（收藏、单分组分类、浏览记录、阅读进度上报）。
 *
 * 与本地 `LibraryRepo` 彻底隔离：写入先走官方接口，成功后再更新本地镜像表，
 * 镜像表只负责离线展示、快速检索和封面角标驱动。
 */
class OfficialShelfRepo(
    private val service: WnacgService,
    private val lines: LineManager,
    private val accountRepo: AccountRepo,
    private val dao: OfficialShelfDao,
    private val settings: SettingsStore,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val syncMutex = Mutex()
    private val historyMutex = Mutex()

    private val _syncState = MutableStateFlow(OfficialSyncState())
    val syncState: StateFlow<OfficialSyncState> = _syncState.asStateFlow()

    val syncMeta: Flow<SettingsStore.OfficialSyncMeta> = settings.officialSyncMeta

    // ---- 响应式观测（供 ShelfMode.OFFICIAL 订阅） ----

    fun observeFavorites(): Flow<List<ShelfRow>> =
        dao.observeFavorites().map { rows -> rows.map { it.toShelfRow() } }

    fun observeFavoriteIds(): Flow<Set<Long>> =
        dao.observeFavoriteIds().map { it.toSet() }.distinctUntilChanged()

    fun observeFavorite(aid: Long): Flow<Boolean> = dao.observeFavorite(aid)

    fun observeGroups(): Flow<List<FavoriteGroupEntity>> =
        dao.observeFavClasses().map { list ->
            list.map { c ->
                FavoriteGroupEntity(
                    id = c.id,
                    name = c.name,
                    createdAt = c.sortOrder.toLong(),
                )
            }
        }

    fun observeMemberships(): Flow<List<FavoriteGroupMemberEntity>> =
        dao.observeFavorites().map { rows ->
            rows.mapNotNull { row ->
                if (row.favcid > 0L) FavoriteGroupMemberEntity(groupId = row.favcid, aid = row.aid)
                else null
            }
        }

    fun observeGroupIdsOf(aid: Long): Flow<List<Long>> =
        dao.observeFavcidOf(aid).map { favcid ->
            if (favcid != null && favcid > 0L) listOf(favcid) else emptyList()
        }.distinctUntilChanged()

    fun observeHistory(): Flow<List<ShelfRow>> =
        dao.observeHistory().map { rows -> rows.map { it.toShelfRow() } }

    suspend fun albumOf(aid: Long): AlbumEntity? =
        dao.favoriteOf(aid)?.toShelfRow()?.album ?: dao.historyOf(aid)?.toShelfRow()?.album

    // ---- 同步 ----

    /**
     * 同步官方收藏与分类列表。
     *
     * @param forceFull true 时忽略 since 游标重拉全量并覆盖镜像表。
     */
    suspend fun syncFavorites(forceFull: Boolean = false): Result<Unit> = syncMutex.withLock {
        val user = (accountRepo.state.value as? AccountState.LoggedIn)?.user
            ?: return Result.failure(IllegalStateException("请先登录官方账号"))

        _syncState.value = _syncState.value.copy(syncing = true, error = null)
        return try {
            val prevMeta = settings.officialSyncMeta.first()
            val uidChanged = prevMeta.uid != 0L && prevMeta.uid != user.uid
            if (uidChanged) {
                dao.clearAll()
            }
            val localCount = dao.allFavoriteIdsOnce().size
            // 镜像为空时必须走全量拉取，避免上次异常或首次空写导致 since 已推进而本地永久为空
            val sinceSec = if (
                forceFull || uidChanged || prevMeta.uid != user.uid ||
                prevMeta.sinceSec <= 0L || localCount == 0
            ) {
                0L
            } else {
                (prevMeta.sinceSec - SYNC_OVERLAP_SEC).coerceAtLeast(0L)
            }

            // 1. 拉取收藏分类
            val classes = withAuthRetry {
                lines.withLine { base ->
                    service.favclass(apiUrl(base, "favclass", mapOf("aid" to "0"))).unwrap().list
                }
            }
            val classEntities = classes.toEntities()
            dao.replaceAllFavClasses(classEntities)
            reconcileDefaultFavcid(classEntities)

            // 2. 分页拉取 fav_sync（对齐官方 shelf_sync_v3，上限 60 页防死循环）
            val collected = ArrayList<OfficialFavoriteEntity>()
            var serverIdMap: Map<Long, Long?>? = null
            var serverNowSec = 0L
            var page = 1
            while (page <= MAX_SYNC_PAGES) {
                val params = buildMap {
                    put("page", page.toString())
                    if (sinceSec > 0L) {
                        put("since", sinceSec.toString())
                        put("ids", "1")
                    }
                }
                val data = withAuthRetry {
                    lines.withLine { base ->
                        service.favSync(apiUrl(base, "fav_sync", params)).unwrap()
                    }
                }
                if (data.now > serverNowSec) serverNowSec = data.now
                if (page == 1 && data.ids != null) {
                    serverIdMap = data.ids.associate { it.aid to it.favcid }
                }
                data.list.forEach { dto ->
                    if (dto.id > 0L) collected += dto.toEntity()
                }
                if (!data.has_more || data.list.isEmpty()) break
                page++
            }

            // 3. 落镜像表
            if (sinceSec <= 0L) {
                // 全量同步若 fav_sync 返回空，兜底拉一次 favorites 接口（兼容服务端按分类/旧版返回）
                if (collected.isEmpty()) {
                    val fallback = fetchFavoritesByPages(classes)
                    dao.replaceAllFavorites(fallback)
                } else {
                    dao.replaceAllFavorites(collected)
                }
            } else {
                dao.mergeIncrementalFavorites(collected, serverIdMap)
            }

            val finalNow = now()
            val nextSince = if (serverNowSec > 0L) serverNowSec else finalNow / 1000L
            settings.setOfficialSyncMeta(
                SettingsStore.OfficialSyncMeta(
                    uid = user.uid,
                    sinceSec = nextSince,
                    syncedAtMs = finalNow,
                ),
            )
            _syncState.value = _syncState.value.copy(syncing = false, error = null)
            Result.success(Unit)
        } catch (e: CancellationException) {
            _syncState.value = _syncState.value.copy(syncing = false)
            throw e
        } catch (e: Exception) {
            _syncState.value = _syncState.value.copy(
                syncing = false,
                error = e.message?.takeIf { it.isNotBlank() } ?: "同步失败",
            )
            Result.failure(e)
        }
    }

    /** 刷新官方浏览记录（拉取前几页并替换本地镜像）。 */
    suspend fun syncHistory(maxPages: Int = MAX_HISTORY_PAGES): Result<Unit> = historyMutex.withLock {
        val user = (accountRepo.state.value as? AccountState.LoggedIn)?.user
            ?: return Result.failure(IllegalStateException("请先登录官方账号"))

        _syncState.value = _syncState.value.copy(historyLoading = true, error = null)
        return try {
            val prevMeta = settings.officialSyncMeta.first()
            if (prevMeta.uid != 0L && prevMeta.uid != user.uid) {
                dao.clearAll()
            }
            val collected = LinkedHashMap<Long, OfficialHistoryEntity>()
            var order = 0
            var page = 1
            while (page <= maxPages) {
                val data = withAuthRetry {
                    lines.withLine { base ->
                        service.officialHistory(
                            apiUrl(base, "history", mapOf("page" to page.toString())),
                        ).unwrap()
                    }
                }
                if (data.list.isEmpty()) break
                data.list.forEach { dto ->
                    if (dto.id > 0L && dto.id !in collected) {
                        collected[dto.id] = dto.toEntity(order++)
                    }
                }
                if (!data.has_more && data.list.size < HISTORY_PAGE_SIZE) break
                page++
            }
            dao.replaceAllHistory(collected.values.toList())
            _syncState.value = _syncState.value.copy(historyLoading = false)
            Result.success(Unit)
        } catch (e: CancellationException) {
            _syncState.value = _syncState.value.copy(historyLoading = false)
            throw e
        } catch (e: Exception) {
            _syncState.value = _syncState.value.copy(
                historyLoading = false,
                error = e.message?.takeIf { it.isNotBlank() } ?: "浏览记录同步失败",
            )
            Result.failure(e)
        }
    }

    /** 登出或切换账号时清空官方镜像、同步游标与默认/上次分类绑定。 */
    suspend fun clearMirror() {
        dao.clearAll()
        settings.setOfficialSyncMeta(SettingsStore.OfficialSyncMeta())
        settings.setOfficialDefaultFavcid(0L)
        settings.setOfficialLastFavcid(0L)
        _syncState.value = OfficialSyncState()
    }

    // ---- 收藏写操作（先调官方接口，成功再更新镜像） ----

    /**
     * 加入或取消官方收藏。
     * [favcid] 为 `null` 时按设置页「默认收藏分组」决定（0 = 未分组）；显式传值时以传入为准。
     */
    suspend fun setFavorite(aid: Long, album: AlbumEntity?, favorite: Boolean, favcid: Long? = null) {
        requireLoggedIn()
        if (favorite) {
            val resolvedFavcid = (favcid ?: resolveDefaultFavcid()).coerceAtLeast(0L)
            val fields = buildMap {
                put("aid", aid.toString())
                if (resolvedFavcid > 0L) put("favcid", resolvedFavcid.toString())
            }
            withAuthRetry {
                lines.withLine { base ->
                    service.favAdd(apiUrl(base, "fav_add"), fields).unwrap()
                }
            }
            val existing = dao.favoriteOf(aid)
            val entity = when {
                album != null -> OfficialFavoriteEntity(
                    aid = aid,
                    title = album.title,
                    cover = album.cover,
                    category = album.category,
                    pages = album.pages,
                    isSeries = album.isSeries,
                    seriesStatus = album.seriesStatus,
                    hasMtr = album.hasMtr || (existing?.hasMtr == true),
                    hasMcolor = album.hasMcolor || (existing?.hasMcolor == true),
                    favcid = resolvedFavcid,
                    favTime = existing?.favTime?.takeIf { it > 0L } ?: now(),
                )
                existing != null -> existing.copy(favcid = resolvedFavcid)
                else -> {
                    // 兜底从浏览记录镜像拿元数据，避免列表行或批量收藏出现 "#aid" 占位
                    val fromHist = dao.historyOf(aid)
                    OfficialFavoriteEntity(
                        aid = aid,
                        title = fromHist?.title?.ifBlank { "#$aid" } ?: "#$aid",
                        cover = fromHist?.cover.orEmpty(),
                        category = fromHist?.category.orEmpty(),
                        pages = fromHist?.pages ?: 0,
                        isSeries = fromHist?.isSeries ?: false,
                        seriesStatus = fromHist?.seriesStatus ?: 0,
                        hasMtr = fromHist?.hasMtr ?: false,
                        hasMcolor = fromHist?.hasMcolor ?: false,
                        favcid = resolvedFavcid,
                        favTime = now(),
                    )
                }
            }
            dao.upsertFavorite(entity)
        } else {
            withAuthRetry {
                lines.withLine { base ->
                    service.favDel(apiUrl(base, "fav_del"), aid).unwrap()
                }
            }
            dao.deleteFavorite(aid)
        }
    }

    /**
     * 设置某本作品的官方单分组（官方模型一本书仅属于一个分类，`favcid = 0` 为未分组）。
     * 若传入 [newGroupName]，先新建分类再归入。
     */
    suspend fun setSingleGroup(
        aid: Long,
        album: AlbumEntity?,
        groupId: Long?,
        newGroupName: String? = null,
    ) {
        requireLoggedIn()
        val targetFavcid = if (!newGroupName.isNullOrBlank()) {
            createGroup(newGroupName.trim())
        } else {
            groupId ?: 0L
        }
        val fields = mapOf("aid" to aid.toString(), "favcid" to targetFavcid.toString())
        withAuthRetry {
            lines.withLine { base ->
                service.favAdd(apiUrl(base, "fav_add"), fields).unwrap()
            }
        }
        val existing = dao.favoriteOf(aid)
        if (existing != null) {
            dao.updateFavcid(aid, targetFavcid)
        } else if (album != null) {
            dao.upsertFavorite(
                OfficialFavoriteEntity(
                    aid = aid,
                    title = album.title,
                    cover = album.cover,
                    category = album.category,
                    pages = album.pages,
                    isSeries = album.isSeries,
                    seriesStatus = album.seriesStatus,
                    hasMtr = album.hasMtr,
                    hasMcolor = album.hasMcolor,
                    favcid = targetFavcid,
                    favTime = now(),
                ),
            )
        }
        if (targetFavcid > 0L) settings.setOfficialLastFavcid(targetFavcid)
    }

    /** 批量将作品加入官方收藏并归入指定单分组（串行请求，避免触发服务端限流）。 */
    suspend fun addFavoritesBatch(
        aids: List<Long>,
        albums: List<AlbumEntity>,
        groupId: Long?,
        newGroupName: String? = null,
    ) {
        if (aids.isEmpty()) return
        requireLoggedIn()
        val targetFavcid = if (!newGroupName.isNullOrBlank()) {
            createGroup(newGroupName.trim())
        } else {
            groupId ?: resolveDefaultFavcid()
        }
        val byAid = albums.associateBy { it.aid }
        aids.forEach { aid ->
            setFavorite(aid = aid, album = byAid[aid], favorite = true, favcid = targetFavcid)
        }
        if (targetFavcid > 0L) settings.setOfficialLastFavcid(targetFavcid)
    }

    /** 批量将作品移出当前分类（置为 `favcid = 0` 默认收藏夹）。 */
    suspend fun removeFromGroupBatch(aids: List<Long>) {
        if (aids.isEmpty()) return
        requireLoggedIn()
        aids.forEach { aid ->
            val fields = mapOf("aid" to aid.toString(), "favcid" to "0")
            withAuthRetry {
                lines.withLine { base ->
                    service.favAdd(apiUrl(base, "fav_add"), fields).unwrap()
                }
            }
            dao.updateFavcid(aid, 0L)
        }
    }

    /** 批量取消官方收藏（串行请求）。 */
    suspend fun unfavoriteBatch(aids: List<Long>) {
        if (aids.isEmpty()) return
        requireLoggedIn()
        aids.forEach { aid ->
            setFavorite(aid = aid, album = null, favorite = false)
        }
    }

    // ---- 官方分类管理 ----

    suspend fun createGroup(name: String): Long {
        requireLoggedIn()
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "分组名不能为空" }
        val data = withAuthRetry {
            lines.withLine { base ->
                service.favclassAdd(apiUrl(base, "favclass_add"), trimmed).unwrap()
            }
        }
        if (data.list.isNotEmpty()) {
            dao.replaceAllFavClasses(data.list.toEntities())
        }
        return data.list.lastOrNull { it.name == trimmed }?.id
            ?: data.list.lastOrNull()?.id
            ?: 0L
    }

    suspend fun renameGroup(id: Long, name: String) {
        requireLoggedIn()
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "分组名不能为空" }
        val data = withAuthRetry {
            lines.withLine { base ->
                service.favclassEdit(apiUrl(base, "favclass_edit"), id, trimmed).unwrap()
            }
        }
        if (data.list.isNotEmpty()) {
            dao.replaceAllFavClasses(data.list.toEntities())
        }
    }

    suspend fun deleteGroup(id: Long) {
        requireLoggedIn()
        val data = withAuthRetry {
            lines.withLine { base ->
                service.favclassDel(apiUrl(base, "favclass_del"), id).unwrap()
            }
        }
        dao.clearFavcid(id)
        if (settings.officialDefaultFavcid.first() == id) {
            settings.setOfficialDefaultFavcid(0L)
        }
        if (settings.officialLastFavcid.first() == id) {
            settings.setOfficialLastFavcid(0L)
        }
        if (data.list.isNotEmpty()) {
            dao.replaceAllFavClasses(data.list.toEntities())
        } else {
            // 删掉最后一个分类时服务端可能返回空列表
            dao.clearAllFavClasses()
        }
    }

    // ---- 官方浏览记录写操作 ----

    suspend fun deleteHistory(aids: List<Long>) {
        if (aids.isEmpty()) return
        requireLoggedIn()
        aids.forEach { aid ->
            withAuthRetry {
                lines.withLine { base ->
                    service.historyDel(apiUrl(base, "history_del"), aid).unwrap()
                }
            }
            dao.deleteHistory(aid)
        }
    }

    suspend fun clearHistory() {
        requireLoggedIn()
        withAuthRetry {
            lines.withLine { base ->
                service.historyClear(apiUrl(base, "history_clear")).unwrap()
            }
        }
        dao.clearAllHistory()
    }

    // ---- 阅读进度上报与浏览记录即时写回 ----

    /**
     * 服务端已成功响应（例如 `detail` 加载成功或 `read_mark` 返回 `code == 0`）后，
     * 立刻把该作品置顶写入官方浏览记录镜像，返回书架马上可见，无需重新拉取云端。
     */
    suspend fun recordHistoryLocally(album: AlbumEntity, readChIdx: Int = 0) {
        if (accountRepo.state.value !is AccountState.LoggedIn) return
        val existing = dao.historyOf(album.aid)
        dao.touchHistory(
            OfficialHistoryEntity(
                aid = album.aid,
                title = album.title,
                cover = album.cover,
                category = album.category,
                pages = album.pages,
                isSeries = album.isSeries,
                seriesStatus = album.seriesStatus,
                hasMtr = album.hasMtr || (existing?.hasMtr == true),
                hasMcolor = album.hasMcolor || (existing?.hasMcolor == true),
                viewedAt = now(),
                sortOrder = 0,
                readChIdx = if (readChIdx > 0) readChIdx else (existing?.readChIdx ?: 0),
            ),
        )
    }

    suspend fun reportReadMark(
        aid: Long,
        page: Int,
        album: AlbumEntity? = null,
        readChIdx: Int = 0,
    ) {
        if (accountRepo.state.value !is AccountState.LoggedIn) return
        runCatching {
            val env = withAuthRetry {
                lines.withLine { base ->
                    service.readMark(apiUrl(base, "read_mark"), aid, page.coerceAtLeast(0))
                }
            }
            if (env.code == 0 && album != null) {
                recordHistoryLocally(album, readChIdx = readChIdx)
            }
        }
    }

    // ---- 内部辅助 ----

    /** 读取有效的默认收藏分类 ID：若已设定的分类仍存在则沿用，否则回退 0（未分组）。 */
    private suspend fun resolveDefaultFavcid(): Long {
        val configured = settings.officialDefaultFavcid.first()
        if (configured <= 0L) return 0L
        val classes = dao.allFavClassesOnce()
        return if (classes.any { it.id == configured }) configured else 0L
    }

    /**
     * 同步分类后校验默认分类设置：
     * - 未设置过（0）且账号存在名为「默认分类 / 默認分類」的分类时，自动绑定它；
     * - 已绑定的分类若在服务端被删，自动重置为 0。
     */
    private suspend fun reconcileDefaultFavcid(classes: List<OfficialFavClassEntity>) {
        val configured = settings.officialDefaultFavcid.first()
        if (configured > 0L) {
            if (classes.none { it.id == configured }) {
                settings.setOfficialDefaultFavcid(0L)
            }
            return
        }
        val defaultClass = classes.firstOrNull { isOfficialDefaultClassName(it.name) }
        if (defaultClass != null) {
            settings.setOfficialDefaultFavcid(defaultClass.id)
        }
    }

    /** 兜底路径：通过 `act=favorites` 逐页拉取全量收藏（含各分类归属）。 */
    private suspend fun fetchFavoritesByPages(
        classes: List<OfficialFavClassDto>,
    ): List<OfficialFavoriteEntity> {
        val byAid = LinkedHashMap<Long, OfficialFavoriteEntity>()
        // 先拉各分类以准确填充 favcid
        val targetCids = buildList {
            classes.forEach { if (it.id > 0L) add(it.id) }
            add(0L)
        }
        for (cid in targetCids) {
            var page = 1
            while (page <= MAX_FALLBACK_PAGES) {
                val data = withAuthRetry {
                    lines.withLine { base ->
                        service.officialFavorites(
                            apiUrl(
                                base,
                                "favorites",
                                mapOf("page" to page.toString(), "favcid" to cid.toString()),
                            ),
                        ).unwrap()
                    }
                }
                if (data.list.isEmpty()) break
                data.list.forEach { dto ->
                    if (dto.id > 0L && dto.id !in byAid) {
                        val entity = dto.toEntity()
                        byAid[dto.id] = if (entity.favcid == 0L && cid > 0L) {
                            entity.copy(favcid = cid)
                        } else {
                            entity
                        }
                    }
                }
                val totalPages = if (data.pages > 0) data.pages else (data.total + 19) / 20
                if (totalPages > 0 && page >= totalPages) break
                if (data.list.size < FAVORITES_PAGE_SIZE) break
                page++
            }
        }
        return byAid.values.toList()
    }

    private fun requireLoggedIn() {
        if (accountRepo.state.value !is AccountState.LoggedIn) {
            throw IllegalStateException("请先登录官方账号")
        }
    }

    private suspend fun <T> withAuthRetry(block: suspend () -> T): T = try {
        block()
    } catch (e: ApiException) {
        if (e.code == UNAUTHORIZED && accountRepo.reloginOnce()) block() else throw e
    }

    companion object {
        private const val UNAUTHORIZED = 401
        private const val MAX_SYNC_PAGES = 60
        private const val SYNC_OVERLAP_SEC = 60L
        private const val MAX_HISTORY_PAGES = 5
        private const val HISTORY_PAGE_SIZE = 20
        private const val MAX_FALLBACK_PAGES = 20
        private const val FAVORITES_PAGE_SIZE = 20
    }
}

/** 识别官方账号常见的默认分类名（简繁体兼容）。 */
internal fun isOfficialDefaultClassName(name: String): Boolean {
    val trimmed = name.trim()
    return trimmed == "默认分类" || trimmed == "默認分類" || trimmed == "默认收藏" || trimmed == "默認收藏"
}

private fun List<OfficialFavClassDto>.toEntities(): List<OfficialFavClassEntity> =
    mapIndexedNotNull { idx, dto ->
        if (dto.id > 0L) OfficialFavClassEntity(id = dto.id, name = dto.name, sortOrder = idx)
        else null
    }

private fun OfficialFavItemDto.toEntity(): OfficialFavoriteEntity = OfficialFavoriteEntity(
    aid = id,
    title = title,
    cover = cover,
    category = category,
    pages = pages,
    isSeries = is_series,
    seriesStatus = series_status,
    hasMtr = has_mtr,
    hasMcolor = has_mcolor,
    favcid = favcid,
    favTime = favTime,
)

private fun OfficialHistoryItemDto.toEntity(sortOrder: Int): OfficialHistoryEntity = OfficialHistoryEntity(
    aid = id,
    title = title,
    cover = cover,
    category = category,
    pages = pages,
    isSeries = is_series,
    seriesStatus = series_status,
    hasMtr = has_mtr,
    hasMcolor = has_mcolor,
    viewedAt = parseEpochMillisString(viewTime),
    sortOrder = sortOrder,
    readChIdx = readChIdx,
)

private fun OfficialFavoriteEntity.toShelfRow(): ShelfRow = ShelfRow(
    album = AlbumEntity(
        aid = aid,
        title = title,
        cover = cover,
        category = category,
        pages = pages,
        isSeries = isSeries,
        seriesStatus = seriesStatus,
        hasMtr = hasMtr,
        hasMcolor = hasMcolor,
    ),
    addedAt = favTime.takeIf { it > 0L },
)

private fun OfficialHistoryEntity.toShelfRow(): ShelfRow = ShelfRow(
    album = AlbumEntity(
        aid = aid,
        title = title,
        cover = cover,
        category = category,
        pages = pages,
        isSeries = isSeries,
        seriesStatus = seriesStatus,
        hasMtr = hasMtr,
        hasMcolor = hasMcolor,
    ),
    viewedAt = viewedAt.takeIf { it > 0L },
    seriesChapterIdx = readChIdx.takeIf { isSeries && it > 0 },
)
