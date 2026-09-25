package com.nekotoon.app.ui.theme

import com.nekotoon.app.data.prefs.DEFAULT_GLASS_TRANSLUCENCY
import com.nekotoon.app.data.prefs.GlassHighlight
import com.nekotoon.app.data.prefs.parseGlassHighlight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 玻璃配置里的两条**默认档必须稳住**的地方：通透度的恒等点、方向性高光的回落档。
 *
 * ## 为什么需要它
 *
 * 通透度是**后加**的一维，而它的默认档必须让玻璃的观感**逐像素不变** —— 也就是
 * `containerAlphaScale == 1`、`contentBrightness == 0`、`contentContrast == 1`。
 * 这三个数一旦被谁顺手调一下，默认档就会悄悄变样，而真机上很难分辨是这一维变了
 * 还是别的改动。AVBox 也有一支锁同一点的单测。
 *
 * 方向性高光同理：默认那档是「只给有源层」，读不回来时也必须落回它 ——
 * 落到别的档会让 30 处小件的边悄悄换一种画法。
 *
 * 纯 JVM 可跑：[GlassConfig] 只是几个 `Float` / `Boolean` / 枚举上的算术，不碰 `android.*`。
 */
class GlassConfigTest {

    private fun config(translucency: Float) = GlassConfig(
        enabled = true,
        blurDp = 20f,
        distortionDp = 30f,
        translucency = translucency,
        highlight = GlassHighlight.LARGE_ONLY,
        dispersion = false,
    )

    @Test
    fun `默认档是恒等点`() {
        val cfg = config(DEFAULT_GLASS_TRANSLUCENCY)
        assertEquals(1f, cfg.containerAlphaScale, 1e-6f)
        assertEquals(0f, cfg.contentBrightness, 1e-6f)
        assertEquals(1f, cfg.contentContrast, 1e-6f)
    }

    @Test
    fun `关着的那一档也带着恒等点`() {
        assertEquals(1f, GlassConfig.Disabled.containerAlphaScale, 1e-6f)
        assertEquals(0f, GlassConfig.Disabled.contentBrightness, 1e-6f)
        assertEquals(1f, GlassConfig.Disabled.contentContrast, 1e-6f)
    }

    @Test
    fun `体色缩放的两端是两倍浓与全透明`() {
        assertEquals(2f, config(0f).containerAlphaScale, 1e-6f)
        assertEquals(0f, config(1f).containerAlphaScale, 1e-6f)
    }

    @Test
    fun `越透体色越淡、采样内容越压暗且对比越高`() {
        val dense = config(0f)
        val clear = config(1f)
        assertTrue(dense.containerAlphaScale > clear.containerAlphaScale)
        assertTrue(clear.contentBrightness < dense.contentBrightness)
        assertTrue(clear.contentContrast > dense.contentContrast)
    }

    @Test
    fun `方向性高光读不回来时落仅大面`() {
        assertTrue(GlassConfig.Disabled.highlight == GlassHighlight.LARGE_ONLY)
        assertEquals(GlassHighlight.LARGE_ONLY, parseGlassHighlight(null))
        assertEquals(GlassHighlight.LARGE_ONLY, parseGlassHighlight("不存在的档"))
        assertEquals(GlassHighlight.SYMMETRIC, parseGlassHighlight(GlassHighlight.SYMMETRIC.name))
    }
}
