package com.nekotoon.app.ui.common

import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.api.dto.AlbumListData
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CursorAlbumsSourceTest {

    private fun album(id: Long) = AlbumBrief(id = id, title = "作品 $id", cover = "")

    private fun page(nextCursor: Long, ended: Boolean = false) = AlbumListData(
        list = listOf(album(1)),
        nextCursor = nextCursor,
        ended = ended,
    )

    @Test
    fun `首页不带游标 之后逐页带上响应的游标`() = runBlocking {
        val seen = mutableListOf<Long?>()
        val source = CursorAlbumsSource { cursor ->
            seen += cursor
            page(nextCursor = 120)
        }

        source.load(page = 1)
        source.load(page = 2)

        assertEquals(listOf(null, 120L), seen)
    }

    @Test
    fun `重置之后从首页重新开始`() = runBlocking {
        val seen = mutableListOf<Long?>()
        val source = CursorAlbumsSource { cursor ->
            seen += cursor
            page(nextCursor = 120)
        }

        source.load(page = 1)
        source.reset()
        source.load(page = 1)

        assertEquals(listOf(null, null), seen)
    }

    @Test
    fun `ended 或游标归零时到底`() {
        val source = CursorAlbumsSource { page(0) }

        assertTrue("有游标就还能翻", source.hasMore(page(120), page = 1))
        assertFalse("ended 为真", source.hasMore(page(120, ended = true), page = 1))
        assertFalse("游标归零", source.hasMore(page(0), page = 1))
        assertFalse("空页", source.hasMore(AlbumListData(nextCursor = 120), page = 1))
    }
}
