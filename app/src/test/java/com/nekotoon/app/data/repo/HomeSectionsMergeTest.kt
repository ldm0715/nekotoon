package com.nekotoon.app.data.repo

import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.api.dto.HomeSection
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeSectionsMergeTest {

    private fun section(cateId: Int, title: String, itemIds: List<Long> = listOf(cateId.toLong() * 10 + 1)) =
        HomeSection(
            title = title,
            cate_id = cateId,
            items = itemIds.map { AlbumBrief(id = it, title = "title-$it", cover = "/$it.jpg") },
        )

    @Test
    fun mergesExtraCategoriesInOfficialOrder() {
        val base = listOf(
            section(0, "最新更新"),
            section(5, "同人誌"),
            section(6, "單行本"),
            section(19, "韓漫"),
            section(3, "寫真&Cosplay"),
        )
        val extras = listOf(
            section(7, "雜誌&短篇"),
            section(22, "3D&漫畫"),
            section(37, "AI圖集"),
        )

        val merged = mergeHomeSections(base, extras)

        assertEquals(listOf(0, 5, 6, 7, 3, 19, 22, 37), merged.map { it.cate_id })
        assertEquals(
            listOf("最新更新", "同人誌", "單行本", "雜誌&短篇", "寫真&Cosplay", "韓漫", "3D&漫畫", "AI圖集"),
            merged.map { it.title },
        )
    }

    @Test
    fun deduplicatesWhenServerAlreadyReturnsExtraCategory() {
        val base = listOf(
            section(0, "最新更新"),
            section(7, "官方雜誌", itemIds = listOf(701L)),
        )
        val extras = listOf(
            section(7, "雜誌&短篇", itemIds = listOf(702L)),
            section(22, "3D&漫畫", itemIds = listOf(2201L)),
        )

        val merged = mergeHomeSections(base, extras)

        assertEquals(listOf(0, 7, 22), merged.map { it.cate_id })
        assertEquals("官方雜誌", merged[1].title)
        assertEquals(listOf(701L), merged[1].items.map { it.id })
    }

    @Test
    fun replacesEmptyBaseSectionAndSkipsEmptyExtras() {
        val base = listOf(
            section(0, "最新更新"),
            section(7, "雜誌&短篇", itemIds = emptyList()),
        )
        val extras = listOf(
            section(7, "雜誌&短篇", itemIds = listOf(701L)),
            section(22, "3D&漫畫", itemIds = emptyList()),
            section(37, "AI圖集", itemIds = listOf(3701L)),
        )

        val merged = mergeHomeSections(base, extras)

        assertEquals(listOf(0, 7, 37), merged.map { it.cate_id })
        assertEquals(listOf(701L), merged[1].items.map { it.id })
    }

    @Test
    fun keepsUnknownServerCategoriesAtTailInOriginalOrder() {
        val base = listOf(
            section(99, "新分类A"),
            section(0, "最新更新"),
            section(88, "新分类B"),
        )
        val extras = listOf(
            section(37, "AI圖集"),
        )

        val merged = mergeHomeSections(base, extras)

        assertEquals(listOf(0, 37, 99, 88), merged.map { it.cate_id })
    }
}
