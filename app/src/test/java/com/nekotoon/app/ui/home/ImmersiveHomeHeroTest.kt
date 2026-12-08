package com.nekotoon.app.ui.home

import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.api.dto.HomeSection
import org.junit.Assert.assertEquals
import org.junit.Test

class ImmersiveHomeHeroTest {

    private fun album(id: Long) = AlbumBrief(id = id, title = "作品 $id", cover = "/$id.jpg")

    @Test
    fun `每组各取第一本并受上限截断`() {
        val sections = (1..6).map { idx ->
            HomeSection(
                title = "分组$idx",
                cate_id = idx,
                items = listOf(album(idx * 10L + 1), album(idx * 10L + 2)),
            )
        }
        val picked = selectHomeHeroAlbums(sections, limit = 5)
        assertEquals(listOf(11L, 21L, 31L, 41L, 51L), picked.map { it.id })
    }

    @Test
    fun `分组数不足上限时按轮次补位并按 id 去重`() {
        val sections = listOf(
            HomeSection(title = "最新", cate_id = 1, items = listOf(album(1), album(2), album(3))),
            HomeSection(title = "热门", cate_id = 2, items = listOf(album(1), album(4), album(5))),
        )
        val picked = selectHomeHeroAlbums(sections, limit = 5)
        assertEquals(listOf(1L, 2L, 4L, 3L, 5L), picked.map { it.id })
    }

    @Test
    fun `空分组或总条数不足时原样返回不死循环`() {
        val sections = listOf(
            HomeSection(title = "空组", cate_id = 1, items = emptyList()),
            HomeSection(title = "单本", cate_id = 2, items = listOf(album(9))),
        )
        assertEquals(listOf(9L), selectHomeHeroAlbums(sections, limit = 5).map { it.id })
        assertEquals(emptyList<AlbumBrief>(), selectHomeHeroAlbums(emptyList(), limit = 5))
    }
}
