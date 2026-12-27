package com.nekotoon.app.data.db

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
    /** 浏览记录时间（进详情页或进阅读器那一刻） */
    val viewedAt: Long? = null,
    /** 收藏时间。**只有 [observeFavorites] 会取**，浏览记录那条查询给的是 `NULL`。 */
    val addedAt: Long? = null,
    /** 合集读到的那一话（`series_progress`）；普通作品恒为 `null`。 */
    val seriesChapterAid: Long? = null,
    val seriesChapterIdx: Int? = null,
    /**
     * 合集续读那一话自己的页进度（`reading_progress` 按 `series_progress.chapterAid`
     * 再连一次）。话序 / 本话页数一起折成整部进度，见 `seriesReadProgress`。
     */
    val seriesPageIndex: Int? = null,
    val seriesPageCount: Int? = null,
) {
    /** 读过至少一页（合集：读过至少一话）。「还没开始读」和「读到第 0 页」是两回事。 */
    val hasProgress: Boolean
        get() = if (album.isSeries) (seriesChapterIdx ?: 0) > 0 else (pageIndex ?: 0) > 0

    /**
     * 「最后一次看这本是什么时候」。
     *
     * 读过的按进度更新时间，没读过的才回落到进详情页的时间 ——
     * **和 [observeHistory] 的 `ORDER BY COALESCE(sp.updatedAt, p.updatedAt, h.viewedAt)` 是同一个表达式**。
     * 不这么取的话，列表里显示的时间会和它自己的排序位置对不上
     * （排在第 1 位的那本写着三天前，排第 2 位的写着刚刚）。
     */
    val lastSeenAt: Long? get() = readAt ?: viewedAt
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

    @Upsert
    abstract suspend fun upsertSeriesProgress(progress: SeriesProgressEntity)

    @Query("SELECT * FROM series_progress WHERE sid = :sid")
    abstract suspend fun seriesProgressOf(sid: Long): SeriesProgressEntity?

    @Query("SELECT * FROM series_progress WHERE sid = :sid")
    abstract fun observeSeriesProgress(sid: Long): Flow<SeriesProgressEntity?>

    @Query("DELETE FROM series_progress WHERE sid IN (:sids)")
    abstract suspend fun deleteSeriesProgress(sids: List<Long>)

    // ---- 批量遗忘（书架「浏览记录」的多选删除）----

    @Query("DELETE FROM browse_history WHERE aid IN (:aids)")
    abstract suspend fun deleteHistory(aids: List<Long>)

    @Query("DELETE FROM reading_progress WHERE aid IN (:aids)")
    abstract suspend fun deleteProgress(aids: List<Long>)

    /**
     * 把这几本从「浏览记录」里彻底忘掉：**浏览记录 + 阅读进度一起删**。
     *
     * 用户确认的就是这件事（「下次打开从第 1 页开始」）。只删 [deleteHistory] 的话，
     * 那一行会从列表里消失，但详情页仍然写着「继续阅读（第 13 / 67 页）」——
     * 用户以为删干净了，其实没删。
     *
     * ⚠️ **两步必须同事务**：只删了一半的话，表现的正是上面那种「看着删了其实没删」。
     * 同 `setFavorite` / `setGroups`。
     *
     * ⚠️ **`aids` 必须非空**：Room 对空 `List` 会生成 `IN ()`，SQLite 直接语法错。
     * 调用方（`ShelfScreen`）在选中集为空时根本不会走到这里，但别的地方要复用的话记住这条。
     *
     * 不动 `favorites` —— 「收藏」和「浏览记录」是两件事，删记录不该顺带取消收藏。
     */
    @Transaction
    open suspend fun forgetAlbums(aids: List<Long>) {
        deleteHistory(aids)
        deleteProgress(aids)
        // 合集那一行记在 sid 上，读到哪一话一并忘掉
        deleteSeriesProgress(aids)
    }

    // ---- 收藏 ----

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertFavorite(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE aid = :aid")
    abstract suspend fun deleteFavorite(aid: Long)

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE aid = :aid)")
    abstract fun observeFavorite(aid: Long): Flow<Boolean>

    /**
     * 全部收藏的 aid —— 给列表页的封面角标用。
     *
     * ⚠️ **不要用 [observeFavorites] 的输出去 `map { it.aid }` 代替这一条。**
     * 那条是 `favorites JOIN albums LEFT JOIN reading_progress LEFT JOIN browse_history`，
     * Room 会把后两张表也算成依赖 —— **每写一次阅读进度就重新发射一次**，
     * 接进列表页的后果是「从阅读器退回列表时整页重组」。
     * 这条只读 `favorites` 一张表，只在收藏 / 取消收藏时动。
     */
    @Query("SELECT aid FROM favorites")
    abstract fun observeFavoriteIds(): Flow<List<Long>>

    /** 收藏一个还没进过详情页的作品时，也得先把元数据补上，否则列表里看不到它。 */
    @Transaction
    open suspend fun setFavorite(album: AlbumEntity?, aid: Long, favorite: Boolean, at: Long) {
        if (album != null) upsertAlbum(album)
        if (favorite) {
            insertFavorite(FavoriteEntity(aid, at))
        } else {
            deleteFavorite(aid)
            // ⚠️ 必须**同事务**一起清掉分组归属。否则「取消收藏 → 再收藏」会把这本
            // 悄悄放回它原来所有的分组里，而用户以为早就退出了。
            deleteMembershipsOfAlbum(aid)
        }
    }

    // ---- 分组 ----
    //
    // 合成的两行（「全部」= 不筛、「未分组」）不是这张表里的一行 —— 它们由
    // `LibraryRepo.buildGroupItems` 合成。所以没有「新建分组时补一行默认」
    // 的迁移负担，也不存在「默认分组被删掉」这个状态。

    @Query("SELECT * FROM favorite_groups ORDER BY createdAt ASC, id ASC")
    abstract fun observeGroups(): Flow<List<FavoriteGroupEntity>>

    /**
     * 全部成员关系。表很小（≈ 收藏数 × 平均分组数），一次取回在内存里过滤 ——
     * 见 `ShelfViewModel`，那边有为什么不单开一条「按分组查收藏」的说明。
     */
    @Query("SELECT * FROM favorite_group_members")
    abstract fun observeMemberships(): Flow<List<FavoriteGroupMemberEntity>>

    /** 某一本已在的分组 id。详情页长按弹层的预勾选。 */
    @Query("SELECT groupId FROM favorite_group_members WHERE aid = :aid")
    abstract fun observeGroupIdsOf(aid: Long): Flow<List<Long>>

    /** 返回新分组的 id。 */
    @Insert
    abstract suspend fun insertGroup(group: FavoriteGroupEntity): Long

    @Query("UPDATE favorite_groups SET name = :name WHERE id = :id")
    abstract suspend fun renameGroup(id: Long, name: String)

    /**
     * 钉住 / 取消钉住。钉住的才会出现在书架顶部的胶囊条上。
     *
     * 合成的两行不在这张表里，所以这一列只对用户自己建的分组有意义。
     */
    /**
     * 把这几本从**某一个**分组里移出。
     *
     * 只删成员行 —— **不动 `favorites`，也不碰别的分组**。
     * 和 `deleteFavorite` 是两件事：那个是「取消收藏」，这个是「从这个分组里拿出来」。
     *
     * ⚠️ `aids` 必须非空：Room 对空 `List` 会生成 `IN ()`，SQLite 直接语法错。
     */
    @Query("DELETE FROM favorite_group_members WHERE groupId = :groupId AND aid IN (:aids)")
    abstract suspend fun removeMembers(groupId: Long, aids: List<Long>)

    /**
     * 解散分组：先清成员再删行。
     *
     * ⚠️ **不碰 `favorites`** —— 里面的作品原样退回「未分组」，删分组不是取消收藏。
     */
    @Transaction
    open suspend fun deleteGroup(id: Long) {
        deleteMembershipsOfGroup(id)
        deleteGroupRow(id)
    }

    @Query("DELETE FROM favorite_groups WHERE id = :id")
    abstract suspend fun deleteGroupRow(id: Long)

    @Query("DELETE FROM favorite_group_members WHERE groupId = :groupId")
    abstract suspend fun deleteMembershipsOfGroup(groupId: Long)

    @Query("DELETE FROM favorite_group_members WHERE aid = :aid")
    abstract suspend fun deleteMembershipsOfAlbum(aid: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertMemberships(rows: List<FavoriteGroupMemberEntity>)

    /**
     * 保存某本作品的分组归属（长按弹层那一次保存）。
     *
     * ⚠️ 不变式：**在分组里 ⇒ 一定在收藏里**。所以 `all` 非空时顺手把收藏补上 ——
     * 长按一本还没收藏的作品、勾上分组再保存，等于同时完成收藏。
     * 顺序不能反：`observeFavorites()` 是内连接，先写成员会有一瞬间出现
     * 「有分组但书架里看不见」的行。
     *
     * ⚠️ `ids` 与 `newNames` 都空 = 「保存成一个分组都不属于」，这里**不删收藏** ——
     * 取消收藏是 [setFavorite] 的事，两件事别混。
     *
     * ⚠️ 新建与勾选**同一个事务**：弹层上「＋新建分组」是一次动作，半途失败留下一个
     * 空分组而作品没进去，用户会以为加失败了。
     */
    @Transaction
    open suspend fun setGroups(
        album: AlbumEntity?,
        aid: Long,
        ids: Set<Long>,
        newNames: List<String>,
        at: Long,
    ) {
        if (album != null) upsertAlbum(album)
        val all = ids.toMutableSet()
        newNames.forEach { all += insertGroup(FavoriteGroupEntity(name = it, createdAt = at)) }
        // `insertFavorite` 是 IGNORE：本来就在收藏里的话不会刷新 `addedAt`，
        // 所以这次保存不会把书顶到收藏列表的最前面。
        if (all.isNotEmpty()) insertFavorite(FavoriteEntity(aid, at))
        // 先清后插，顺序不能反 —— 反了会把刚插进去的成员又删掉。
        // `insertMemberships(emptyList())` 是空操作，没有 `IN ()` 那个坑。
        deleteMembershipsOfAlbum(aid)
        insertMemberships(all.map { FavoriteGroupMemberEntity(groupId = it, aid = aid) })
    }

    /**
     * 批量加入收藏，可选顺带归入分组。书架「浏览记录」/「已缓存」两列多选后走这里。
     *
     * ⚠️ **只增不减** —— 与 [setGroups] 的覆盖式保存是两件事，别混：批量弹层的预勾选
     * 只能空白（N 本的现有归属各不相同，勾选框表达不了现状），覆盖式保存会静默清掉
     * 用户此刻看不见的归属。所以这里只插成员行（IGNORE），已经在分组里的原样不动。
     * `ids` 与 `newNames` 都空 = 只收藏、不进任何分组。
     *
     * [albums] 是兜底元数据，走 [insertAlbums]（IGNORE）—— 只增不改，不会用缺
     * author / category 的那份冲掉已有行（已缓存列的书大多没进过详情页）。
     * 顺序同 [setGroups]：元数据 → 收藏 → 归属（`observeFavorites()` 是内连接）。
     *
     * `insertFavorite` 是 IGNORE：本来就在收藏里的不会刷新 `addedAt`，不会被顶到最前面。
     */
    @Transaction
    open suspend fun addFavorites(
        aids: List<Long>,
        albums: List<AlbumEntity>,
        ids: Set<Long>,
        newNames: List<String>,
        at: Long,
    ) {
        if (aids.isEmpty()) return
        insertAlbums(albums)
        aids.forEach { insertFavorite(FavoriteEntity(it, at)) }
        val all = ids.toMutableSet()
        newNames.forEach { all += insertGroup(FavoriteGroupEntity(name = it, createdAt = at)) }
        if (all.isNotEmpty()) {
            insertMemberships(
                aids.flatMap { aid -> all.map { gid -> FavoriteGroupMemberEntity(gid, aid) } },
            )
        }
    }

    // ---- 收藏标签 ----

    @Query("SELECT * FROM favorite_tags ORDER BY addedAt DESC, name ASC")
    abstract fun observeTags(): Flow<List<FavoriteTagEntity>>

    @Query("SELECT * FROM favorite_tags ORDER BY addedAt DESC, name ASC")
    abstract suspend fun allTagsOnce(): List<FavoriteTagEntity>

    /** `IGNORE`：重复收藏不刷新 `addedAt`，不在列表里往上跳。 */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertTags(tags: List<FavoriteTagEntity>)

    @Query("DELETE FROM favorite_tags WHERE name = :name")
    abstract suspend fun deleteTag(name: String)

    @Query("DELETE FROM favorite_tags WHERE name IN (:names)")
    abstract suspend fun deleteTags(names: List<String>)

    @Query("UPDATE favorite_tags SET groupId = :groupId WHERE name = :name")
    abstract suspend fun setTagGroup(name: String, groupId: Long?)

    /**
     * 手动收藏一批标签（搜索历史多选 / 分组菜单「添加标签」）。
     *
     * 同事务：先插（`IGNORE`，已收藏的不刷新 `addedAt`）再改归属。已存在时这一步
     * 等于「移入这个分组」—— 标签是全局集合，同名只占一行。
     */
    @Transaction
    open suspend fun addTags(names: List<String>, groupId: Long?, at: Long) {
        if (names.isEmpty()) return
        insertTags(names.map { FavoriteTagEntity(name = it, addedAt = at) })
        names.forEach { setTagGroup(it, groupId) }
    }

    /**
     * 详情页「收藏标签」弹层的一次保存。
     *
     * ⚠️ `deleteTags` 只在非空时调用 —— 空 `List` 会生成 `IN ()`，SQLite 语法错，
     * 同文件里 `removeMembers` 那条注释记的就是这个坑。
     */
    @Transaction
    open suspend fun applyTagSelection(
        add: List<FavoriteTagEntity>,
        remove: List<String>,
    ) {
        if (add.isNotEmpty()) insertTags(add)
        if (remove.isNotEmpty()) deleteTags(remove)
    }

    // ---- 标签分组 ----

    @Query("SELECT * FROM favorite_tag_groups ORDER BY createdAt ASC, id ASC")
    abstract fun observeTagGroups(): Flow<List<FavoriteTagGroupEntity>>

    @Query("SELECT * FROM favorite_tag_groups ORDER BY createdAt ASC, id ASC")
    abstract suspend fun allTagGroupsOnce(): List<FavoriteTagGroupEntity>

    @Insert
    abstract suspend fun insertTagGroup(group: FavoriteTagGroupEntity): Long

    @Query("UPDATE favorite_tag_groups SET name = :name WHERE id = :id")
    abstract suspend fun renameTagGroup(id: Long, name: String)

    @Query("UPDATE favorite_tags SET groupId = NULL WHERE groupId = :id")
    abstract suspend fun clearTagGroup(id: Long)

    @Query("DELETE FROM favorite_tag_groups WHERE id = :id")
    abstract suspend fun deleteTagGroupRow(id: Long)

    /**
     * 解散分组：**先清归属、再删行**。标签本身和收藏都保留，退回「未分组」。
     *
     * ⚠️ 顺序不能反，也必须在同一事务里 —— 先删行的话，标签会短暂指向一个不存在的
     * 分组；查询按 `groupId` 分组时那些标签会整块消失。
     */
    @Transaction
    open suspend fun deleteTagGroup(id: Long) {
        clearTagGroup(id)
        deleteTagGroupRow(id)
    }

    // ---- 备份 / 恢复 ----
    //
    // 完整恢复仅替换所选数据。作品元数据还用于历史记录和阅读进度，保留已有记录。

    @Query("DELETE FROM favorite_group_members")
    abstract suspend fun clearFavoriteMemberships()

    @Query("DELETE FROM favorite_groups")
    abstract suspend fun clearFavoriteGroups()

    @Query("DELETE FROM favorites")
    abstract suspend fun clearFavorites()

    @Query("DELETE FROM favorite_tags")
    abstract suspend fun clearFavoriteTags()

    @Query("DELETE FROM favorite_tag_groups")
    abstract suspend fun clearFavoriteTagGroups()

    @Query("SELECT * FROM favorites")
    abstract suspend fun allFavoritesOnce(): List<FavoriteEntity>

    @Query("SELECT * FROM favorite_groups")
    abstract suspend fun allGroupsOnce(): List<FavoriteGroupEntity>

    @Query("SELECT * FROM favorite_group_members")
    abstract suspend fun allMembershipsOnce(): List<FavoriteGroupMemberEntity>

    /**
     * 收藏过的那些作品的元数据。
     *
     * ⚠️ **必须用子查询，不能写 `WHERE aid IN (:aids)`。** 一枚 5000 本收藏的库会一次
     * 传 5000 个绑定参数，而 SQLite 的默认上限是 999 —— 直接崩，且只有收藏多的人会撞到。
     * （同族的坑这个文件里已经记过一次：空 `List` 会生成 `IN ()`，也是语法错。）
     */
    @Query("SELECT * FROM albums WHERE aid IN (SELECT aid FROM favorites)")
    abstract suspend fun albumsOfFavorites(): List<AlbumEntity>

    /**
     * 导出用的**一致**快照。
     *
     * ⚠️ 五条查询必须同事务。分几次读的话，中途用户点一下取消收藏，导出的就是
     * 「成员表里有、收藏表里没有」的半个状态 —— 那个坏状态会被原样搬到服务器上。
     */
    @Transaction
    open suspend fun backupSnapshot(includeFavorites: Boolean, includeTags: Boolean): BackupSnapshot = BackupSnapshot(
        favorites = if (includeFavorites) allFavoritesOnce() else emptyList(),
        groups = if (includeFavorites) allGroupsOnce() else emptyList(),
        memberships = if (includeFavorites) allMembershipsOnce() else emptyList(),
        albums = if (includeFavorites) albumsOfFavorites() else emptyList(),
        tags = if (includeTags) allTagsOnce() else emptyList(),
        tagGroups = if (includeTags) allTagGroupsOnce() else emptyList(),
    )

    /**
     * 补写元数据。
     *
     * ⚠️ 用 `@Insert(IGNORE)` 而**不是** `upsertAlbum`：本地已有的元数据可能比备份里的新
     * （备份是几天前的快照），只增不改。
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertAlbums(albums: List<AlbumEntity>)

    /**
     * 把一份合并计划落库。**只增不删**，所以整个操作是幂等的。
     *
     * ⚠️ 顺序是死的：**先插分组、再按名字查回 id 建成员** —— 新建的分组此刻才有 id。
     * 同 `setGroups` 里的那两步。
     *
     * ⚠️ 查 id 时**同名的取 `createdAt` 最小的那个**，和 `planMerge` 认领的是同一个。
     * 用 `associate {}` 的话留下的是最后一个（= 最晚建的），两边会对不上。
     *
     * ⚠️ `insertFavorite` / `insertMemberships` 都是 `IGNORE`：重复恢复同一份备份不会
     * 报错，也不会刷新 `addedAt` 把书顶到列表最前面。
     *
     * ⚠️ 引用了不存在的分组名时**跳过**，不凭空造一个分组 —— `planMerge` 已经过滤过
     * 一轮，这里是兜底。
     */
    @Transaction
    open suspend fun mergeBackup(
        newGroups: List<FavoriteGroupEntity>,
        newFavorites: List<FavoriteEntity>,
        newAlbums: List<AlbumEntity>,
        newTags: List<FavoriteTagEntity>,
        newTagGroups: List<FavoriteTagGroupEntity>,
        /** 只含**新导入**的标签：本地已有的标签保持它现在的分组（本地优先）。 */
        tagGroupByTag: Map<String, String>,
        membershipsByGroup: Map<String, List<Long>>,
    ) {
        insertAlbums(newAlbums)
        newGroups.forEach { insertGroup(it) }
        newFavorites.forEach { insertFavorite(it) }
        // 空列表是空操作，没有 `IN ()` 那个坑
        insertTags(newTags)
        newTagGroups.forEach { insertTagGroup(it) }

        // 分组名 → id 要在插完之后才拿得到；同名取 createdAt 最小的那个，与 `planMerge` 认领的一致
        if (tagGroupByTag.isNotEmpty()) {
            val tagGroupIds = LinkedHashMap<String, Long>()
            allTagGroupsOnce()
                .sortedWith(compareBy({ it.createdAt }, { it.id }))
                .forEach { tagGroupIds.putIfAbsent(it.name, it.id) }
            tagGroupByTag.forEach { (tag, groupName) ->
                val groupId = tagGroupIds[groupName] ?: return@forEach
                setTagGroup(tag, groupId)
            }
        }

        if (membershipsByGroup.isEmpty()) return

        val idByName = LinkedHashMap<String, Long>()
        allGroupsOnce()
            .sortedWith(compareBy({ it.createdAt }, { it.id }))
            .forEach { idByName.putIfAbsent(it.name, it.id) }

        // `insertMemberships(emptyList())` 是空操作 —— 没有 `IN ()` 那个坑
        insertMemberships(
            membershipsByGroup.flatMap { (name, aids) ->
                val groupId = idByName[name] ?: return@flatMap emptyList()
                aids.map { FavoriteGroupMemberEntity(groupId = groupId, aid = it) }
            },
        )
    }

    // ---- 三条列表 ----

    /**
     * 浏览记录。**按「最近读过」排**：读过就按进度更新时间，没读过才回落到记浏览的那一刻
     * （进详情页或进阅读器）。这样「继续阅读」和「刚看过的」自然浮到顶上，不需要再单开一条查询。
     */
    @Query(
        """
        SELECT a.*, p.pageIndex AS pageIndex, p.pageCount AS pageCount,
               COALESCE(sp.updatedAt, p.updatedAt) AS readAt, h.viewedAt AS viewedAt,
               NULL AS addedAt,
               sp.chapterAid AS seriesChapterAid, sp.chapterIdx AS seriesChapterIdx,
               cp.pageIndex AS seriesPageIndex, cp.pageCount AS seriesPageCount
        FROM browse_history h
        JOIN albums a ON a.aid = h.aid
        LEFT JOIN reading_progress p ON p.aid = a.aid
        LEFT JOIN series_progress sp ON sp.sid = a.aid
        LEFT JOIN reading_progress cp ON cp.aid = sp.chapterAid
        ORDER BY COALESCE(sp.updatedAt, p.updatedAt, h.viewedAt) DESC
        """,
    )
    abstract fun observeHistory(): Flow<List<ShelfRow>>

    /**
     * 收藏列表。**取 `f.addedAt`** —— 这一列是 [ShelfRow.addedAt] 唯一的来源
     * （浏览记录那条查询给的是 `NULL`，它要的是 `lastSeenAt`）。
     *
     * ⚠️ 加这一列会让「收藏」这条 Flow 多依赖 `favorites` 表，但那条查询本来就
     * JOIN 着它，没有新增依赖。
     *
     * ⚠️ 排序必须带 `f.aid` 这个**第二键**：批量加入收藏（书架两列多选）会给 N 行写
     * 同一个 `addedAt`，只按 `addedAt` 排时它们的先后对 SQLite 是未定义的 ——
     * 症状是「这几本每次进出书架顺序都不一样」。同 `DownloadDao` 那条 `updatedAt`
     * 的注释记过的坑。
     */
    @Query(
        """
        SELECT a.*, p.pageIndex AS pageIndex, p.pageCount AS pageCount,
               COALESCE(sp.updatedAt, p.updatedAt) AS readAt, h.viewedAt AS viewedAt,
               f.addedAt AS addedAt,
               sp.chapterAid AS seriesChapterAid, sp.chapterIdx AS seriesChapterIdx,
               cp.pageIndex AS seriesPageIndex, cp.pageCount AS seriesPageCount
        FROM favorites f
        JOIN albums a ON a.aid = f.aid
        LEFT JOIN reading_progress p ON p.aid = a.aid
        LEFT JOIN browse_history h ON h.aid = a.aid
        LEFT JOIN series_progress sp ON sp.sid = a.aid
        LEFT JOIN reading_progress cp ON cp.aid = sp.chapterAid
        ORDER BY f.addedAt DESC, f.aid DESC
        """,
    )
    abstract fun observeFavorites(): Flow<List<ShelfRow>>
}
