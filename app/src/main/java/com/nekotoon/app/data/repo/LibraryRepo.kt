package com.nekotoon.app.data.repo

import androidx.room.withTransaction
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.api.dto.AlbumDetail
import com.nekotoon.app.data.backup.BackupPart
import com.nekotoon.app.data.backup.combineBackup
import com.nekotoon.app.data.db.AlbumEntity
import com.nekotoon.app.data.db.BackupSnapshot
import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.data.db.FavoriteGroupEntity
import com.nekotoon.app.data.db.FavoriteGroupMemberEntity
import com.nekotoon.app.data.db.FavoriteTagEntity
import com.nekotoon.app.data.db.FavoriteTagGroupEntity
import com.nekotoon.app.data.db.LibraryDatabase
import com.nekotoon.app.data.db.ProgressEntity
import com.nekotoon.app.data.db.SeriesProgressEntity
import com.nekotoon.app.data.db.ShelfRow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** 详情的元数据 → 落库实体。 */
fun AlbumDetail.toEntity(now: Long) = AlbumEntity(
    aid = id,
    title = title,
    cover = cover,
    category = category,
    pages = if (is_series) chapterCount else pages,
    author = author,
    updatedAt = now,
    isSeries = is_series,
    seriesStatus = series_status,
    hasMtr = has_mtr,
    hasMcolor = has_mcolor,
)

/** 落库实体 → 列表项，喂给 `AlbumGrid` / `AlbumCard`。 */
fun AlbumEntity.toBrief() = AlbumBrief(
    id = aid,
    title = title,
    cover = cover,
    category = category,
    pages = pages,
    is_series = isSeries,
    series_status = seriesStatus,
    has_mtr = hasMtr,
    has_mcolor = hasMcolor,
)

/**
 * 下载记录 → 元数据行。给**从没进过详情页**的书兜底：从列表页的 ⬇ 直接入队下载的书
 * （`addAlbumToQueue`）没人写过 `albums` 那一行。
 *
 * `category` / `author` 走默认空串 —— 下载表里没有这两列，界面按「空白整块不显示」处理。
 * `cover` 是原始 `*.wnacg.download` URL，同 [DownloadEntity.cover] 的契约。
 */
fun DownloadEntity.toAlbumEntity(now: Long = System.currentTimeMillis()) = AlbumEntity(
    aid = aid,
    title = title,
    cover = cover,
    pages = pageCount,
    updatedAt = now,
)

/**
 * 收藏列「不筛」那一行的名字。**只用来显示** —— 判据永远是
 * `FavoriteGroupItem.filter == GroupFilter.All`，不要拿这个字符串做匹配。
 */
const val ALL_GROUP_NAME = "全部"

/** 「一个分组都没归」那一行的名字。同 [ALL_GROUP_NAME]，只用来显示。 */
const val UNGROUPED_GROUP_NAME = "未分组"

/**
 * 收藏列的筛选取值。
 *
 * 前两个是**合成的取值**，不是 `favorite_groups` 里的行：`All` 是落地值（不筛），
 * `Ungrouped` 只存在于筛选侧 —— 一本作品「不属于任何分组」不是一个分组，
 * 它在归属侧的表达就是「一个都不勾」。
 */
sealed interface GroupFilter {
    data object All : GroupFilter

    data object Ungrouped : GroupFilter

    data class In(val groupId: Long) : GroupFilter
}

/**
 * 筛选弹层的一行。
 *
 * [filter] 是三态取值的唯一表达，弹层的高亮、工具栏 chip 的文案、列表的过滤都拿它对齐。
 */
data class FavoriteGroupItem(
    val filter: GroupFilter,
    val name: String,
    val count: Int = 0,
) {
    /** 用户分组的 id。合成的「全部」「未分组」没有 id，`⋯` 管理菜单也不给它们。 */
    val id: Long? get() = (filter as? GroupFilter.In)?.groupId
}

/**
 * 合成弹层的行：`「全部」+「未分组」+ 用户分组`。
 *
 * ⚠️ 数量按**收藏集**反着算，不按成员表算。`favorite_group_members` 里可能残留指向
 * 已取消收藏作品的孤儿行（正是 `LibraryDao.setFavorite` 里那条级联清理要防的东西），
 * 那些行在列表里根本不会出现，算进来就会出现「弹层说 5 本、点进去 4 本」。
 * 反着遍历收藏集，顺带把孤儿行自然滤掉。
 *
 * @param memberships aid → 它所属的分组 id
 * @param favoriteAids 当前收藏的全集
 */
fun buildGroupItems(
    groups: List<FavoriteGroupEntity>,
    memberships: Map<Long, Set<Long>>,
    favoriteAids: Set<Long>,
): List<FavoriteGroupItem> {
    val counts = HashMap<Long, Int>()
    var ungrouped = 0
    favoriteAids.forEach { aid ->
        val mine = memberships[aid].orEmpty()
        if (mine.isEmpty()) ungrouped++
        mine.forEach { gid -> counts[gid] = (counts[gid] ?: 0) + 1 }
    }
    return buildList {
        // 「全部」恒排第一 —— 它是「不筛」，不给它留位置就没地方退回全量了
        add(FavoriteGroupItem(GroupFilter.All, ALL_GROUP_NAME, favoriteAids.size))
        add(FavoriteGroupItem(GroupFilter.Ungrouped, UNGROUPED_GROUP_NAME, ungrouped))
        groups.forEach { add(FavoriteGroupItem(GroupFilter.In(it.id), it.name, counts[it.id] ?: 0)) }
    }
}

/**
 * 收藏页的筛选。
 *
 * `All` 直接返回原列表本身。其余情况只保留命中的行，**顺序沿用收藏列表的顺序**
 * （`favorites.addedAt` 倒序）—— 同一本作品在各个取值下的相对位置因此是一致的。
 */
fun favoritesInFilter(
    rows: List<ShelfRow>,
    memberships: Map<Long, Set<Long>>,
    filter: GroupFilter,
): List<ShelfRow> = when (filter) {
    GroupFilter.All -> rows
    GroupFilter.Ungrouped -> rows.filter { memberships[it.album.aid].isNullOrEmpty() }
    is GroupFilter.In -> rows.filter { filter.groupId in memberships[it.album.aid].orEmpty() }
}

/**
 * 卡片左下角那个分组名胶囊。
 *
 * 一本作品可以同时属于多个分组，卡片上放不下全部 —— 所以显示**第一个**（`groups` 顺序
 * 里最早建的那个分组），后面用 `|` 隔开补一个 `+N` 说明它还在别处。假装只有一个才是真的在骗人。
 *
 * ⚠️ 那条 `|` 不能省：直接写「本子 +1」会被读成分组名的一部分。
 *
 * 顺序只能按分组的创建时间算：成员表里没记「什么时候加进去的」。
 */
fun groupLabelOf(
    groups: List<FavoriteGroupItem>,
    memberships: Map<Long, Set<Long>>,
    aid: Long,
): String? {
    val mine = memberships[aid].orEmpty()
    val names = groups.mapNotNull { item -> item.id?.takeIf { it in mine }?.let { item.name } }
    val first = names.firstOrNull() ?: return null
    return if (names.size > 1) "$first | +${names.size - 1}" else first
}

/**
 * 书架的读写入口。把 DAO 的实体翻成 UI 友好的模型，并**把时间源做成可注入的**，
 * 这样这些逻辑能在 JVM 单测里跑，不需要设备。
 */
class LibraryRepo(
    private val database: LibraryDatabase,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val dao = database.libraryDao()

    fun observeHistory(): Flow<List<ShelfRow>> = dao.observeHistory()

    fun observeFavorites(): Flow<List<ShelfRow>> = dao.observeFavorites()

    fun observeFavorite(aid: Long): Flow<Boolean> = dao.observeFavorite(aid)

    /**
     * 全部收藏的 aid，给列表页的封面角标做命中判断。
     *
     * `distinctUntilChanged()` 是给下游的 Compose 用的：这个集合只在收藏 / 取消收藏时
     * 才真的变，但 Room 每次写 `favorites` 都会推一版新的 `List`。不挡掉的话，
     * 读它的每一张卡片都会跟着那个中间态重组一次。
     */
    fun observeFavoriteIds(): Flow<Set<Long>> =
        dao.observeFavoriteIds().map { it.toSet() }.distinctUntilChanged()

    fun observeGroups(): Flow<List<FavoriteGroupEntity>> = dao.observeGroups()

    fun observeMemberships(): Flow<List<FavoriteGroupMemberEntity>> = dao.observeMemberships()

    fun observeGroupIdsOf(aid: Long): Flow<List<Long>> = dao.observeGroupIdsOf(aid)

    /** 带分组归属的标签行。书架「标签」列按它分抽屉。 */
    fun observeTagRows(): Flow<List<FavoriteTagEntity>> =
        dao.observeTags().distinctUntilChanged()

    fun observeTagGroups(): Flow<List<FavoriteTagGroupEntity>> = dao.observeTagGroups()

    suspend fun createTagGroup(name: String): Long =
        dao.insertTagGroup(FavoriteTagGroupEntity(name = name.trim(), createdAt = now()))

    suspend fun renameTagGroup(id: Long, name: String) = dao.renameTagGroup(id, name.trim())

    /** 解散分组：里面的标签退回「未分组」，**不取消收藏**。 */
    suspend fun deleteTagGroup(id: Long) = dao.deleteTagGroup(id)

    /** 把标签移进 [groupId]；`null` = 移回未分组。 */
    suspend fun setTagGroup(name: String, groupId: Long?) = dao.setTagGroup(name, groupId)

    /**
     * 详情页「收藏标签」弹层保存时一并归组：[groupByTag] 是**标签名 → 分组名**
     * （`null` = 未分组）。分组名里出现本地没有的，当场新建。
     *
     * 只处理传入的标签 —— 弹层之外的标签的归属不动。
     */
    suspend fun applyTagGroups(groupByTag: Map<String, String?>) {
        if (groupByTag.isEmpty()) return

        val idByName = LinkedHashMap<String, Long>()
        dao.allTagGroupsOnce()
            .sortedWith(compareBy({ it.createdAt }, { it.id }))
            .forEach { idByName.putIfAbsent(it.name, it.id) }

        groupByTag.values.filterNotNull().distinct()
            .filterNot { it in idByName }
            .forEach { name ->
                idByName[name] = dao.insertTagGroup(
                    FavoriteTagGroupEntity(name = name, createdAt = now()),
                )
            }

        groupByTag.forEach { (tag, groupName) ->
            dao.setTagGroup(tag, groupName?.let { idByName[it] })
        }
    }

    /**
     * 保存「这本作品标签里的哪些处于已收藏状态」。
     *
     * [favorited] 传弹层打开时的预勾选集合 —— 增删按**相对它的差值**算，
     * 理由见 [tagSelectionChange]。候选范围之外的标签不受影响。
     */
    suspend fun setFavoriteTags(
        candidates: List<String>,
        favorited: Set<String>,
        selected: Set<String>,
    ) {
        val change = tagSelectionChange(candidates, favorited, selected)
        if (change.isEmpty) return
        val at = now()
        dao.applyTagSelection(
            add = change.add.map { FavoriteTagEntity(name = it, addedAt = at) },
            remove = change.remove,
        )
    }

    /** 手动收藏一个标签（分组菜单「添加标签」）。 */
    suspend fun addFavoriteTag(name: String, groupId: Long?, newGroupName: String? = null) =
        addFavoriteTags(listOf(name), groupId, newGroupName)

    /**
     * 批量收藏标签（搜索历史多选）。
     *
     * [newGroupName] 非空时当场新建这个分组。已收藏过的标签只改归属，不刷新收藏时间。
     */
    suspend fun addFavoriteTags(names: List<String>, groupId: Long?, newGroupName: String? = null) {
        val clean = normalizeTagNames(names)
        if (clean.isEmpty()) return
        val id = newGroupName?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { createTagGroup(it) }
            ?: groupId
        dao.addTags(clean, id, now())
    }

    suspend fun removeFavoriteTag(name: String) {
        val trimmed = name.trim()
        if (trimmed.isNotEmpty()) dao.deleteTag(trimmed)
    }

    /** 批量删除收藏标签。只删「收藏标签」这一份，不动作品收藏。 */
    suspend fun removeFavoriteTags(names: List<String>) {
        val clean = names.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (clean.isNotEmpty()) dao.deleteTags(clean)
    }

    /**
     * 把这几本从「浏览记录」里彻底忘掉：**浏览记录 + 阅读进度一起删**。
     * 不可逆，调用方必须先做二次确认。
     *
     * ⚠️ `aids` 必须非空 —— 理由见 `LibraryDao.forgetAlbums`。
     */
    suspend fun forget(aids: List<Long>) {
        if (aids.isEmpty()) return
        dao.forgetAlbums(aids)
    }

    suspend fun createGroup(name: String) =
        dao.insertGroup(FavoriteGroupEntity(name = name.trim(), createdAt = now()))

    suspend fun renameGroup(id: Long, name: String) = dao.renameGroup(id, name.trim())

    /** 解散分组。里面的作品退回「默认」，**不动收藏本身**。 */
    suspend fun deleteGroup(id: Long) = dao.deleteGroup(id)

    /**
     * 把这几本从**某一个**分组里移出。**不动收藏本身，也不碰别的分组。**
     * ⚠️ `aids` 必须非空 —— 理由见 `LibraryDao.removeMembers`。
     */
    suspend fun removeFromGroup(groupId: Long, aids: List<Long>) {
        if (aids.isEmpty()) return
        dao.removeMembers(groupId, aids)
    }

    /**
     * 批量取消收藏。
     *
     * ⚠️ **必须逐个走 `LibraryDao.setFavorite`，不要另写一条
     * `DELETE FROM favorites WHERE aid IN (...)`。** 那个 `@Transaction` 里除了删
     * `favorites` 还要清 `favorite_group_members` —— 漏掉级联的话，
     * 「取消收藏 → 再收藏」会把作品悄悄放回它原来所有的分组里，而用户以为早就退出了。
     * 那个 bug 修过一次，别修第二次（见 `favorite-groups.md`）。
     *
     * 多几条 UPDATE 而已，这点代价换「只有一条取消收藏的路径」是值的。
     */
    suspend fun unfavorite(aids: List<Long>) {
        val at = now()
        aids.forEach { dao.setFavorite(album = null, aid = it, favorite = false, at = at) }
    }

    /**
     * 批量加入收藏。书架的「浏览记录」/「已缓存」两列多选后走这里。
     *
     * [albums] 是兜底元数据，**只在该 aid 还没进过 `albums` 表时才写**（见
     * `LibraryDao.addFavorites`）；[ids] / [newNames] 是顺带勾的与新建的分组，
     * 只增不减 —— 理由同在那边。
     */
    suspend fun addFavorites(
        aids: List<Long>,
        albums: List<AlbumEntity> = emptyList(),
        ids: Set<Long> = emptySet(),
        newNames: List<String> = emptyList(),
    ) {
        if (aids.isEmpty()) return
        dao.addFavorites(aids, albums, ids, newNames.map { it.trim() }, now())
    }

    /**
     * 保存某本作品的分组归属。
     *
     * [album] 传 `null` 是合法的：书架那条路径上，作品能出现在收藏列表里就说明
     * `albums` 表里已经有它了。
     *
     * [newNames] 是这次顺带新建的分组名 —— 与勾选同一个事务落库（见 `LibraryDao.setGroups`）。
     */
    suspend fun setGroups(
        aid: Long,
        album: AlbumEntity?,
        ids: Set<Long>,
        newNames: List<String> = emptyList(),
    ) = dao.setGroups(album, aid, ids, newNames.map { it.trim() }, now())

    suspend fun progressOf(aid: Long): ProgressEntity? = dao.progressOf(aid)

    suspend fun albumOf(aid: Long): AlbumEntity? = dao.albumOf(aid)

    /** 详情页加载成功时调一次：写元数据 + 记浏览，同事务。 */
    suspend fun recordViewed(detail: AlbumDetail) = dao.recordViewed(detail.toEntity(now()), now())

    /**
     * 进入阅读器、页列表就位后调一次：**记一笔浏览 + 补一条进度行**。
     *
     * 浏览记录不能只靠详情页那条路径写 —— 书架（收藏 / 浏览记录 / 已缓存）点一下是
     * **直接进阅读器**的，压根不经过详情页，那些书就永远进不了浏览记录。
     *
     * [meta] 为 `null` 时**不写浏览记录**：`observeHistory()` 是
     * `browse_history JOIN albums` 的**内连接**，没有元数据的行会连同这一笔一起被丢掉。
     *
     * ⚠️ **只补 `pageIndex = 0` 的空进度行，不覆盖已有进度值** —— 这个方法在 `load()`
     * 成功之后被调用，而 `load()` 已经把恢复值写进 `_pageIndex` 了；这里若无条件写 0，
     * 会把刚从库里读出来的进度原样重置回去。
     */
    suspend fun recordRead(aid: Long, meta: AlbumEntity?, pageCount: Int) {
        val at = now()
        // 元数据 + 浏览记录同事务，理由见 `LibraryDao.recordViewed`
        if (meta != null) dao.recordViewed(meta, at)
        val existing = dao.progressOf(aid)
        dao.upsertProgress(
            ProgressEntity(
                aid = aid,
                pageIndex = existing?.pageIndex ?: 0,
                pageCount = pageCount,
                updatedAt = at,
            ),
        )
    }

    suspend fun seriesProgressOf(sid: Long): SeriesProgressEntity? = dao.seriesProgressOf(sid)

    fun observeSeriesProgress(sid: Long): Flow<SeriesProgressEntity?> = dao.observeSeriesProgress(sid)

    /**
     * 打开合集的某一话时调一次，代替 [recordRead]：
     * 浏览记录与「读到哪一话」都记在**合集**上，章节只补元数据与空进度行，不进浏览记录。
     *
     * [series] 为 `null`（合集元数据没进过库）时不写浏览记录，理由同 [recordRead]。
     */
    suspend fun recordSeriesRead(
        sid: Long,
        series: AlbumEntity?,
        chapter: AlbumEntity?,
        chapterAid: Long,
        chapterIdx: Int,
        pageCount: Int,
    ) {
        val at = now()
        if (series != null) dao.recordViewed(series, at)
        if (chapter != null) dao.upsertAlbum(chapter)
        dao.upsertSeriesProgress(SeriesProgressEntity(sid, chapterAid, chapterIdx, at))
        val existing = dao.progressOf(chapterAid)
        dao.upsertProgress(
            ProgressEntity(chapterAid, existing?.pageIndex ?: 0, pageCount, at),
        )
    }

    suspend fun saveProgress(aid: Long, pageIndex: Int, pageCount: Int) =
        dao.upsertProgress(ProgressEntity(aid, pageIndex, pageCount, now()))

    suspend fun setFavorite(aid: Long, album: AlbumEntity?, favorite: Boolean) =
        dao.setFavorite(album, aid, favorite, now())

    // ---- 备份 / 恢复 ----

    /**
     * 导出用的一致快照。**一个读事务**，理由见 `LibraryDao.backupSnapshot`。
     */
    suspend fun backupSnapshot(parts: Set<BackupPart>): BackupSnapshot = dao.backupSnapshot(
        includeFavorites = BackupPart.FAVORITES in parts,
        includeTags = BackupPart.TAGS in parts,
    )

    /** 复查、替换和结果校验必须在同一事务内完成，任何一步失败都回滚。 */
    internal suspend fun restoreBackup(
        preview: RestorePreview,
        parts: Set<BackupPart>,
        mode: RestoreMode,
    ): ImportCounts = database.withTransaction {
        val current = backupSnapshot(parts)
        val files = preview.remote.files.filterKeys { it in parts }
        require(files.isNotEmpty() && files.keys == parts)
        if (mode == RestoreMode.MERGE) {
            return@withTransaction mergeBackup(planMerge(current, combineBackup(files), now()))
        }

        check(current.matchesPreview(preview.local, parts)) { "本机数据已变化，请重新查看备份再恢复" }
        val plan = planReplacement(current, files, now())
        if (BackupPart.FAVORITES in parts) {
            dao.clearFavoriteMemberships()
            dao.clearFavorites()
            dao.clearFavoriteGroups()
        }
        if (BackupPart.TAGS in parts) {
            dao.clearFavoriteTags()
            dao.clearFavoriteTagGroups()
        }
        mergeBackup(plan)
        val restored = buildBackupFile(backupSnapshot(parts), now(), "")
        check(files.all { (part, file) -> restoreImpact(part, restored, file).unchanged }) {
            "恢复内容与备份不一致，已保留原有数据"
        }
        plan.counts
    }

    private suspend fun mergeBackup(plan: MergePlan): ImportCounts {
        dao.mergeBackup(
            newGroups = plan.newGroups,
            newFavorites = plan.newFavorites,
            newAlbums = plan.newAlbums,
            newTags = plan.newTags,
            newTagGroups = plan.newTagGroups,
            tagGroupByTag = plan.tagGroupByTag,
            membershipsByGroup = plan.membershipsByGroup,
        )
        return plan.counts
    }
}
