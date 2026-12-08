package com.nekotoon.app.data.repo

import com.nekotoon.app.data.api.ApiException
import com.nekotoon.app.data.api.dto.AiCenterSummaryData
import com.nekotoon.app.data.api.dto.AiCrowdContribData
import com.nekotoon.app.data.api.dto.AiCrowdData
import com.nekotoon.app.data.api.dto.AiHallData
import com.nekotoon.app.data.api.dto.AiMyTasksData
import com.nekotoon.app.data.api.dto.McolorResultData
import com.nekotoon.app.data.prefs.MtrConfig
import com.nekotoon.app.data.prefs.MtrFont
import com.nekotoon.app.data.prefs.MtrLang
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiPathsTest {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    @Test
    fun `aiPageKey normalizes host query lq suffix and data prefix`() {
        assertEquals(
            "data/3854/14/0001.webp",
            aiPageKey("https://img5.qy0.ru/data/3854/14/0001.webp?verify=1789603200-abc"),
        )
        assertEquals(
            "data/3854/14/0001.webp",
            aiPageKey("//webp.wnacg.download/data/3854/14/0001.webp.w1280.webp?verify=123#top"),
        )
        assertEquals(
            "data/3849/90/001.jpg",
            aiPageKey("/data/3849/90/001.jpg"),
        )
        assertEquals(
            "custom/path/002.png",
            aiPageKey("/custom/path/002.png?v=2"),
        )
        assertEquals("", aiPageKey("   "))
    }

    @Test
    fun `resolveAiColorUrl handles protocol relative root relative and absolute urls`() {
        assertEquals(
            "https://cdn.example.com/c/1.webp",
            resolveAiColorUrl("https://api.example.com", "//cdn.example.com/c/1.webp"),
        )
        assertEquals(
            "https://api.example.com/mcolor/1.webp",
            resolveAiColorUrl("https://api.example.com/", "/mcolor/1.webp"),
        )
        assertEquals(
            "https://other.cdn.net/a.webp?v=1",
            resolveAiColorUrl("https://api.example.com", "https://other.cdn.net/a.webp?v=1"),
        )
        assertEquals("", resolveAiColorUrl("https://api.example.com", ""))
    }

    @Test
    fun `mcolorRequestFields omits blank style`() {
        val noStyle = mcolorRequestFields(aid = 100L, pool = 0, contrib = 0, style = "")
        assertEquals(mapOf("aid" to "100", "pool" to "0", "contrib" to "0"), noStyle)
        assertFalse("style" in noStyle)

        val withStyle = mcolorRequestFields(aid = 100L, pool = 1, contrib = 5, style = "lighting")
        assertEquals("lighting", withStyle["style"])
        assertEquals("1", withStyle["pool"])
        assertEquals("5", withStyle["contrib"])
    }

    @Test
    fun `parseMtrResultJson accepts raw top level payload and enveloped payload`() {
        val raw = """{"ver":2,"pages":[{"path":"/data/1/001.webp","w":800,"h":1200,"boxes":[]}]}"""
        val res = parseMtrResultJson(raw, json)
        assertEquals(2, res.ver)
        assertEquals(1, res.pages.size)
        assertEquals("/data/1/001.webp", res.pages[0].path)

        val wrapped = """{"code":0,"ver":3,"pages":[{"path":"data/1/002.webp","w":600,"h":900,"boxes":[]}]}"""
        val res2 = parseMtrResultJson(wrapped, json)
        assertEquals(3, res2.ver)
        assertEquals(1, res2.pages.size)
    }

    @Test(expected = ApiException::class)
    fun `parseMtrResultJson throws on non zero code`() {
        parseMtrResultJson("""{"code":401,"msg":"未登入"}""", json)
    }

    @Test
    fun `McolorResultData deserializes object and PHP empty array`() {
        val obj = json.decodeFromString<McolorResultData>(
            """{"pages":{"data/1/001.webp":{"url":"https://c.test/1.webp"}},"done_pages":1,"ver":2}""",
        )
        assertEquals("https://c.test/1.webp", obj.pages["data/1/001.webp"]?.url)
        assertEquals(2, obj.ver)

        val emptyArr = json.decodeFromString<McolorResultData>("""{"pages":[],"done_pages":0}""")
        assertTrue(emptyArr.pages.isEmpty())
    }

    @Test
    fun `MtrConfig fontKey and clamp follow official mapping`() {
        assertEquals("", MtrConfig(font = MtrFont.SYS).fontKey())
        assertEquals("round", MtrConfig(font = MtrFont.ROUND).fontKey())
        assertEquals("serif-sc", MtrConfig(font = MtrFont.SERIF, lang = MtrLang.SC).fontKey())
        assertEquals("serif-tc", MtrConfig(font = MtrFont.SERIF, lang = MtrLang.TW).fontKey())

        assertEquals(MtrConfig.MIN_SCALE, MtrConfig(scale = 0.1f).clamped().scale, 0.0001f)
        assertEquals(MtrConfig.MAX_SCALE, MtrConfig(scale = 3.0f).clamped().scale, 0.0001f)
    }

    @Test
    fun `isRetryableAiError distinguishes network errors from business messages`() {
        assertTrue(isRetryableAiError(null))
        assertTrue(isRetryableAiError("timeout while reading"))
        assertTrue(isRetryableAiError("HTTP 502"))
        assertFalse(isRetryableAiError("这本暂不提供 AI 翻译"))
        assertFalse(isRetryableAiError("未登入"))
    }

    @Test
    fun `resolveAiCoverUrl handles relative protocol relative and absolute urls`() {
        assertEquals(
            "https://t4.wnacg.download/data/t/1.jpg",
            resolveAiCoverUrl("https://api.test", "//t4.wnacg.download/data/t/1.jpg"),
        )
        assertEquals(
            "https://api.test/data/t/1.jpg",
            resolveAiCoverUrl("https://api.test/", "/data/t/1.jpg"),
        )
        assertEquals(
            "https://api.test/data/t/2.jpg",
            resolveAiCoverUrl("https://api.test", "data/t/2.jpg"),
        )
        assertEquals(
            "https://cdn.test/3.jpg",
            resolveAiCoverUrl("https://api.test", "https://cdn.test/3.jpg"),
        )
        assertEquals("", resolveAiCoverUrl("https://api.test", "  "))
    }

    @Test
    fun `crowdPresets crowdDefaultPages and validateCrowdContrib follow official rules`() {
        val presets = crowdPresets(leftNeed = 10, availQuota = 7)
        assertEquals(3, presets.quarter)
        assertEquals(5, presets.half)
        assertEquals(7, presets.maxCan)
        assertEquals(7, crowdDefaultPages(leftNeed = 10, availQuota = 7))
        assertEquals(10, crowdDefaultPages(leftNeed = 10, availQuota = 50))

        assertNotNull(validateCrowdContrib(pages = 0, leftNeed = 10, availQuota = 7))
        assertNotNull(validateCrowdContrib(pages = 1, leftNeed = 10, availQuota = 0))
        assertNotNull(validateCrowdContrib(pages = 11, leftNeed = 10, availQuota = 20))
        assertNotNull(validateCrowdContrib(pages = 8, leftNeed = 10, availQuota = 7))
        assertNull(validateCrowdContrib(pages = 7, leftNeed = 10, availQuota = 7))
    }

    @Test
    fun `AI center DTOs tolerate PHP empty arrays and flexible primitives`() {
        val summary = json.decodeFromString<AiCenterSummaryData>(
            """{"mtr_summary":[],"color_summary":{"running":"2","queued":5,"done_today":"10","pool_cnt":3,"done_total":99}}""",
        )
        assertNull(summary.mtr_summary)
        assertEquals(2, summary.color_summary?.running)
        assertEquals(99, summary.color_summary?.done_total)

        val myTasks = json.decodeFromString<AiMyTasksData>(
            """{"rows":[{"aid":"123","name":"t","pages":"20","prio":"1"}],"counts":[],"page":"1","pages":"2"}""",
        )
        assertNull(myTasks.counts)
        assertEquals(123L, myTasks.rows[0].aid)
        assertEquals(1, myTasks.rows[0].prio)

        val hall = json.decodeFromString<AiHallData>(
            """{"summary":[],"rows":[{"aid":"456","status":"1","watching":"1","has_mtr":1,"has_mcolor":0}]}""",
        )
        assertNull(hall.summary)
        assertTrue(hall.rows[0].watching)
        assertTrue(hall.rows[0].has_mtr)
        assertFalse(hall.rows[0].has_mcolor)

        val crowd = json.decodeFromString<AiCrowdData>(
            """{"rows":[{"aid":"789","left_need":"15","got":"5","need":"20","pct":"25","mine":"0"}],"quota":[]}""",
        )
        assertNull(crowd.quota)
        assertEquals(15, crowd.rows[0].left_need)

        val contrib = json.decodeFromString<AiCrowdContribData>("""{"status":[]}""")
        assertNull(contrib.status)
    }

    @Test
    fun `parseAiProgress extracts fraction and compact text from real samples`() {
        val gpu = parseAiProgress("GPU上色中（58/68）")
        assertNotNull(gpu)
        assertEquals(58f / 68f, gpu!!.fraction, 0.0001f)
        assertEquals("58/68 页", gpu.compactText)

        val skip = parseAiProgress("第 15 / 34 頁（跳過2）")
        assertNotNull(skip)
        assertEquals(15f / 34f, skip!!.fraction, 0.0001f)
        assertEquals("15/34 页", skip.compactText)

        val ocr = parseAiProgress("辨識 535/710")
        assertNotNull(ocr)
        assertEquals(535f / 710f, ocr!!.fraction, 0.0001f)
        assertEquals("辨識 535/710", ocr.compactText)

        assertNull(parseAiProgress("等待调度"))
        assertNull(parseAiProgress("5/0"))
        assertNull(parseAiProgress(""))
    }
}
