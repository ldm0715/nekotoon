package com.nekotoon.app.data.repo

import com.nekotoon.app.data.db.FavoriteTagEntity
import com.nekotoon.app.data.db.FavoriteTagGroupEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 标签行 → 抽屉的切分规则。
 *
 * 这一层错了不会崩，只会表现成「刚建的分组看不见」「未分组的标签整块消失」
 * 「标签在抽屉之间乱跑」，所以在 JVM 上钉住。
 */
class TagDrawersTest {

    private fun tag(name: String, groupId: Long? = null) =
        FavoriteTagEntity(name = name, addedAt = 1, groupId = groupId)

    private fun group(id: Long, name: String, createdAt: Long = id) =
        FavoriteTagGroupEntity(id = id, name = name, createdAt = createdAt)

    @Test
    fun `没有分组时只有未分组抽屉`() {
        val drawers = buildTagDrawers(listOf(tag("甲"), tag("乙")), emptyList())
        assertEquals(1, drawers.size)
        assertEquals(TAG_UNGROUPED_DRAWER, drawers.single().key)
        assertEquals(UNGROUPED_GROUP_NAME, drawers.single().name)
        assertEquals(listOf("甲", "乙"), drawers.single().tags.map { it.name })
    }

    @Test
    fun `既没有标签也没有分组时仍有未分组抽屉`() {
        // 未分组是**默认的家**，不能因为暂时是空的就消失
        val drawers = buildTagDrawers(emptyList(), emptyList())
        assertEquals(1, drawers.size)
        assertEquals(UNGROUPED_GROUP_NAME, drawers.single().name)
        assertTrue(drawers.single().tags.isEmpty())
    }

    @Test
    fun `每个分组一个抽屉 空的也留着`() {
        val drawers = buildTagDrawers(
            tags = listOf(tag("甲", groupId = 1)),
            groups = listOf(group(1, "画师"), group(2, "风格")),
        )
        assertEquals(listOf("画师", "风格", UNGROUPED_GROUP_NAME), drawers.map { it.name })
        assertEquals(listOf("甲"), drawers[0].tags.map { it.name })
        assertTrue(drawers[1].tags.isEmpty())
        assertTrue(drawers[2].tags.isEmpty())
    }

    @Test
    fun `未分组永远排在最后`() {
        val drawers = buildTagDrawers(
            tags = listOf(tag("甲", groupId = 1), tag("乙")),
            groups = listOf(group(1, "画师")),
        )
        assertEquals(listOf("画师", UNGROUPED_GROUP_NAME), drawers.map { it.name })
        assertEquals(listOf("乙"), drawers.last().tags.map { it.name })
        assertNull(drawers.last().groupId)
    }

    @Test
    fun `指向不存在的分组的标签按未分组处理`() {
        val drawers = buildTagDrawers(
            tags = listOf(tag("甲", groupId = 999)),
            groups = listOf(group(1, "画师")),
        )
        val ungrouped = drawers.last()
        assertEquals(UNGROUPED_GROUP_NAME, ungrouped.name)
        assertEquals(listOf("甲"), ungrouped.tags.map { it.name })
    }

    @Test
    fun `抽屉内保持标签原有顺序`() {
        val drawers = buildTagDrawers(
            tags = listOf(tag("新"), tag("中"), tag("旧")),
            groups = listOf(group(1, "画师")),
        )
        assertEquals(listOf("新", "中", "旧"), drawers.last().tags.map { it.name })
    }
}
