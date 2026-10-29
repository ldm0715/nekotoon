package com.nekotoon.app.data.repo

import com.nekotoon.app.data.backup.BACKUP_FORMAT
import com.nekotoon.app.data.backup.SUPPORTED_VERSION
import com.nekotoon.app.data.backup.BackupAlbum
import com.nekotoon.app.data.backup.BackupFavorite
import com.nekotoon.app.data.backup.BackupFile
import com.nekotoon.app.data.backup.BackupGroup
import com.nekotoon.app.data.backup.BackupTag
import com.nekotoon.app.data.backup.BackupTagGroup
import com.nekotoon.app.data.db.AlbumEntity
import com.nekotoon.app.data.db.BackupSnapshot
import com.nekotoon.app.data.db.FavoriteEntity
import com.nekotoon.app.data.db.FavoriteGroupEntity
import com.nekotoon.app.data.db.FavoriteTagEntity
import com.nekotoon.app.data.db.FavoriteTagGroupEntity

/** 这次恢复到底改了什么。**不含任何「删了多少」** —— 合并不删东西。 */
data class ImportCounts(
    val newFavorites: Int = 0,
    val existingFavorites: Int = 0,
    val newGroups: Int = 0,
    val reusedGroups: Int = 0,
    val newTags: Int = 0,
    val existingTags: Int = 0,
    val newTagGroups: Int = 0,
    val reusedTagGroups: Int = 0,
)

/** 一次合并要写的全部东西。由 [planMerge] 算出来，交给 `LibraryDao.mergeBackup` 落库。 */
data class MergePlan(
    /** 只含 name / createdAt / pinned，`id` 由 `insertGroup` 发。 */
    val newGroups: List<FavoriteGroupEntity>,
    val newFavorites: List<FavoriteEntity>,
    val newAlbums: List<AlbumEntity>,
    val newTags: List<FavoriteTagEntity>,
    val newTagGroups: List<FavoriteTagGroupEntity>,
    /** 分组名 → 要归进去的标签名。只含**新导入**的标签（本地已有的分组归属不被覆盖）。 */
    val tagGroupByTag: Map<String, String>,
    /** 分组名 → 要加进去的 aids。 */
    val membershipsByGroup: Map<String, List<Long>>,
    val counts: ImportCounts,
) {
    val isEmpty: Boolean
        get() = newGroups.isEmpty() && newFavorites.isEmpty() && newTags.isEmpty() &&
            newTagGroups.isEmpty() && tagGroupByTag.isEmpty() && membershipsByGroup.isEmpty()
}

/**
 * 本地现状 → 备份文件。**纯函数**。
 *
 * 三件事只在这里做，所以只需要在这一处验：
 *
 * 1. **孤儿成员不导出。** `favorite_group_members` 里可能残留指向已取消收藏作品的
 *    行（正是 `LibraryDao.setFavorite` 那条级联清理要防的东西），导出它们等于把
 *    「有分组但没收藏」这个坏状态搬到服务器上。
 * 2. **分组只导出名字**，理由见 `BackupGroup` 的 KDoc。
 * 3. **按 `addedAt` 倒序**写 favorites，和书架收藏列表的顺序一致 —— 让备份文件本身
 *    就是可读的，用户哪天打开看的时候顺序和他印象里的一样。
 */
fun buildBackupFile(
    snapshot: BackupSnapshot,
    exportedAt: Long,
    appVersion: String,
): BackupFile {
    val favoriteAids = snapshot.favorites.mapTo(HashSet()) { it.aid }
    val albumsByAid = snapshot.albums.associateBy { it.aid }
    val groupNamesById = snapshot.groups.associate { it.id to it.name }
    val tagGroupsById = snapshot.tagGroups.associateBy { it.id }

    val namesByAid = HashMap<Long, LinkedHashSet<String>>()
    snapshot.memberships.forEach { member ->
        if (member.aid !in favoriteAids) return@forEach
        val name = groupNamesById[member.groupId] ?: return@forEach
        namesByAid.getOrPut(member.aid) { linkedSetOf() } += name
    }

    return BackupFile(
        format = BACKUP_FORMAT,
        version = SUPPORTED_VERSION,
        exportedAt = exportedAt,
        appVersion = appVersion,
        groups = snapshot.groups
            .sortedWith(compareBy({ it.createdAt }, { it.id }))
            .map { BackupGroup(name = it.name, createdAt = it.createdAt, pinned = it.pinned) },
        tagGroups = snapshot.tagGroups
            .sortedWith(compareBy({ it.createdAt }, { it.id }))
            .map { BackupTagGroup(name = it.name, createdAt = it.createdAt) },
        tags = snapshot.tags
            .sortedWith(compareByDescending<FavoriteTagEntity> { it.addedAt }.thenBy { it.name })
            .map { tag ->
                BackupTag(
                    name = tag.name,
                    addedAt = tag.addedAt,
                    group = tagGroupsById[tag.groupId]?.name,
                )
            },
        favorites = snapshot.favorites
            .sortedByDescending { it.addedAt }
            .map { favorite ->
                BackupFavorite(
                    aid = favorite.aid,
                    addedAt = favorite.addedAt,
                    groups = namesByAid[favorite.aid]?.toList().orEmpty(),
                    album = albumsByAid[favorite.aid]?.let {
                        BackupAlbum(
                            title = it.title,
                            cover = it.cover,
                            category = it.category,
                            pages = it.pages,
                            author = it.author,
                            isSeries = it.isSeries,
                        )
                    },
                )
            },
    )
}

/**
 * 两份备份的**双向**差异。**纯函数**，所以能进 JVM 单测。
 *
 * `cloudOnly*` 是云端独有的（覆盖时会丢 / 恢复时会加），`localOnly*` 是本地独有的
 * （覆盖时会加 / 恢复时保留）。确认框按方向挑一侧画绿、另一侧画红或中性。
 *
 * ## 比的是**集合**，不是数量之差
 *
 * 云端 100 本、本地 100 本也可能有 20 本对不上（换过设备、本地被清过再恢复过一半）。
 * 拿两个 size 相减会得到「一样多，没事」这个错误结论 —— 而确认框存在的唯一理由
 * 就是拦住这次误覆盖。
 *
 * 分组同样按**名字**比（备份文件里分组只有名字，见 `BackupGroup`）。
 */
data class BackupDiff(
    /** 云端有、本地没有的收藏 —— 覆盖后今天这份就没有它们了。 */
    val cloudOnlyFavorites: Int = 0,
    /** 同上，分组。 */
    val cloudOnlyGroups: Int = 0,
    /** 同上，标签（按名字比）。 */
    val cloudOnlyTags: Int = 0,
    /** 同上，标签分组（按名字比）。 */
    val cloudOnlyTagGroups: Int = 0,
    /** 本地有、云端没有的收藏 —— 覆盖时是**新增**，恢复时是本机独有的保留项。 */
    val localOnlyFavorites: Int = 0,
    val localOnlyGroups: Int = 0,
    val localOnlyTags: Int = 0,
    val localOnlyTagGroups: Int = 0,
) {
    /**
     * 云端那份有没有本机缺的收藏 / 分组 / 标签。
     *
     * ⚠️ **不是「覆盖安不安全」**：云端那份**一定会被覆盖掉**，这一点跟本属性无关；
     * 而且这里只比了收藏的 aid、分组名、标签名与标签分组名，元数据快照、`addedAt`
     * 那些没进比对。它回答的只是「云端有而本机没有的，是不是空的」——`false` 时界面
     * 照旧要写明覆盖这个动作本身。
     */
    val losesAnything: Boolean
        get() = cloudOnlyFavorites > 0 || cloudOnlyGroups > 0 ||
            cloudOnlyTags > 0 || cloudOnlyTagGroups > 0
}

/** [local] 是本次要写上去的内容，[cloud] 是服务器上今天那份（将被覆盖）。 */
fun diffBackup(local: BackupFile, cloud: BackupFile): BackupDiff {
    val localAids = local.favorites.mapTo(HashSet()) { it.aid }
    val localGroups = local.groups.mapTo(HashSet()) { it.name }
    val localTags = normalizeTagNames(local.tags.map { it.name }).toHashSet()
    val localTagGroups = normalizeTagGroupNames(local.tagGroups.map { it.name }).toHashSet()

    val cloudAids = cloud.favorites.mapTo(HashSet()) { it.aid }
    val cloudGroups = cloud.groups.mapTo(HashSet()) { it.name }
    val cloudTags = normalizeTagNames(cloud.tags.map { it.name }).toHashSet()
    val cloudTagGroups = normalizeTagGroupNames(cloud.tagGroups.map { it.name }).toHashSet()

    return BackupDiff(
        // 先去重再比：备份文件理论上不会重复，但手改过的那份会 —— 数量得说真话
        cloudOnlyFavorites = cloud.favorites.map { it.aid }.distinct().count { it !in localAids },
        cloudOnlyGroups = cloud.groups.map { it.name }.distinct().count { it !in localGroups },
        cloudOnlyTags = normalizeTagNames(cloud.tags.map { it.name }).count { it !in localTags },
        cloudOnlyTagGroups = normalizeTagGroupNames(cloud.tagGroups.map { it.name })
            .count { it !in localTagGroups },
        localOnlyFavorites = local.favorites.map { it.aid }.distinct().count { it !in cloudAids },
        localOnlyGroups = local.groups.map { it.name }.distinct().count { it !in cloudGroups },
        localOnlyTags = normalizeTagNames(local.tags.map { it.name }).count { it !in cloudTags },
        localOnlyTagGroups = normalizeTagGroupNames(local.tagGroups.map { it.name })
            .count { it !in cloudTagGroups },
    )
}

/**
 * 备份文件 + 本地现状 → 该写什么。**纯函数**，所以整套合并规则能在 JVM 单测里跑。
 *
 * ## 只增不删
 *
 * 四类对象都是「本地没有才写」：收藏、元数据、分组、归属。**不清除任何本地已有的东西**，
 * 所以这个操作是幂等的 —— 同一份备份恢复两次，第二次什么都不动。
 *
 * ## 几个刻意的取法
 *
 * - **分组按名字认领。** 本地有同名分组就直接用它，**不改它的名字 / `pinned` /
 *   `createdAt`** —— 用户在本地调过的顺序和钉住状态不该被一份旧备份覆盖回去。
 * - **`addedAt` 用备份里的原值。** 写成 `now()` 的话，整个收藏列表会按导入顺序重排，
 *   等于把用户攒了几个月的人肉排序一次抹平。
 * - **`album == null` 时仍然导入这条收藏。** 那样它进不了书架（那条查询是内连接），
 *   但 ♥ 角标会亮，而且用户一旦打开详情页，`recordAlbum` 就把元数据补上了 ——
 *   自己会好。丢掉不导反而少一条数据。
 * - **归属引用了「分组」段里没声明的名字 → 丢掉。** 我们自己的导出不会出现这种文件，
 *   出现了就是手改过的；凭空给它造一个分组是猜。
 *
 * ## 重名的处理
 *
 * `favorite_groups.name` **没有唯一索引**（见 `LibraryEntities.kt`：查重放在 UI 层，
 * 加 DB 唯一约束反而会在竞态时抛未捕获的 `SQLiteConstraintException`）。所以两边都
 * 可能出现同名分组：
 *
 * - 本地有两个同名的 → 认领 **`createdAt` 最小的**那个，其余原样不动；
 * - 备份里有两个同名的 → 去重，同样取 `createdAt` 最小的。
 *
 * @param at 补写元数据时用的 `updatedAt`。备份里没有这个字段（它不参与任何显示）。
 */
fun planMerge(snapshot: BackupSnapshot, remote: BackupFile, at: Long): MergePlan {
    val localFavoriteAids = snapshot.favorites.mapTo(HashSet()) { it.aid }
    val localAlbumAids = snapshot.albums.mapTo(HashSet()) { it.aid }
    val localTags = snapshot.tags.mapTo(HashSet()) { it.name }

    val localGroupIds = LinkedHashMap<String, Long>()
    snapshot.groups
        .sortedWith(compareBy({ it.createdAt }, { it.id }))
        .forEach { localGroupIds.putIfAbsent(it.name, it.id) }

    // 本地已有的归属。用它把「已经有了的」剔掉，`MergePlan.isEmpty` 才真的等于
    // 「这次恢复什么都不用做」—— 光靠 DB 侧的 `INSERT OR IGNORE` 撑幂等，
    // 计划本身仍然会每次重写一遍整张成员表。
    val localGroupNames = snapshot.groups.associate { it.id to it.name }
    val localMemberships = snapshot.memberships
        .mapNotNull { member -> localGroupNames[member.groupId]?.let { it to member.aid } }
        .toHashSet()

    val remoteGroups = LinkedHashMap<String, BackupGroup>()
    remote.groups.sortedBy { it.createdAt }.forEach { remoteGroups.putIfAbsent(it.name, it) }

    val newGroups = mutableListOf<FavoriteGroupEntity>()
    var reusedGroups = 0
    remoteGroups.forEach { (name, group) ->
        // 「全部」「未分组」是合成行，不在表里。备份里出现它们只可能是手改过的文件，跳过。
        if (name == ALL_GROUP_NAME || name == UNGROUPED_GROUP_NAME) return@forEach
        if (localGroupIds.containsKey(name)) {
            reusedGroups++
            return@forEach
        }
        newGroups += FavoriteGroupEntity(
            name = name,
            createdAt = group.createdAt,
            pinned = group.pinned,
        )
    }
    val knownNames = localGroupIds.keys + newGroups.map { it.name }

    val newFavorites = mutableListOf<FavoriteEntity>()
    val newAlbums = mutableListOf<AlbumEntity>()
    val memberships = LinkedHashMap<String, MutableList<Long>>()
    val seen = HashSet<Long>()
    var existingFavorites = 0

    remote.favorites.sortedByDescending { it.addedAt }.forEach { favorite ->
        if (!seen.add(favorite.aid)) return@forEach

        if (favorite.aid in localFavoriteAids) {
            existingFavorites++
        } else {
            newFavorites += FavoriteEntity(aid = favorite.aid, addedAt = favorite.addedAt)
        }

        favorite.album?.let { album ->
            if (favorite.aid !in localAlbumAids) {
                newAlbums += AlbumEntity(
                    aid = favorite.aid,
                    title = album.title,
                    cover = album.cover,
                    category = album.category,
                    pages = album.pages,
                    author = album.author,
                    updatedAt = at,
                    isSeries = album.isSeries,
                )
            }
        }

        favorite.groups.forEach { name ->
            if (name !in knownNames) return@forEach
            if (Pair(name, favorite.aid) in localMemberships) return@forEach
            memberships.getOrPut(name) { mutableListOf() } += favorite.aid
        }
    }

    // 标签按名字认领：本地已有的原样不动（标签没有可被覆盖的属性），缺的才补。
    // 同理，**本地已有标签的分组归属也不被备份覆盖** —— 那是用户在这台机器上整理过的。
    val localTagGroupNames = LinkedHashMap<String, Long>()
    snapshot.tagGroups
        .sortedWith(compareBy({ it.createdAt }, { it.id }))
        .forEach { localTagGroupNames.putIfAbsent(it.name, it.id) }

    val remoteTagGroups = LinkedHashMap<String, BackupTagGroup>()
    remote.tagGroups.sortedBy { it.createdAt }.forEach { group ->
        val name = group.name.trim()
        if (name.isEmpty()) return@forEach
        // 「未分组」是合成抽屉，不在表里；备份里出现只可能是手改过的文件
        if (name == UNGROUPED_GROUP_NAME || name == ALL_GROUP_NAME) return@forEach
        remoteTagGroups.putIfAbsent(name, group)
    }
    val newTagGroups = remoteTagGroups.keys
        .filterNot { it in localTagGroupNames }
        .map { FavoriteTagGroupEntity(name = it, createdAt = remoteTagGroups.getValue(it).createdAt) }
    val knownTagGroupNames = localTagGroupNames.keys + newTagGroups.map { it.name }

    val remoteTagNames = normalizeTagNames(remote.tags.map { it.name })
    // 同名的取最早出现的那条（排序后 `putIfAbsent` 留下的是最大的 `addedAt` 与更新的分组）
    val tagTimeByName = LinkedHashMap<String, Long>()
    val tagGroupByName = LinkedHashMap<String, String>()
    remote.tags.sortedByDescending { it.addedAt }.forEach { tag ->
        val name = tag.name.trim()
        tagTimeByName.putIfAbsent(name, tag.addedAt)
        val group = tag.group?.trim()?.takeIf { it.isNotEmpty() && it in knownTagGroupNames }
        if (group != null) tagGroupByName.putIfAbsent(name, group)
    }
    val tagGroupByTag = LinkedHashMap<String, String>()
    val newTags = remoteTagNames
        .filterNot { it in localTags }
        .map { name ->
            tagGroupByName[name]?.let { tagGroupByTag[name] = it }
            FavoriteTagEntity(name = name, addedAt = tagTimeByName[name] ?: 0)
        }
    val existingTags = remoteTagNames.count { it in localTags }

    return MergePlan(
        newGroups = newGroups,
        newFavorites = newFavorites,
        newAlbums = newAlbums,
        newTags = newTags,
        newTagGroups = newTagGroups,
        tagGroupByTag = tagGroupByTag,
        membershipsByGroup = memberships.mapValues { (_, aids) -> aids.distinct() },
        counts = ImportCounts(
            newFavorites = newFavorites.size,
            existingFavorites = existingFavorites,
            newGroups = newGroups.size,
            reusedGroups = reusedGroups,
            newTags = newTags.size,
            existingTags = existingTags,
            newTagGroups = newTagGroups.size,
            reusedTagGroups = remoteTagGroups.size - newTagGroups.size,
        ),
    )
}
