package com.nekotoon.app.data.repo

import com.nekotoon.app.data.api.dto.SixinDialogData
import com.nekotoon.app.data.api.dto.SixinListData
import com.nekotoon.app.data.api.dto.SixinThreadDto
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InboxRepoTest {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    @Test
    fun `filterSystemThreads keeps only partner_uid 0 threads with valid repid`() {
        val list = listOf(
            SixinThreadDto(repid = 10L, partner = "系统通知", partner_uid = 0L, unread = 2),
            SixinThreadDto(repid = 11L, partner = "普通用户", partner_uid = 12345L, unread = 5),
            SixinThreadDto(repid = 0L, partner = "无效", partner_uid = 0L, unread = 1),
            SixinThreadDto(repid = 12L, partner = "缺uid"),
        )
        val filtered = filterSystemThreads(list)
        assertEquals(1, filtered.size)
        assertEquals(10L, filtered[0].repid)
        assertEquals(2, systemUnreadTotal(list))
    }

    @Test
    fun `extractMentionedAids extracts unique album ids from notification text`() {
        assertEquals(
            listOf(385414L, 193630L),
            extractMentionedAids("您关注的 #385414 已完成 AI 上色，另见 aid=193630 与 #385414"),
        )
        assertEquals(
            listOf(409214L),
            extractMentionedAids("链接：https://wnacg.com/photos-index-aid-409214.html"),
        )
        assertEquals(
            listOf(123456L),
            extractMentionedAids("作品 編號：123456 眾籌已集滿"),
        )
        assertTrue(extractMentionedAids("普通通知，没有作品编号 123").isEmpty())
    }

    @Test
    fun `inbox DTOs deserialize flexible PHP primitives`() {
        val threads = json.decodeFromString<SixinListData>(
            """{"list":[{"repid":"100","partner":"系統通知","partner_uid":"0","last":"已完成","time":"2026-12-08","unread":"3"}]}""",
        )
        assertEquals(1, threads.list.size)
        assertEquals(100L, threads.list[0].repid)
        assertEquals(0L, threads.list[0].partner_uid)
        assertEquals(3, threads.list[0].unread)

        val dialog = json.decodeFromString<SixinDialogData>(
            """{"list":[{"id":"9","mine":"0","content":"AI翻译已完成 #385414","time":"刚刚"},{"id":10,"mine":1,"content":"测试","time":"刚才"}]}""",
        )
        assertEquals(2, dialog.list.size)
        assertFalse(dialog.list[0].mine)
        assertTrue(dialog.list[1].mine)
    }
}
