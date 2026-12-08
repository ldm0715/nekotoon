package com.nekotoon.app.data.net

import com.nekotoon.app.data.api.dto.CnDirectStatusData
import com.nekotoon.app.data.api.dto.McolorQuotaData
import com.nekotoon.app.data.api.dto.MtrQuotaData
import com.nekotoon.app.ui.settings.AiQuotaUiState
import com.nekotoon.app.ui.settings.hasTranslationPass
import com.nekotoon.app.ui.settings.packageStatusText
import com.nekotoon.app.ui.settings.packageSubtitle
import com.nekotoon.app.ui.settings.translationPassStatusText
import com.nekotoon.app.ui.settings.translationPassSubtitle
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CnDirectUrlTest {

    private val host = "https://cn-node.example.com/"
    private val vt = "v1.1789624800.42.0123456789abcdef0123456789abcdef01234567"
    private val allOn = CnDirectPrefs()

    @Test
    fun `按图床子域分场景改写直连 URL`() {
        assertEquals(
            "https://cn-node.example.com/t4/data/t/3854/14/cover.webp?vt=$vt",
            rewriteDirectImageUrl("https://t4.qy0.ru/data/t/3854/14/cover.webp", host, vt, allOn, offline = false),
        )
        assertEquals(
            "https://cn-node.example.com/webp/data/3849/90/001.webp.w1280.webp?verify=abc&vt=$vt",
            rewriteDirectImageUrl(
                "https://webp.qy0.ru/data/3849/90/001.webp.w1280.webp?verify=abc",
                host,
                vt,
                allOn,
                offline = false,
            ),
        )
        assertEquals(
            "https://cn-node.example.com/img5/data/3849/90/001.webp?verify=abc&vt=$vt",
            rewriteDirectImageUrl(
                "https://img5.wnimg2.cfd/data/3849/90/001.webp?verify=abc",
                host,
                vt,
                allOn,
                offline = false,
            ),
        )
    }

    @Test
    fun `离线下载路径带 dl 前缀并受 dl 开关控制`() {
        val raw = "https://img2.qy0.ru/data/3849/90/001.webp?verify=abc"
        assertEquals(
            "https://cn-node.example.com/dl/img2/data/3849/90/001.webp?verify=abc&vt=$vt",
            rewriteDirectImageUrl(raw, host, vt, allOn, offline = true),
        )
        assertNull(
            rewriteDirectImageUrl(raw, host, vt, allOn.copy(dl = false), offline = true),
        )
    }

    @Test
    fun `总开关或对应子场景关闭时返回 null`() {
        val thumb = "https://t1.qy0.ru/data/t/1/2/a.jpg"
        val webp = "https://webp.qy0.ru/data/1/2/a.webp?verify=1"
        val orig = "https://img1.qy0.ru/data/1/2/a.webp?verify=1"

        assertNull(rewriteDirectImageUrl(orig, host, vt, allOn.copy(enabled = false), offline = false))
        assertNull(rewriteDirectImageUrl(thumb, host, vt, allOn.copy(thumb = false), offline = false))
        assertNull(rewriteDirectImageUrl(webp, host, vt, allOn.copy(webp = false), offline = false))
        assertNull(rewriteDirectImageUrl(orig, host, vt, allOn.copy(orig = false), offline = false))
    }

    @Test
    fun `非图床地址与非法 host 不改写`() {
        assertNull(rewriteDirectImageUrl("https://api.wnfun2.buzz/avatar/1.png", host, vt, allOn, offline = false))
        assertNull(rewriteDirectImageUrl("https://img1.qy0.ru/data/1/2.webp", "not-a-url", vt, allOn, offline = false))
        assertNull(rewriteDirectImageUrl("https://img1.qy0.ru/data/1/2.webp", host, "", allOn, offline = false))
    }

    @Test
    fun `geo 探测 URL 拼装与响应解析`() {
        val json = Json { ignoreUnknownKeys = true }
        assertEquals("https://cn-node.example.com/geo?_t=12345", cnDirectGeoUrl(host, 12345L))
        assertEquals("", cnDirectGeoUrl("bad", 12345L))
        assertTrue(parseCnDirectGeo(json, """{"cn":1}"""))
        assertFalse(parseCnDirectGeo(json, """{"cn":0}"""))
        assertFalse(parseCnDirectGeo(json, "invalid"))
    }

    @Test
    fun `isDirectImageUrl 识别 host 与 vt 签名`() {
        assertTrue(isDirectImageUrl("https://cn-node.example.com/img1/data/a.webp", host))
        assertTrue(isDirectImageUrl("https://other.example/img1/data/a.webp?vt=$vt"))
        assertFalse(isDirectImageUrl("https://img1.qy0.ru/data/a.webp?verify=abc", host))
    }

    @Test
    fun `剩余流量进度比例边界`() {
        assertNull(CnDirectState(hasPkg = false, quotaBytes = 100L, remainBytes = 50L).remainingProgress())
        assertNull(CnDirectState(hasPkg = true, quotaBytes = 0L, remainBytes = 0L).remainingProgress())
        assertEquals(0.75f, CnDirectState(hasPkg = true, quotaBytes = 200L, remainBytes = 150L).remainingProgress()!!, 0.0001f)
        assertEquals(1f, CnDirectState(hasPkg = true, quotaBytes = 200L, remainBytes = 300L).remainingProgress()!!, 0.0001f)
        assertEquals(0f, CnDirectState(hasPkg = true, quotaBytes = 200L, remainBytes = -10L).remainingProgress()!!, 0.0001f)
    }

    @Test
    fun `未开通 VIP 时 PHP 弱类型 JSON 正常解析不抛异常`() {
        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
        val raw = """
            {
              "on": 1,
              "logged_in": 1,
              "region_ok": 0,
              "has_pkg": 0,
              "claimed": 0,
              "expired": 0,
              "expire_at": 0,
              "expire_date": false,
              "tier": "0",
              "tier_key": null,
              "quota_bytes": "0",
              "used_bytes": 0,
              "remain_bytes": 0,
              "exhausted": 0,
              "host": null,
              "probe_host": false,
              "vt": null,
              "vt_exp": ""
            }
        """.trimIndent()

        val data = json.decodeFromString<CnDirectStatusData>(raw)
        assertTrue(data.on)
        assertEquals(true, data.logged_in)
        assertEquals(false, data.has_pkg)
        assertFalse(data.claimed)
        assertEquals("", data.expire_date)
        assertEquals("", data.host)
        assertEquals("", data.probe_host)
        assertEquals("", data.vt)
        assertEquals(0L, data.quota_bytes)
        assertEquals(0L, data.vt_exp)
    }

    @Test
    fun `增值服务购买状态按 AI 翻译月卡与直连加速月包分别展示`() {
        val unloadedAi = AiQuotaUiState()
        assertFalse(unloadedAi.hasTranslationPass)
        assertEquals("—", unloadedAi.translationPassStatusText())

        val noPassAi = AiQuotaUiState(loaded = true)
        assertFalse(noPassAi.hasTranslationPass)
        assertEquals("未购买", noPassAi.translationPassStatusText())
        assertNull(noPassAi.translationPassSubtitle())

        val withPassAi = AiQuotaUiState(
            loaded = true,
            mtr = MtrQuotaData(vip = 1),
            color = McolorQuotaData(vip_active = 1, vip_days = 12),
        )
        assertTrue(withPassAi.hasTranslationPass)
        assertEquals("已购买", withPassAi.translationPassStatusText())
        assertEquals("剩 12 天", withPassAi.translationPassSubtitle())

        assertEquals("未购买", CnDirectState(loaded = true).packageStatusText())
        assertEquals("已过期", CnDirectState(loaded = true, expired = true).packageStatusText())
        val activePkg = CnDirectState(loaded = true, hasPkg = true, expireDate = "2027-01-08")
        assertEquals("已购买", activePkg.packageStatusText())
        assertEquals("至 2027-01-08", activePkg.packageSubtitle())
    }

    @Test
    fun `未开通或已过期账号跨启动跳过自动直连请求`() {
        val on = CnDirectPrefs(enabled = true)
        val off = CnDirectPrefs(enabled = false)
        val activeSnap = CnDirectSnapshot(
            uid = 10L,
            serviceOn = true,
            hasPkg = true,
            expired = false,
            expireAt = 2000L,
            quotaBytes = 1000L,
            remainBytes = 500L,
        )

        // 首次未查过或换账号 → 自动查一次
        assertTrue(shouldAutoSyncCnDirect(null, currentUid = 10L, prefs = on, nowSec = 1000L))
        assertTrue(shouldAutoSyncCnDirect(activeSnap, currentUid = 20L, prefs = on, nowSec = 1000L))

        // 有效月包且总开关开着 → 自动拉新鲜 vt
        assertTrue(shouldAutoSyncCnDirect(activeSnap, currentUid = 10L, prefs = on, nowSec = 1000L))

        // 未开通 / 已过期 / 已超到期时刻 / 流量耗尽 / 开关关闭 → 0 自动请求
        assertFalse(shouldAutoSyncCnDirect(activeSnap.copy(hasPkg = false), currentUid = 10L, prefs = on, nowSec = 1000L))
        assertFalse(shouldAutoSyncCnDirect(activeSnap.copy(expired = true), currentUid = 10L, prefs = on, nowSec = 1000L))
        assertFalse(shouldAutoSyncCnDirect(activeSnap, currentUid = 10L, prefs = on, nowSec = 2000L))
        assertFalse(shouldAutoSyncCnDirect(activeSnap.copy(exhausted = true), currentUid = 10L, prefs = on, nowSec = 1000L))
        assertFalse(shouldAutoSyncCnDirect(activeSnap.copy(remainBytes = 0L), currentUid = 10L, prefs = on, nowSec = 1000L))
        assertFalse(shouldAutoSyncCnDirect(activeSnap, currentUid = 10L, prefs = off, nowSec = 1000L))
    }
}
