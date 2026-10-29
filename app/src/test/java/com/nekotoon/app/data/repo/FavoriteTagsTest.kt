package com.nekotoon.app.data.repo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「收藏标签」弹层的增删计算。
 *
 * 两条不变式：① 只动候选范围内（这本作品的标签）的标签；
 * ② 按「相对打开时状态」的差值算，所以预勾选还没加载出来时保存**不会误删**任何东西。
 */
class FavoriteTagsTest {

    @Test
    fun `标签名去空白 丢空串 去重 保序`() {
        assertEquals(
            listOf("画师甲", "FullColor", "中文"),
            normalizeTagNames(listOf(" 画师甲 ", "FullColor", "  ", "画师甲", "中文", "")),
        )
    }

    @Test
    fun `原本都没收藏时全选只返回新增`() {
        val change = tagSelectionChange(listOf("甲", "乙"), favorited = emptySet(), selected = setOf("甲", "乙"))
        assertEquals(listOf("甲", "乙"), change.add)
        assertTrue(change.remove.isEmpty())
    }

    @Test
    fun `取消一个已收藏的标签只移除它`() {
        val change = tagSelectionChange(listOf("甲", "乙"), favorited = setOf("甲"), selected = emptySet())
        assertTrue(change.add.isEmpty())
        assertEquals(listOf("甲"), change.remove)
    }

    @Test
    fun `取消勾选一个本来就没收藏的标签 什么都不做`() {
        // 预勾选还没加载出来时（`favorited` 是空集），「没勾 = 取消」会把全局表里
        // 同名的标签一起删掉。按差值算之后这里必须是空操作。
        val change = tagSelectionChange(listOf("甲", "乙"), favorited = emptySet(), selected = emptySet())
        assertTrue(change.isEmpty)
    }

    @Test
    fun `同时勾新的与取消旧的`() {
        val change = tagSelectionChange(
            candidates = listOf("甲", "乙", "丙"),
            favorited = setOf("甲"),
            selected = setOf("乙"),
        )
        assertEquals(listOf("乙"), change.add)
        assertEquals(listOf("甲"), change.remove)
    }

    @Test
    fun `候选之外的标签不受影响`() {
        // 已收藏集合里有别的作品带来的标签，它不在候选里：既不该被删，也不该被重写
        val change = tagSelectionChange(
            candidates = listOf("甲"),
            favorited = setOf("别的作品上的标签"),
            selected = emptySet(),
        )
        assertTrue(change.isEmpty)
    }

    @Test
    fun `勾选了候选之外的标签不会进新增`() {
        val change = tagSelectionChange(
            candidates = listOf("甲"),
            favorited = emptySet(),
            selected = setOf("甲", "别的作品上的标签"),
        )
        assertEquals(listOf("甲"), change.add)
        assertTrue(change.remove.isEmpty())
    }

    @Test
    fun `候选为空时什么都不做`() {
        assertTrue(tagSelectionChange(emptyList(), favorited = setOf("甲"), selected = setOf("甲")).isEmpty)
    }

    @Test
    fun `候选里有重复时只算一次`() {
        val change = tagSelectionChange(
            candidates = listOf("甲", "甲", " 甲 "),
            favorited = emptySet(),
            selected = setOf("甲"),
        )
        assertEquals(listOf("甲"), change.add)
        assertTrue(change.remove.isEmpty())
    }

    @Test
    fun `勾选与已收藏集合带空白时按规格化后的名字比较`() {
        val change = tagSelectionChange(
            candidates = listOf("甲"),
            favorited = setOf(" 甲 "),
            selected = setOf("甲"),
        )
        assertTrue(change.isEmpty)
    }
}
