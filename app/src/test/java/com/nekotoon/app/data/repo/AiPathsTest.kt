package com.nekotoon.app.data.repo

import com.nekotoon.app.data.api.ApiException
import com.nekotoon.app.data.api.dto.McolorResultData
import com.nekotoon.app.data.prefs.MtrConfig
import com.nekotoon.app.data.prefs.MtrFont
import com.nekotoon.app.data.prefs.MtrLang
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
