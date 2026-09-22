package com.nekotoon.app.data.repo

import com.nekotoon.app.data.db.AlbumEntity
import com.nekotoon.app.data.db.FavoriteGroupEntity
import com.nekotoon.app.data.db.ShelfRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * 收藏分组的几个纯函数。
 *
 * 它们把「哪些作品属于哪个分组」「弹层上显示几个」「卡片角标写什么」都变成了可测的纯逻辑 ——
 * 换句话说，这个功能里唯一有分支的部分。DB 那边（Room 的真实行为）本项目没有测试基建，
 * 只能真机验；见 `docs/changes/favorite-groups.md` 末尾的「验收清单」。
 */
class FavoriteGroupsTest {

    private fun row(aid: Long) = ShelfRow(album = AlbumEntity(aid = aid, title = "t$aid", cover = "c"))

    private val groups = listOf(
        FavoriteGroupEntity(id = 10, name = "本子", createdAt = 1),
        FavoriteGroupEntity(id = 20, name = "待读", createdAt = 2),
        FavoriteGroupEntity(id = 30, name = "空分组", createdAt = 3),
    )

    /** 用户分组那一行（跳过合成的「全部」「未分组」）。 */
    private fun List<FavoriteGroupItem>.userGroups() = filter { it.id != null }

    // ---------- buildGroupItems ----------

    @Test
    fun `全部恒在第一位且计的是收藏总数`() {
        val items = buildGroupItems(groups, emptyMap(), setOf(1L, 2L, 3L))

        val first = items.first()
        assertEquals("「全部」必须靠 filter 判据，不能靠名字", GroupFilter.All, first.filter)
        assertEquals(ALL_GROUP_NAME, first.name)
        assertEquals(3, first.count)
    }

    @Test
    fun `未分组恒在第二位且计的是没有归属的那些`() {
        val memberships = mapOf(1L to setOf(10L), 3L to setOf(10L, 20L))
        val items = buildGroupItems(groups, memberships, setOf(1L, 2L, 3L))

        val second = items[1]
        assertEquals(GroupFilter.Ungrouped, second.filter)
        assertEquals(UNGROUPED_GROUP_NAME, second.name)
        assertEquals(1, second.count)
    }

    @Test
    fun `用户分组保持输入顺序`() {
        val names = buildGroupItems(groups, emptyMap(), emptySet()).userGroups().map { it.name }
        assertEquals(listOf("本子", "待读", "空分组"), names)
    }

    @Test
    fun `计数等于收藏与分组的交集大小`() {
        val memberships = mapOf(
            1L to setOf(10L),
            2L to setOf(10L, 20L),
            3L to setOf(20L),
        )

        val items = buildGroupItems(groups, memberships, setOf(1L, 2L, 3L)).associateBy { it.name }

        assertEquals(2, items.getValue("本子").count)
        assertEquals(2, items.getValue("待读").count)
    }

    @Test
    fun `指向非收藏作品的孤儿成员不抬高任何计数`() {
        // 99 已经从收藏里取消了，但成员表里还留着一行（取消收藏那条级联清理是
        // 纯 JVM 测试抓不到的地方，所以这里反过来守住「就算漏了也不会显示错数字」）
        val memberships = mapOf(
            1L to setOf(10L),
            99L to setOf(10L, 20L),
        )

        val items = buildGroupItems(groups, memberships, setOf(1L)).associateBy { it.name }

        assertEquals(1, items.getValue("本子").count)
        assertEquals("孤儿成员不该让空分组看起来有内容", 0, items.getValue("待读").count)
        assertEquals("孤儿成员也不该让「未分组」少算", 0, items.getValue(UNGROUPED_GROUP_NAME).count)
    }

    @Test
    fun `空分组照样出现在名单里`() {
        val items = buildGroupItems(groups, emptyMap(), emptySet())
        assertEquals(0, items.first { it.name == "空分组" }.count)
        assertEquals(5, items.size) // 全部 + 未分组 + 3 个分组
    }

    @Test
    fun `没有收藏时合成的两行仍在且计数为零`() {
        val items = buildGroupItems(groups, emptyMap(), emptySet())
        assertEquals(GroupFilter.All, items.first().filter)
        assertEquals(0, items.first().count)
        assertEquals(0, items[1].count)
    }

    // ---------- favoritesInFilter ----------

    @Test
    fun `全部返回原列表本身且顺序不变`() {
        val rows = listOf(row(1), row(2), row(3))

        val filtered = favoritesInFilter(rows, emptyMap(), GroupFilter.All)

        assertSame("不筛就该是同一个实例，别白白 copy 一遍", rows, filtered)
    }

    @Test
    fun `筛选保留收藏列表的顺序而不是成员表的顺序`() {
        val rows = listOf(row(3), row(2), row(1))
        val memberships = mapOf(1L to setOf(10L), 2L to setOf(10L), 3L to setOf(10L))

        val filtered = favoritesInFilter(rows, memberships, GroupFilter.In(10L))

        assertEquals(listOf(3L, 2L, 1L), filtered.map { it.album.aid })
    }

    @Test
    fun `只保留属于该分组的作品`() {
        val rows = listOf(row(1), row(2), row(3))
        val memberships = mapOf(1L to setOf(10L), 2L to setOf(20L), 3L to setOf(10L, 20L))

        val in10 = favoritesInFilter(rows, memberships, GroupFilter.In(10L)).map { it.album.aid }
        val in20 = favoritesInFilter(rows, memberships, GroupFilter.In(20L)).map { it.album.aid }

        assertEquals(listOf(1L, 3L), in10)
        assertEquals(listOf(2L, 3L), in20)
    }

    @Test
    fun `未分组只保留一个归属都没有的作品`() {
        val rows = listOf(row(1), row(2), row(3))
        val memberships = mapOf(1L to setOf(10L), 3L to setOf(10L, 20L))

        val ungrouped = favoritesInFilter(rows, memberships, GroupFilter.Ungrouped)

        assertEquals(listOf(2L), ungrouped.map { it.album.aid })
    }

    @Test
    fun `未知分组返回空列表`() {
        val rows = listOf(row(1), row(2))
        assertEquals(
            emptyList<ShelfRow>(),
            favoritesInFilter(rows, emptyMap(), GroupFilter.In(999L)),
        )
    }

    @Test
    fun `没有任何归属的作品不出现在任何分组里`() {
        val rows = listOf(row(1), row(2))
        val memberships = mapOf(1L to setOf(10L))

        val filtered = favoritesInFilter(rows, memberships, GroupFilter.In(10L))

        assertEquals(listOf(1L), filtered.map { it.album.aid })
    }

    // ---------- groupLabelOf ----------

    @Test
    fun `只有一个分组时角标就是那个名字`() {
        val items = buildGroupItems(groups, emptyMap(), emptySet())
        val label = groupLabelOf(items, mapOf(1L to setOf(20L)), aid = 1L)

        assertEquals("待读", label)
    }

    @Test
    fun `多个分组时角标是第一个名字加N`() {
        val items = buildGroupItems(groups, emptyMap(), emptySet())
        // 顺序按 `groups`（= 分组的创建顺序），不是按 Set 的迭代顺序
        val label = groupLabelOf(items, mapOf(1L to setOf(30L, 10L, 20L)), aid = 1L)

        assertEquals("本子 | +2", label)
    }

    @Test
    fun `没有归属时不画角标`() {
        val items = buildGroupItems(groups, emptyMap(), emptySet())

        assertNull(groupLabelOf(items, mapOf(1L to setOf(10L)), aid = 2L))
        assertNull(groupLabelOf(items, emptyMap(), aid = 1L))
    }

    @Test
    fun `指向已删分组的孤儿归属不算数`() {
        val items = buildGroupItems(groups, emptyMap(), emptySet())
        // 999 那个分组已经解散了，成员行理论上会一起没，但真漏了也不该显示成「本子 | +1」
        val label = groupLabelOf(items, mapOf(1L to setOf(10L, 999L)), aid = 1L)

        assertEquals("本子", label)
    }
}
