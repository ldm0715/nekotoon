package com.nekotoon.app.ui.detail

import com.nekotoon.app.data.api.dto.AlbumBrief
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RelatedAlbumsTest {

    private fun brief(id: Long) = AlbumBrief(id = id, title = "作品 $id", cover = "")

    @Test
    fun `滤掉当前作品`() {
        val result = relatedAlbums(listOf(brief(1), brief(2), brief(3), brief(4)), aid = 2)

        assertEquals(listOf(1L, 3L, 4L), result.map { it.id })
    }

    @Test
    fun `截到 12 条`() {
        val result = relatedAlbums((1L..20L).map(::brief), aid = 99)

        assertEquals(12, result.size)
        assertEquals((1L..12L).toList(), result.map { it.id })
    }

    @Test
    fun `不足 3 条整块不出现`() {
        assertTrue(relatedAlbums(listOf(brief(1), brief(2)), aid = 99).isEmpty())
        // 自己也在列表里时，滤掉之后只剩两条 —— 同样不出现
        assertTrue(relatedAlbums(listOf(brief(1), brief(2), brief(9)), aid = 9).isEmpty())
    }

    @Test
    fun `恰好 3 条保留`() {
        val result = relatedAlbums(listOf(brief(1), brief(2), brief(3)), aid = 99)

        assertEquals(listOf(1L, 2L, 3L), result.map { it.id })
    }
}
