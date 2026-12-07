package com.nekotoon.app.ui.common

import com.nekotoon.app.data.api.dto.AlbumDetail
import com.nekotoon.app.data.api.dto.AlbumListData
import com.nekotoon.app.data.api.dto.ChaptersData
import com.nekotoon.app.data.repo.toBrief
import com.nekotoon.app.data.repo.toEntity
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiBadgesTest {

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

    @Test
    fun `上色风格名称映射对齐官方`() {
        assertEquals("厚涂", aiColorStyleLabel(""))
        assertEquals("厚涂", aiColorStyleLabel("  "))
        assertEquals("厚涂", aiColorStyleLabel("default"))
        assertEquals("光影", aiColorStyleLabel("lighting"))
        assertEquals("光影", aiColorStyleLabel(" lighting "))
        assertEquals("watercolor", aiColorStyleLabel("watercolor"))
    }

    @Test
    fun `上色标签按开关拼接风格`() {
        assertEquals("AI上色", aiColorLabel("lighting", showStyle = false))
        assertEquals("AI上色 · 光影", aiColorLabel("lighting", showStyle = true))
        assertEquals("AI上色 · 厚涂", aiColorLabel("", showStyle = true))
    }

    @Test
    fun `列表与详情与章节的 AI 字段兼容数字和布尔与缺省`() {
        val list = json.decodeFromString<AlbumListData>(
            """{"list":[
                {"id":1,"title":"a","cover":"","has_mtr":1,"has_mcolor":1},
                {"id":2,"title":"b","cover":"","has_mtr":"0","has_mcolor":true},
                {"id":3,"title":"c","cover":""}
            ]}""",
        ).list
        assertTrue(list[0].has_mtr)
        assertTrue(list[0].has_mcolor)
        assertFalse(list[1].has_mtr)
        assertTrue(list[1].has_mcolor)
        assertFalse(list[2].has_mtr)
        assertFalse(list[2].has_mcolor)

        val detail = json.decodeFromString<AlbumDetail>(
            """{"id":10,"title":"t","cover":"","has_mtr":1,"has_mcolor":"1","mcolor_style":"lighting"}""",
        )
        assertTrue(detail.has_mtr)
        assertTrue(detail.has_mcolor)
        assertEquals("lighting", detail.mcolor_style)

        val entity = detail.toEntity(now = 100L)
        assertTrue(entity.hasMtr)
        assertTrue(entity.hasMcolor)
        val brief = entity.toBrief()
        assertTrue(brief.has_mtr)
        assertTrue(brief.has_mcolor)

        val chapters = json.decodeFromString<ChaptersData>(
            """{"list":[
                {"id":"101","title":"c1","cover":"","idx":1,"pages":20,"has_mtr":1,"has_mcolor":0},
                {"id":"102","title":"c2","cover":"","idx":2,"pages":20}
            ],"total":2}""",
        ).list
        assertTrue(chapters[0].has_mtr)
        assertFalse(chapters[0].has_mcolor)
        assertFalse(chapters[1].has_mtr)
        assertFalse(chapters[1].has_mcolor)
    }
}
