package com.nekotoon.app.data.repo

import com.nekotoon.app.data.backup.BACKUP_FORMAT
import com.nekotoon.app.data.backup.BackupAlbum
import com.nekotoon.app.data.backup.BackupFavorite
import com.nekotoon.app.data.backup.BackupFile
import com.nekotoon.app.data.backup.BackupGroup
import com.nekotoon.app.data.backup.BackupTag
import com.nekotoon.app.data.backup.BackupTagGroup
import com.nekotoon.app.data.backup.SUPPORTED_VERSION
import com.nekotoon.app.data.db.AlbumEntity
import com.nekotoon.app.data.db.BackupSnapshot
import com.nekotoon.app.data.db.FavoriteEntity
import com.nekotoon.app.data.db.FavoriteGroupEntity
import com.nekotoon.app.data.db.FavoriteGroupMemberEntity
import com.nekotoon.app.data.db.FavoriteTagEntity
import com.nekotoon.app.data.db.FavoriteTagGroupEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 备份的导出与合并规则。
 *
 * 这一层是**纯函数**，所以整套规则能在 JVM 上跑 —— 而它恰好是最容易出错的一块：
 * 每一条规则错了都不会崩，只会在用户恢复完备份之后表现成「顺序乱了」「多出一堆分组」
 * 「东西看不见了」。
 */
class BackupMergeTest {

    private val now = 1_800_000_000_000L

    private fun album(aid: Long, title: String = "标题$aid") = AlbumEntity(
        aid = aid,
        title = title,
        cover = "//img1.wnacg.download/$aid.jpg",
        category = "同人誌",
        pages = 24,
        author = "作者",
        updatedAt = 1,
    )

    private fun favorite(aid: Long, addedAt: Long) = FavoriteEntity(aid, addedAt)

    private fun group(id: Long, name: String, createdAt: Long, pinned: Boolean = true) =
        FavoriteGroupEntity(id = id, name = name, createdAt = createdAt, pinned = pinned)

    private fun membership(groupId: Long, aid: Long) = FavoriteGroupMemberEntity(groupId, aid)

    private fun remoteFavorite(
        aid: Long,
        addedAt: Long = 1_000L,
        groups: List<String> = emptyList(),
        withAlbum: Boolean = true,
    ) = BackupFavorite(
        aid = aid,
        addedAt = addedAt,
        groups = groups,
        album = if (withAlbum) BackupAlbum(title = "远程$aid", cover = "//img1/x.jpg") else null,
    )

    private fun remoteFile(
        groups: List<BackupGroup> = emptyList(),
        favorites: List<BackupFavorite> = emptyList(),
        tags: List<BackupTag> = emptyList(),
        tagGroups: List<BackupTagGroup> = emptyList(),
    ) = BackupFile(
        format = BACKUP_FORMAT,
        version = SUPPORTED_VERSION,
        exportedAt = 1,
        groups = groups,
        tagGroups = tagGroups,
        tags = tags,
        favorites = favorites,
    )

    private fun tag(name: String, addedAt: Long = 1_000L, groupId: Long? = null) =
        FavoriteTagEntity(name = name, addedAt = addedAt, groupId = groupId)

    private val empty = BackupSnapshot()

    // ---------------- 导出 ----------------

    @Test
    fun `孤儿的成员行不会被导出`() {
        // 成员表里可能残留指向已取消收藏作品的行。导出它们等于把「有分组但没收藏」
        // 这个坏状态原样搬到服务器上，恢复之后又会带回来。
        val snapshot = BackupSnapshot(
            favorites = listOf(favorite(1, 100)),
            groups = listOf(group(10, "待读", 1)),
            memberships = listOf(membership(10, 1), membership(10, 999)),
            albums = listOf(album(1)),
        )
        val file = buildBackupFile(snapshot, exportedAt = 0, appVersion = "")
        assertEquals(listOf(1L), file.favorites.map { it.aid })
        assertEquals(listOf("待读"), file.favorites.single().groups)
    }

    @Test
    fun `分组只带名字 不带本机 id`() {
        val snapshot = BackupSnapshot(
            groups = listOf(group(4242, "待读", 1)),
        )
        val text = buildBackupFile(snapshot, exportedAt = 0, appVersion = "")
        assertEquals(listOf(BackupGroup("待读", createdAt = 1, pinned = true)), text.groups)
    }

    @Test
    fun `收藏按加入时间倒序 分组按创建时间正序`() {
        val snapshot = BackupSnapshot(
            favorites = listOf(favorite(1, 100), favorite(2, 300), favorite(3, 200)),
            groups = listOf(group(1, "后建", 50), group(2, "先建", 10)),
            albums = listOf(album(1), album(2), album(3)),
        )
        val file = buildBackupFile(snapshot, exportedAt = 0, appVersion = "")
        assertEquals(listOf(2L, 3L, 1L), file.favorites.map { it.aid })
        assertEquals(listOf("先建", "后建"), file.groups.map { it.name })
    }

    @Test
    fun `一条收藏在多个分组里就带多个名字`() {
        val snapshot = BackupSnapshot(
            favorites = listOf(favorite(1, 100)),
            groups = listOf(group(10, "甲", 1), group(11, "乙", 2)),
            memberships = listOf(membership(10, 1), membership(11, 1)),
            albums = listOf(album(1)),
        )
        val file = buildBackupFile(snapshot, exportedAt = 0, appVersion = "")
        assertEquals(listOf("甲", "乙"), file.favorites.single().groups)
    }

    // ---------------- 合并：基本 ----------------

    @Test
    fun `本地空库就是全量恢复`() {
        val remote = remoteFile(
            groups = listOf(BackupGroup("待读", createdAt = 5)),
            favorites = listOf(remoteFavorite(1, groups = listOf("待读")), remoteFavorite(2)),
        )
        val plan = planMerge(empty, remote, now)

        assertEquals(2, plan.counts.newFavorites)
        assertEquals(0, plan.counts.existingFavorites)
        assertEquals(1, plan.counts.newGroups)
        assertEquals(0, plan.counts.reusedGroups)
        assertEquals(listOf(1L, 2L), plan.newFavorites.map { it.aid })
        assertEquals(listOf(1L, 2L), plan.newAlbums.map { it.aid })
        assertEquals(mapOf("待读" to listOf(1L)), plan.membershipsByGroup)
    }

    @Test
    fun `本地已有两个同名分组时认最早建的那个`() {
        // `favorite_groups.name` 没有唯一索引，UI 竞态或手改库都可能留下重名。
        // 认错那个的话，`mergeBackup` 里查 id 的结果会和这里的计数对不上。
        val snapshot = BackupSnapshot(
            groups = listOf(group(7, "待读", 500), group(3, "待读", 100)),
        )
        val remote = remoteFile(
            groups = listOf(BackupGroup("待读", createdAt = 400)),
            favorites = listOf(remoteFavorite(1, groups = listOf("待读"))),
        )
        val plan = planMerge(snapshot, remote, now)
        assertEquals(1, plan.counts.reusedGroups)
        assertTrue(plan.newGroups.isEmpty())
        assertEquals(mapOf("待读" to listOf(1L)), plan.membershipsByGroup)
    }

    @Test
    fun `本地已有的归属不再写一遍`() {
        val snapshot = BackupSnapshot(
            favorites = listOf(favorite(1, 1)),
            groups = listOf(group(3, "待读", 100)),
            memberships = listOf(membership(3, 1)),
        )
        val remote = remoteFile(
            groups = listOf(BackupGroup("待读", createdAt = 100)),
            favorites = listOf(remoteFavorite(1, groups = listOf("待读"))),
        )
        val plan = planMerge(snapshot, remote, now)
        assertTrue("这本已经在那个分组里了，不该再插一次", plan.membershipsByGroup.isEmpty())
    }

    @Test
    fun `备份里有两个同名分组时去重`() {
        val remote = remoteFile(
            groups = listOf(
                BackupGroup("待读", createdAt = 500),
                BackupGroup("待读", createdAt = 100),
            ),
            favorites = listOf(remoteFavorite(1, groups = listOf("待读"))),
        )
        val plan = planMerge(empty, remote, now)
        assertEquals(1, plan.counts.newGroups)
        // 取 createdAt 最小的那个
        assertEquals(100L, plan.newGroups.single().createdAt)
    }

    @Test
    fun `本地已有的收藏不重复插 也不刷新 addedAt`() {
        val snapshot = BackupSnapshot(favorites = listOf(favorite(1, 999)))
        val remote = remoteFile(favorites = listOf(remoteFavorite(1, addedAt = 100)))
        val plan = planMerge(snapshot, remote, now)

        assertEquals(0, plan.counts.newFavorites)
        assertEquals(1, plan.counts.existingFavorites)
        assertTrue(plan.newFavorites.isEmpty())
    }

    @Test
    fun `新增的收藏用备份里的 addedAt 而不是当前时间`() {
        // 写成 now() 的话整个收藏列表会按导入顺序重排，等于把用户攒了几个月的
        // 人肉排序一次抹平。
        val remote = remoteFile(favorites = listOf(remoteFavorite(1, addedAt = 123456L)))
        val plan = planMerge(empty, remote, now)
        assertEquals(123456L, plan.newFavorites.single().addedAt)
    }

    @Test
    fun `认领已有分组时不改它的名字 钉住状态和时间`() {
        val snapshot = BackupSnapshot(
            groups = listOf(group(7, "待读", createdAt = 100, pinned = false)),
        )
        val remote = remoteFile(
            groups = listOf(BackupGroup("待读", createdAt = 999, pinned = true)),
        )
        val plan = planMerge(snapshot, remote, now)
        // 一条都不写。用户在本地调过的顺序和钉住状态不该被一份旧备份覆盖回去。
        assertTrue(plan.newGroups.isEmpty())
        assertEquals(1, plan.counts.reusedGroups)
    }

    @Test
    fun `本地已经有元数据就不补`() {
        val snapshot = BackupSnapshot(
            favorites = listOf(favorite(1, 1)),
            albums = listOf(album(1, title = "本地标题")),
        )
        val remote = remoteFile(favorites = listOf(remoteFavorite(1)))
        val plan = planMerge(snapshot, remote, now)
        assertTrue(plan.newAlbums.isEmpty())
    }

    // ---------------- 合并：刻意的取舍 ----------------

    @Test
    fun `「全部」是合成取值 备份里出现也要跳过`() {
        val remote = remoteFile(
            groups = listOf(BackupGroup(ALL_GROUP_NAME, createdAt = 1)),
            favorites = listOf(remoteFavorite(1, groups = listOf(ALL_GROUP_NAME, "待读"))),
        )
        val plan = planMerge(empty, remote, now)
        assertTrue("不该建出一个叫「全部」的分组", plan.newGroups.isEmpty())
        assertTrue("归属里也不该有它", plan.membershipsByGroup.keys.none { it == ALL_GROUP_NAME })
    }

    @Test
    fun `引用了没声明的分组名就丢掉 不凭空造分组`() {
        val remote = remoteFile(
            groups = listOf(BackupGroup("甲", createdAt = 1)),
            favorites = listOf(remoteFavorite(1, groups = listOf("甲", "查无此组"))),
        )
        val plan = planMerge(empty, remote, now)
        assertEquals(setOf("甲"), plan.membershipsByGroup.keys)
    }

    @Test
    fun `缺元数据的那条收藏仍然导入`() {
        // 少了元数据它进不了书架（那条查询是内连接），但 ♥ 角标会亮，
        // 而且用户一旦打开详情页元数据就补上了 —— 自己会好。丢掉不导反而少一条数据。
        val remote = remoteFile(favorites = listOf(remoteFavorite(1, withAlbum = false)))
        val plan = planMerge(empty, remote, now)
        assertEquals(1, plan.counts.newFavorites)
        assertTrue(plan.newAlbums.isEmpty())
    }

    @Test
    fun `同一份文件里重复的 aid 只算一次`() {
        val remote = remoteFile(
            favorites = listOf(remoteFavorite(1, addedAt = 100), remoteFavorite(1, addedAt = 200)),
        )
        val plan = planMerge(empty, remote, now)
        assertEquals(1, plan.counts.newFavorites)
        assertEquals(1, plan.newFavorites.size)
    }

    @Test
    fun `同一本在同一个分组里重复出现只留一条归属`() {
        val remote = remoteFile(
            groups = listOf(BackupGroup("待读", createdAt = 1)),
            favorites = listOf(
                remoteFavorite(1, groups = listOf("待读", "待读")),
                remoteFavorite(2, groups = listOf("待读")),
            ),
        )
        val plan = planMerge(empty, remote, now)
        assertEquals(listOf(1L, 2L), plan.membershipsByGroup.getValue("待读"))
    }

    // ---------------- 幂等 ----------------

    @Test
    fun `把计划应用之后再算一次 就什么都不用做了`() {
        // 「只增不删」的可验证形态：第二遍必须是一个空计划。
        val remote = remoteFile(
            groups = listOf(BackupGroup("待读", createdAt = 100)),
            favorites = listOf(remoteFavorite(1, addedAt = 500, groups = listOf("待读"))),
        )
        val first = planMerge(empty, remote, now)
        assertEquals(1, first.counts.newFavorites)

        // 模拟落库之后的本地状态（id 由 AUTOINCREMENT 发）
        val applied = BackupSnapshot(
            favorites = first.newFavorites,
            groups = listOf(group(id = 1, name = "待读", createdAt = 100)),
            memberships = first.membershipsByGroup.flatMap { (name, aids) ->
                aids.map { membership(groupId = 1, aid = it) }
            },
            albums = first.newAlbums,
        )
        val second = planMerge(applied, remote, now)

        assertTrue("第二遍不该再写任何东西", second.isEmpty)
        assertEquals(1, second.counts.existingFavorites)
        assertEquals(1, second.counts.reusedGroups)
    }

    // ---------------- 收藏标签 ----------------

    @Test
    fun `标签按收藏时间倒序导出`() {
        val snapshot = BackupSnapshot(
            tags = listOf(tag("旧", addedAt = 100), tag("新", addedAt = 300), tag("中", addedAt = 200)),
        )
        val file = buildBackupFile(snapshot, exportedAt = 0, appVersion = "")
        assertEquals(listOf("新", "中", "旧"), file.tags.map { it.name })
        assertEquals(listOf(300L, 200L, 100L), file.tags.map { it.addedAt })
    }

    @Test
    fun `空库导入全部标签并计数`() {
        val remote = remoteFile(tags = listOf(BackupTag("画师甲", 100), BackupTag("画师乙", 200)))
        val plan = planMerge(empty, remote, now)
        assertEquals(listOf("画师甲", "画师乙"), plan.newTags.map { it.name })
        assertEquals(2, plan.counts.newTags)
        assertEquals(0, plan.counts.existingTags)
        // 备份里的时间原样保留，列表顺序才是用户在另一台设备上看到的顺序
        assertEquals(listOf(100L, 200L), plan.newTags.map { it.addedAt })
    }

    @Test
    fun `本地已有的标签不重复导入`() {
        val snapshot = BackupSnapshot(tags = listOf(tag("画师甲", addedAt = 1)))
        val remote = remoteFile(tags = listOf(BackupTag("画师甲", 999), BackupTag("画师乙", 200)))
        val plan = planMerge(snapshot, remote, now)
        assertEquals(listOf("画师乙"), plan.newTags.map { it.name })
        assertEquals(1, plan.counts.newTags)
        assertEquals(1, plan.counts.existingTags)
    }

    @Test
    fun `备份里重复或空白的标签只留一条`() {
        val remote = remoteFile(
            tags = listOf(
                BackupTag("画师甲", 100),
                BackupTag(" 画师甲 ", 200),
                BackupTag("   ", 300),
                BackupTag("", 400),
            ),
        )
        val plan = planMerge(empty, remote, now)
        assertEquals(listOf("画师甲"), plan.newTags.map { it.name })
        assertEquals(1, plan.counts.newTags)
    }

    @Test
    fun `把标签计划应用之后再算一次 就什么都不用做了`() {
        val remote = remoteFile(tags = listOf(BackupTag("画师甲", 100)))
        val first = planMerge(empty, remote, now)
        val second = planMerge(BackupSnapshot(tags = first.newTags), remote, now)
        assertTrue("第二遍不该再写标签", second.newTags.isEmpty())
        assertTrue(second.isEmpty)
        assertEquals(1, second.counts.existingTags)
    }

    @Test
    fun `只多出标签时覆盖也会丢东西`() {
        val cloud = remoteFile(tags = listOf(BackupTag("画师甲", 1), BackupTag("画师甲", 2), BackupTag("画师乙", 3)))
        val diff = diffBackup(remoteFile(), cloud)
        // 重复的标签只算一次
        assertEquals(2, diff.cloudOnlyTags)
        assertTrue(diff.losesAnything)
    }

    // ---------------- 标签分组 ----------------

    @Test
    fun `导出时标签带上分组名`() {
        val snapshot = BackupSnapshot(
            tagGroups = listOf(FavoriteTagGroupEntity(id = 1, name = "画师", createdAt = 10)),
            tags = listOf(tag("甲", addedAt = 1, groupId = 1), tag("乙", addedAt = 2)),
        )
        val file = buildBackupFile(snapshot, exportedAt = 0, appVersion = "")
        assertEquals(listOf(BackupTagGroup(name = "画师", createdAt = 10)), file.tagGroups)
        // 导出按 addedAt 倒序：乙(2) 在前、甲(1) 在后
        assertEquals(listOf(null, "画师"), file.tags.map { it.group })
    }

    @Test
    fun `空库导入标签分组并把新标签归进去`() {
        val remote = remoteFile(
            tagGroups = listOf(BackupTagGroup("画师", 10)),
            tags = listOf(BackupTag("甲", 1, group = "画师"), BackupTag("乙", 2)),
        )
        val plan = planMerge(empty, remote, now)
        assertEquals(listOf("画师"), plan.newTagGroups.map { it.name })
        assertEquals(mapOf("甲" to "画师"), plan.tagGroupByTag)
        assertEquals(1, plan.counts.newTagGroups)
        assertEquals(0, plan.counts.reusedTagGroups)
    }

    @Test
    fun `本地同名分组直接复用`() {
        val snapshot = BackupSnapshot(
            tagGroups = listOf(FavoriteTagGroupEntity(id = 1, name = "画师", createdAt = 10)),
        )
        val remote = remoteFile(
            tagGroups = listOf(BackupTagGroup("画师", 999)),
            tags = listOf(BackupTag("甲", 1, group = "画师")),
        )
        val plan = planMerge(snapshot, remote, now)
        assertTrue(plan.newTagGroups.isEmpty())
        assertEquals(1, plan.counts.reusedTagGroups)
        assertEquals(mapOf("甲" to "画师"), plan.tagGroupByTag)
    }

    @Test
    fun `本地已有的标签不被备份改分组`() {
        // 用户在这台机器上整理过的归属优先，恢复旧备份不该把它挪回去
        val snapshot = BackupSnapshot(tags = listOf(tag("甲", groupId = null)))
        val remote = remoteFile(
            tagGroups = listOf(BackupTagGroup("画师", 10)),
            tags = listOf(BackupTag("甲", 1, group = "画师")),
        )
        val plan = planMerge(snapshot, remote, now)
        assertTrue(plan.newTags.isEmpty())
        assertTrue(plan.tagGroupByTag.isEmpty())
    }

    @Test
    fun `引用没声明的分组名时标签按未分组导入`() {
        val remote = remoteFile(
            tags = listOf(BackupTag("甲", 1, group = "查无此组")),
        )
        val plan = planMerge(empty, remote, now)
        assertEquals(1, plan.counts.newTags)
        assertTrue(plan.tagGroupByTag.isEmpty())
    }

    @Test
    fun `备份里的合成名不会变成用户分组`() {
        val remote = remoteFile(
            tagGroups = listOf(BackupTagGroup(UNGROUPED_GROUP_NAME, 1), BackupTagGroup("画师", 2)),
        )
        val plan = planMerge(empty, remote, now)
        assertEquals(listOf("画师"), plan.newTagGroups.map { it.name })
    }

    @Test
    fun `把标签分组计划应用之后再算一次 就什么都不用做了`() {
        val remote = remoteFile(
            tagGroups = listOf(BackupTagGroup("画师", 10)),
            tags = listOf(BackupTag("甲", 1, group = "画师")),
        )
        val first = planMerge(empty, remote, now)
        // 模拟 DAO 落库：分组拿到 id，标签按名字回填 groupId
        val applied = BackupSnapshot(
            tagGroups = listOf(FavoriteTagGroupEntity(id = 1, name = "画师", createdAt = 10)),
            tags = first.newTags.map { it.copy(groupId = 1) },
        )
        val second = planMerge(applied, remote, now)
        assertTrue(second.isEmpty)
        assertEquals(1, second.counts.existingTags)
        assertEquals(1, second.counts.reusedTagGroups)
    }

    @Test
    fun `云端多出来的标签分组会算进覆盖差值`() {
        val cloud = remoteFile(
            tagGroups = listOf(
                BackupTagGroup("画师", 1),
                BackupTagGroup("画师", 2),
                BackupTagGroup("风格", 3),
            ),
        )
        val diff = diffBackup(remoteFile(), cloud)
        assertEquals(2, diff.cloudOnlyTagGroups)
        assertTrue(diff.losesAnything)
    }

    @Test
    fun `本地独有的收藏 分组 标签也单独计数`() {
        val local = remoteFile(
            groups = listOf(BackupGroup("甲", 1), BackupGroup("乙", 2)),
            favorites = listOf(remoteFavorite(1), remoteFavorite(2), remoteFavorite(3)),
            tags = listOf(BackupTag("A", 1), BackupTag("B", 2)),
            tagGroups = listOf(BackupTagGroup("本机组", 1)),
        )
        val cloud = remoteFile(
            groups = listOf(BackupGroup("甲", 1)),
            favorites = listOf(remoteFavorite(3)),
            tags = listOf(BackupTag("B", 1), BackupTag("C", 2)),
        )
        val diff = diffBackup(local, cloud)
        assertEquals(2, diff.localOnlyFavorites)
        assertEquals(0, diff.cloudOnlyFavorites)
        assertEquals(1, diff.localOnlyGroups)
        assertEquals(0, diff.cloudOnlyGroups)
        assertEquals(1, diff.localOnlyTags)
        assertEquals(1, diff.cloudOnlyTags)
        assertEquals(1, diff.localOnlyTagGroups)
        assertEquals(0, diff.cloudOnlyTagGroups)
    }

    // ---------------- 备份前「云端 vs 本地」的对比 ----------------

    /**
     * 这一组是「误覆盖」的那道闸：数字说错了，用户就会按下一个本来不该按的按钮
     * （或者说服自己「云端那份没多什么」）。
     */
    @Test
    fun `比的是集合 不是数量之差`() {
        // 两边都是 2 本，但 aid 完全不同 —— 相减会得出「一样多，覆盖没事」。
        // 这正是换过设备之后最可能发生的形状。
        val local = remoteFile(favorites = listOf(remoteFavorite(3), remoteFavorite(4)))
        val cloud = remoteFile(favorites = listOf(remoteFavorite(1), remoteFavorite(2)))

        assertEquals(
            BackupDiff(cloudOnlyFavorites = 2, localOnlyFavorites = 2),
            diffBackup(local, cloud),
        )
    }

    @Test
    fun `云端多出来的收藏与分组分别计数`() {
        val local = remoteFile(
            groups = listOf(BackupGroup("待读", createdAt = 100)),
            favorites = listOf(remoteFavorite(1)),
        )
        val cloud = remoteFile(
            groups = listOf(
                BackupGroup("待读", createdAt = 100),
                BackupGroup("稍后读", createdAt = 200),
            ),
            favorites = listOf(remoteFavorite(1), remoteFavorite(2), remoteFavorite(7)),
        )

        val diff = diffBackup(local, cloud)
        assertEquals(2, diff.cloudOnlyFavorites)
        assertEquals(1, diff.cloudOnlyGroups)
        assertTrue(diff.losesAnything)
    }

    @Test
    fun `本地是超集时差值全为零`() {
        val cloud = remoteFile(
            groups = listOf(BackupGroup("待读", createdAt = 100)),
            favorites = listOf(remoteFavorite(1), remoteFavorite(2)),
        )
        // 本地是超集：云端那份本机都有，覆盖只是把它重写一遍
        val local = remoteFile(
            groups = listOf(
                BackupGroup("待读", createdAt = 100),
                BackupGroup("本机多的", createdAt = 300),
            ),
            favorites = listOf(remoteFavorite(1), remoteFavorite(2), remoteFavorite(3)),
        )

        val diff = diffBackup(local, cloud)
        assertEquals(0, diff.cloudOnlyFavorites)
        assertEquals(0, diff.cloudOnlyGroups)
        assertTrue(!diff.losesAnything)
    }

    @Test
    fun `云端那份是空的时差值全为零`() {
        // 今天早些时候备份过、但那时书架是空的（刚清过缓存就备份了）。
        // 这时云端确实什么都没有 —— 对应确认框那句「本机都有」。
        val diff = diffBackup(
            local = remoteFile(favorites = listOf(remoteFavorite(1))),
            cloud = remoteFile(),
        )
        assertTrue(!diff.losesAnything)
    }

    @Test
    fun `手改过的备份里重复的 aid 只算一次`() {
        // 备份文件理论上不会重复，但用户手改过的那份会。按条数报会把一个丢了的
        // 收藏说成两个，用户对着一个数不出来的差额去找，只会更慌。
        val cloud = remoteFile(favorites = listOf(remoteFavorite(1), remoteFavorite(1)))
        assertEquals(1, diffBackup(remoteFile(), cloud).cloudOnlyFavorites)
    }
}
