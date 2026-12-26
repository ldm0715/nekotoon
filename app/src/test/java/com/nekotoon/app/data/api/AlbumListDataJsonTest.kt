package com.nekotoon.app.data.api

import com.nekotoon.app.data.api.dto.AlbumListData
import com.nekotoon.app.data.api.dto.ApiEnvelope
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `AlbumListData` 的线上字段形状。这条是踩过的坑：
 *
 * `ended` 在不同接口里形状不同 —— `ranking` 给整数 `"ended":1`、`user_albums` 给
 * 布尔 `"ended":false`。按单一类型建模会让整个响应解码失败，症状是详情页
 * 「热门推荐」一直显示「没加载出来」，或投稿者页分页报错。
 */
class AlbumListDataJsonTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun rankingAcceptsEmptyTotalOnTheFinalPage() {
        val raw = """{"code":0,"data":{"list":[],"page":2,"total":"","nextCursor":0,"ended":1}}"""
        val result = json.decodeFromString<ApiEnvelope<AlbumListData>>(raw).unwrap()
        assertNull(result.total)
        assertTrue(result.ended)
        assertTrue(result.list.isEmpty())
    }

    @Test
    fun unknownTotalsDoNotDiscardItemsOrTheCursor() {
        val data = json.decodeFromString<AlbumListData>(
            """{"total":"","pages":"","count":"","nextCursor":"312","ended":0,
                "list":[{"id":8,"title":"a","cover":""}]}""",
        )
        assertNull(data.total)
        assertNull(data.pages)
        assertNull(data.count)
        assertEquals(312L, data.nextCursor)
        assertEquals(8L, data.list.single().id)
        assertFalse(data.ended)
        val numbers = json.decodeFromString<AlbumListData>("""{"total":"42","pages":2,"count":0}""")
        assertEquals(42, numbers.total)
        assertEquals(2, numbers.pages)
        assertEquals(0, numbers.count)
    }

    @Test
    fun filteredAlbumListAcceptsSparseNumericKeysAndEmptyObjects() {
        val data = json.decodeFromString<AlbumListData>(
            """{"list":{"2":{"id":8,"title":"a","cover":""},"10":{"id":5,"title":"b","cover":""}},
                "page":2,"pages":4,"has_more":true,"nextCursor":""}""",
        )
        assertEquals(listOf(8L, 5L), data.list.map { it.id })
        assertEquals(true, data.has_more)
        val empty = json.decodeFromString<AlbumListData>("""{"list":{},"has_more":0}""")
        assertTrue(empty.list.isEmpty())
        assertEquals(false, empty.has_more)
        val holes = json.decodeFromString<AlbumListData>(
            """{"list":[null,{"id":7,"title":"t","cover":""},null],"pages":3}""",
        )
        assertEquals(7L, holes.list.single().id)
        assertTrue(runCatching { json.decodeFromString<AlbumListData>("""{"list":{"error":1}}""") }.isFailure)
    }

    @Test
    fun `ranking 推荐位的 ended 是整数 1`() {
        val data = json.decodeFromString<AlbumListData>(
            """{"list":[],"page":1,"nextCursor":0,"ended":1}""",
        )

        assertTrue("1 要读成 true", data.ended)
    }

    @Test
    fun `整数 0 读成 false`() {
        val data = json.decodeFromString<AlbumListData>(
            """{"list":[],"nextCursor":398645,"ended":0}""",
        )

        assertFalse(data.ended)
    }

    @Test
    fun `user_albums 的 ended 是布尔`() {
        val data = json.decodeFromString<AlbumListData>(
            """{
                "user":{"id":3,"name":"飞鸟","avatar":"userpic/a.jpg","tougao":164286},
                "list":[],
                "nextCursor":398645,
                "ended":false
            }""",
        )

        assertEquals("飞鸟", data.user?.name)
        assertTrue(data.nextCursor > 0)
        assertFalse(data.ended)
    }

    @Test
    fun searchFacetsObjectAndNextCursor() {
        val data = json.decodeFromString<AlbumListData>(
            """{
                "list":[],
                "count":120,
                "next":"cursor_2",
                "ended":false,
                "facets":{"1":80,"12":40}
            }""",
        )

        assertEquals(120, data.count)
        assertEquals("cursor_2", data.next)
        assertFalse(data.ended)
        assertEquals(mapOf("1" to 80, "12" to 40), data.facets)
    }

    @Test
    fun searchFacetsEmptyPhpArray() {
        val data = json.decodeFromString<AlbumListData>(
            """{"list":[],"count":0,"facets":[]}""",
        )

        assertEquals(emptyMap<String, Int>(), data.facets)
    }

    @Test
    fun searchFacetsNullOrMissing() {
        val nullData = json.decodeFromString<AlbumListData>("""{"list":[],"facets":null}""")
        val missingData = json.decodeFromString<AlbumListData>("""{"list":[]}""")

        assertEquals(null, nullData.facets)
        assertEquals(null, missingData.facets)
    }
}
