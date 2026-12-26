package com.nekotoon.app.data.api

import com.nekotoon.app.data.api.dto.AlbumDetail
import com.nekotoon.app.data.api.dto.AlbumListData
import com.nekotoon.app.data.api.dto.ChaptersData
import com.nekotoon.app.data.repo.chaptersQuery
import com.nekotoon.app.data.repo.detailQuery
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeriesJsonTest {

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

    @Test
    fun `列表项的 is_series 数字与字符串都认`() {
        val data = json.decodeFromString<AlbumListData>(
            """{"list":[
                {"id":1,"title":"a","cover":"","pages":5,"is_series":1,"series_status":"1"},
                {"id":2,"title":"b","cover":"","pages":24,"is_series":"0"},
                {"id":3,"title":"c","cover":"","pages":24}
            ]}""",
        )
        assertTrue(data.list[0].is_series)
        assertEquals(1, data.list[0].series_status)
        assertFalse(data.list[1].is_series)
        assertFalse(data.list[2].is_series)
    }

    @Test
    fun `详情的 series 吃字符串 id 与空串`() {
        val detail = json.decodeFromString<AlbumDetail>(
            """{"id":10,"title":"t","cover":"","pages":30,
                "series":{"id":"99","title":"s","idx":"3","total":5,"prev_aid":"9","next_aid":""}}""",
        )
        val ref = detail.series!!
        assertEquals(99L, ref.id)
        assertEquals(3, ref.idx)
        assertEquals(9L, ref.prev_aid)
        assertEquals(0L, ref.next_aid)
    }

    @Test
    fun `合集话数优先 chapters_total`() {
        val detail = json.decodeFromString<AlbumDetail>(
            """{"id":1,"title":"t","cover":"","pages":5,"is_series":1,"chapters_total":7}""",
        )
        assertEquals(7, detail.chapterCount)
        assertNull(detail.series)
    }

    @Test
    fun `章节列表`() {
        val data = json.decodeFromString<ChaptersData>(
            """{"list":[{"id":"101","title":"x","cover":"//t","idx":1,"pages":"20","time":"2026-10-01"}],"total":"1"}""",
        )
        assertEquals(101L, data.list[0].id)
        assertEquals(1, data.total)
    }

    @Test
    fun otaChapterAndDetailFlags() {
        val chapters = json.decodeFromString<ChaptersData>(
            """{"list":[{"id":10,"has_mtr":"1","has_mcolor":1,"mcolor_style":"lighting",
                "mcolor_styles":[" lighting ","","default","lighting"]}]}""",
        )
        val chapter = chapters.list.single()
        assertTrue(chapter.has_mtr && chapter.has_mcolor)
        assertEquals("lighting", chapter.mcolor_style)
        assertEquals(listOf("lighting", "default"), chapter.mcolor_styles)
        val raw = """{"id":10,"title":"t","cover":"","can_tag_edit":1,"is_tag_priv":"1",
            "author_blocked":true,"blocked_tags":["abc"],"drama":0,"has_drama":"1","mcolor_style":"lighting"}"""
        val detail = json.decodeFromString<AlbumDetail>(raw)
        assertTrue(detail.can_tag_edit && detail.is_tag_priv && detail.author_blocked)
        assertEquals(listOf("abc"), detail.blocked_tags)
        assertFalse(detail.drama)
        assertTrue(detail.has_drama)
        assertEquals(listOf("lighting"), detail.mcolor_styles)
        val brief = json.decodeFromString<AlbumListData>("""{"list":[$raw]}""").list.single()
        assertTrue(brief.has_drama)
        assertEquals(detail.mcolor_styles, brief.mcolor_styles)
    }

    @Test
    fun `chapters 与 detail 的参数名`() {
        assertEquals(
            mapOf("sid" to "5", "page" to "2", "limit" to "100", "order" to "desc"),
            chaptersQuery(5, 2, 100, desc = true),
        )
        assertEquals(mapOf("aid" to "1", "sid" to null), detailQuery(1, null))
        assertEquals("9", detailQuery(1, 9)["sid"])
    }
}
