package com.wnacgreader.app.data.repo

import com.wnacgreader.app.data.db.AlbumEntity
import com.wnacgreader.app.data.db.FavoriteGroupEntity
import com.wnacgreader.app.data.db.ShelfRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * 收藏分组的两个纯函数。
 *
 * 这两个函数把「哪些作品属于哪个分组」和「弹层上显示几个」都变成了可测的纯逻辑 ——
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

    // ---------- buildGroupItems ----------

    @Test
    fun `默认恒在第一位且计的是收藏总数`() {
        val items = buildGroupItems(groups, emptyMap(), setOf(1L, 2L, 3L))

        val first = items.first()
        assertNull("「默认」必须靠 id == null 判据，不能靠名字", first.id)
        assertEquals(DEFAULT_GROUP_NAME, first.name)
        assertEquals(3, first.count)
    }

    @Test
    fun `用户分组保持输入顺序`() {
        val names = buildGroupItems(groups, emptyMap(), emptySet()).drop(1).map { it.name }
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
    }

    @Test
    fun `空分组照样出现在名单里`() {
        val items = buildGroupItems(groups, emptyMap(), emptySet())
        assertEquals(0, items.first { it.name == "空分组" }.count)
        assertEquals(4, items.size) // 默认 + 3 个分组
    }

    @Test
    fun `没有收藏时默认那一行仍在且计数为零`() {
        val items = buildGroupItems(groups, emptyMap(), emptySet())
        assertNull(items.first().id)
        assertEquals(0, items.first().count)
    }

    // ---------- favoritesInGroup ----------

    @Test
    fun `默认分组返回原列表本身且顺序不变`() {
        val rows = listOf(row(1), row(2), row(3))

        val filtered = favoritesInGroup(rows, emptyMap(), groupId = null)

        assertSame("不筛就该是同一个实例，别白白 copy 一遍", rows, filtered)
    }

    @Test
    fun `筛选保留收藏列表的顺序而不是成员表的顺序`() {
        val rows = listOf(row(3), row(2), row(1))
        val memberships = mapOf(1L to setOf(10L), 2L to setOf(10L), 3L to setOf(10L))

        val filtered = favoritesInGroup(rows, memberships, groupId = 10L)

        assertEquals(listOf(3L, 2L, 1L), filtered.map { it.album.aid })
    }

    @Test
    fun `只保留属于该分组的作品`() {
        val rows = listOf(row(1), row(2), row(3))
        val memberships = mapOf(1L to setOf(10L), 2L to setOf(20L), 3L to setOf(10L, 20L))

        assertEquals(listOf(1L, 3L), favoritesInGroup(rows, memberships, 10L).map { it.album.aid })
        assertEquals(listOf(2L, 3L), favoritesInGroup(rows, memberships, 20L).map { it.album.aid })
    }

    @Test
    fun `未知分组返回空列表`() {
        val rows = listOf(row(1), row(2))
        assertEquals(emptyList<ShelfRow>(), favoritesInGroup(rows, emptyMap(), groupId = 999L))
    }

    @Test
    fun `没有任何归属的作品不出现在任何分组里`() {
        val rows = listOf(row(1), row(2))
        val memberships = mapOf(1L to setOf(10L))

        assertEquals(listOf(1L), favoritesInGroup(rows, memberships, 10L).map { it.album.aid })
    }
}
