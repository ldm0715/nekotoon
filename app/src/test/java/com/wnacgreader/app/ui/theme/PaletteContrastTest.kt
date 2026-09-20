package com.wnacgreader.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import com.wnacgreader.app.data.prefs.DEFAULT_THEME_SEED_ARGB
import com.wnacgreader.app.data.prefs.DEFAULT_THEME_STYLE
import com.wnacgreader.app.data.prefs.resolveThemeSeed
import com.wnacgreader.app.data.prefs.resolveThemeStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * 预设配色的**对比度与可分辨性**测试。
 *
 * ## 为什么需要它
 *
 * 用户现在可以用取色器选**任意**种子色，我们没法为每一种都打包票；但
 * [PresetSeeds] 是我们自己挑的、摆在主题页最显眼位置的那八张色卡 ——
 * 它们必须保证「点下去不会得到一个看不清的界面」。
 *
 * 真机验收只能看到「当前选中的那一套」，而这里一次性验完全部 8 套 × 明暗两套。
 * 纯 JVM 可跑（Compose 的 `Color` 与 materialKolor 都不碰 `android.*`），
 * 所以它进得了 CI，不需要 Robolectric。
 *
 * ⚠️ 覆盖不到 [com.wnacgreader.app.data.prefs.ThemeSource.SYSTEM]（系统动态取色）：
 * 那套色板由壁纸决定，JVM 上取不到，且它是 Google 保证对比度的那一条路径。
 *
 * ## 判据取的是 WCAG 2.1
 *
 * - **4.5:1** —— 正文级对比度。正文、列表项标题、卡片标题都按这一档要求。
 * - **3:1** —— 大字号（≥18.66px 粗体或 ≥24px）与图形/边界的最低要求。
 *
 * ⚠️ 阈值故意**贴着**标准而不是留一大截余量：留太多会把「本来就合规但接近阈值」
 * 的配色误判为失败，那我们就会为了过测试去改一套观感其实没问题的配色。
 */
class PaletteContrastTest {

    /** (名字, 浅色方案) —— 名字只用于失败信息。 */
    private val lightSchemes: List<Pair<String, ColorScheme>> =
        PresetSeeds.map { (name, argb) ->
            name to appColorSchemeFor(argb, DefaultPaletteStyle, dark = false)
        }

    private val darkSchemes: List<Pair<String, ColorScheme>> =
        PresetSeeds.map { (name, argb) ->
            name to appColorSchemeFor(argb, DefaultPaletteStyle, dark = true)
        }

    // ---------- 基本前提 ----------

    @Test
    fun `预设色卡非空且种子色唯一`() {
        assertTrue("预设色卡不能为空", PresetSeeds.isNotEmpty())
        val seeds = PresetSeeds.map { it.second }
        assertEquals("种子色必须唯一 —— 撞了就会有两张色卡同时显示选中", seeds.size, seeds.distinct().size)
        assertTrue(
            "默认种子色必须在预设里，否则「没动过设置」的用户看不到自己当前用的是哪张",
            DEFAULT_THEME_SEED_ARGB in seeds,
        )
    }

    @Test
    fun `未知风格名回落默认而不是抛异常`() {
        // 风格列表以后会增删，旧版本存下的名字读不出来是正常情况，不能因此崩启动
        assertEquals(DefaultPaletteStyle, paletteStyleOf("这个风格不存在"))
        assertEquals(DefaultPaletteStyle, paletteStyleOf(null))
        assertEquals(DefaultPaletteStyle, paletteStyleOf(""))
    }

    // ---------- 旧色板 id 的迁移 ----------

    @Test
    fun `存量色板 id 迁移到对应的种子色`() {
        // ⚠️ 改造前有 7 套固定色板，存量设备上存的是这些 id。迁移断了的话，
        // 老用户没动过设置、颜色却变了。
        assertEquals(0xFF3F8F86.toInt(), resolveThemeSeed(stored = null, legacyPaletteId = "teal"))
        assertEquals(0xFF5A6068.toInt(), resolveThemeSeed(stored = null, legacyPaletteId = "graphite"))
        // 「中性」必须连风格一起迁，否则它派生出的 primary 与默认蓝几乎一致
        assertEquals("Neutral", resolveThemeStyle(stored = null, legacyPaletteId = "graphite"))
        assertEquals("TonalSpot", resolveThemeStyle(stored = null, legacyPaletteId = "teal"))
    }

    @Test
    fun `新键优先于旧色板 id`() {
        val custom = 0xFF123456.toInt()
        assertEquals(custom, resolveThemeSeed(stored = custom, legacyPaletteId = "teal"))
        assertEquals("Vibrant", resolveThemeStyle(stored = "Vibrant", legacyPaletteId = "graphite"))
    }

    @Test
    fun `两个键都没有时回落默认`() {
        assertEquals(DEFAULT_THEME_SEED_ARGB, resolveThemeSeed(stored = null, legacyPaletteId = null))
        assertEquals(DEFAULT_THEME_STYLE, resolveThemeStyle(stored = null, legacyPaletteId = null))
        // 未知的旧 id 同样回落，不抛异常
        assertEquals(DEFAULT_THEME_SEED_ARGB, resolveThemeSeed(stored = null, legacyPaletteId = "不存在"))
    }

    // ---------- 正文对比度：4.5:1 ----------

    @Test
    fun `浅色正文压在页面底上有 4 dot 5 比 1`() {
        lightSchemes.forEach { (name, scheme) ->
            assertContrast(4.5, scheme.onBackground, scheme.background, "$name 浅色 onBackground/background")
        }
    }

    @Test
    fun `深色正文压在页面底上有 4 dot 5 比 1`() {
        darkSchemes.forEach { (name, scheme) ->
            assertContrast(4.5, scheme.onBackground, scheme.background, "$name 深色 onBackground/background")
        }
    }

    @Test
    fun `卡片上的正文有 4 dot 5 比 1`() {
        // 卡片取的是 surfaceContainerLow（见 Palette.kt 的 remapNeutrals），
        // 也是全 App 用得最多的底色 —— 列表项、下载行都在它上面。
        (lightSchemes + darkSchemes).forEach { (name, scheme) ->
            assertContrast(
                4.5,
                scheme.onSurface,
                scheme.surfaceContainerLow,
                "$name onSurface/卡片",
            )
        }
    }

    @Test
    fun `设置卡上的正文有 4 dot 5 比 1`() {
        // 设置页的卡片走 surfaceBright（= cardContainer，对齐 AVBox），
        // 与上面的 surfaceContainerLow 是**两个不同的底色**，都要验。
        (lightSchemes + darkSchemes).forEach { (name, scheme) ->
            assertContrast(4.5, scheme.onSurface, scheme.surfaceBright, "$name onSurface/设置卡")
            assertContrast(
                4.5,
                scheme.onSurfaceVariant,
                scheme.surfaceBright,
                "$name onSurfaceVariant/设置卡",
            )
        }
    }

    @Test
    fun `次要文字有 4 dot 5 比 1`() {
        // onSurfaceVariant 是全项目用得最多的次要文字色（元信息、摘要、说明）。
        // 它比正文浅一档，但**仍然是正文尺寸**，所以要按 4.5:1 要求而不是 3:1。
        (lightSchemes + darkSchemes).forEach { (name, scheme) ->
            assertContrast(
                4.5,
                scheme.onSurfaceVariant,
                scheme.surfaceContainerLow,
                "$name onSurfaceVariant/卡片",
            )
        }
    }

    // ---------- 强调色的可用性 ----------

    @Test
    fun `强调色可读`() {
        // primary 用在按钮底、底栏选中图标、胶囊文字上。两处都要读得出来：
        // 压在卡片上（图标/文字），以及它上面压 onPrimary（实心按钮）。
        (lightSchemes + darkSchemes).forEach { (name, scheme) ->
            assertContrast(3.0, scheme.primary, scheme.surfaceContainerLow, "$name primary/卡片")
            assertContrast(3.0, scheme.primary, scheme.surfaceBright, "$name primary/设置卡")
            assertContrast(4.5, scheme.onPrimary, scheme.primary, "$name onPrimary/primary")
        }
    }

    // ---------- 层次：页面底与卡片必须分得开 ----------

    @Test
    fun `页面底与卡片有可辨识的明度差`() {
        // ⚠️ 这是整套设计的地基：全项目**零阴影**，层次完全靠这一条明度差建立。
        // 差太小就是「卡片浮不起来」—— 那正是改造前 M3 生成值（tone 98 vs 96）
        // 的问题，也是 Palette.kt 里定死 95/100 与 6/12 的原因。
        //
        // 判据用 **CIE L\* 的差（ΔL\*）**，不用「相对亮度的绝对差」：
        // 亮度的 gamma 曲线在暗端极陡，tone 6 → 12 是**亮度翻倍**的可见差异，
        // 绝对差却只有 0.0077 —— 拿绝对值当判据会对深色主题不公平
        // （这条测试第一版就是这么误报的）。
        //
        // 阈值 3：ΔL\* = 1 约等于大色块的恰可察觉差，3 是明确可见。
        (lightSchemes + darkSchemes).forEach { (name, scheme) ->
            assertLayered(name, "卡片", scheme.background, scheme.surfaceContainerLow)
        }
    }

    @Test
    fun `页面底与设置卡有可辨识的明度差`() {
        // ⚠️ 这条就是「设置页背景对不上 TVBox」那次反馈要守住的东西：
        // 设置卡走 surfaceBright，深色下必须明显比页面底亮（AVBox 是 tone 12 → 24）。
        // 它塌回页面底色，就又变成「整页一块深色、卡片看不出来」。
        (lightSchemes + darkSchemes).forEach { (name, scheme) ->
            assertLayered(name, "设置卡", scheme.background, scheme.surfaceBright)
        }
    }

    // ---------- 色板之间必须真的不一样 ----------

    @Test
    fun `每张预设色卡的强调色互不相同`() {
        // 「多套配色」这个功能本身的意义就在于此 —— 两张色卡的 primary 一样的话，
        // 用户切过去什么都不会变，会以为功能坏了。
        val primaries = lightSchemes.map { it.first to it.second.primary }
        primaries.forEachIndexed { i, (nameA, colorA) ->
            for (j in i + 1 until primaries.size) {
                val (nameB, colorB) = primaries[j]
                assertTrue(
                    "「$nameA」与「$nameB」的强调色相同，切换色卡不会有任何变化" +
                        "（${hex(colorA)} vs ${hex(colorB)}）",
                    colorDistance(colorA, colorB) > 24f,
                )
            }
        }
    }

    @Test
    fun `同一种子色的明暗两版互不相同`() {
        PresetSeeds.forEach { (name, argb) ->
            val light = appColorSchemeFor(argb, DefaultPaletteStyle, dark = false)
            val dark = appColorSchemeFor(argb, DefaultPaletteStyle, dark = true)
            assertTrue(
                "「$name」的浅色底与深色底几乎一样，深浅切换会失效",
                relativeLuminance(light.background) > relativeLuminance(dark.background) + 0.3,
            )
        }
    }

    @Test
    fun `深色底不是纯黑`() {
        // Colors.kt 里那条既有结论：OLED 上纯黑大面积拖动有拖影，
        // 而且纯黑会让卡片显得是「浮在黑上」而不是「分组的底」。
        darkSchemes.forEach { (name, scheme) ->
            val l = relativeLuminance(scheme.background)
            assertTrue("「$name」的深色页面底接近纯黑（亮度 ${"%.4f".format(l)}）", l > 0.002)
        }
    }

    // ---------- 工具 ----------

    private fun assertLayered(name: String, what: String, page: Color, card: Color) {
        val delta = abs(lightness(page) - lightness(card))
        assertTrue(
            "「$name」的页面底与$what ΔL* 只有 ${"%.1f".format(delta)}，" +
                "$what 会浮不起来（页面底 ${hex(page)} / $what ${hex(card)}）",
            delta >= 3.0,
        )
    }

    private fun assertContrast(minimum: Double, foreground: Color, background: Color, what: String) {
        val ratio = contrastRatio(foreground, background)
        assertTrue(
            "$what 的对比度只有 ${"%.2f".format(ratio)}:1，要求至少 $minimum:1",
            ratio >= minimum,
        )
    }

    /** WCAG 2.1 相对亮度。**不接受** `Color.luminance()` —— 它带 gamma 校正口径，与 WCAG 不同。 */
    private fun relativeLuminance(color: Color): Double {
        fun channel(v: Float): Double {
            val c = v.toDouble()
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
    }

    private fun contrastRatio(a: Color, b: Color): Double {
        val la = relativeLuminance(a)
        val lb = relativeLuminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    /**
     * CIE L\*（感知明度，0–100）。
     *
     * 用它而不是直接用 `relativeLuminance` 的绝对值：后者在暗端是极其非线性的，
     * 同样是「亮度翻倍」，浅色端差 0.12、深色端只差 0.008 —— 拿它当阈值
     * 会对深色主题提出荒谬的苛刻要求。
     */
    private fun lightness(color: Color): Double {
        val y = relativeLuminance(color)
        return if (y > 0.008856) 116.0 * y.pow(1.0 / 3.0) - 16.0 else 903.3 * y
    }

    /** 失败信息里带上真实色值 —— 只看「对比度 0.0077」是查不出原因的。 */
    private fun hex(color: Color): String = "#%02X%02X%02X".format(
        (color.red * 255f).toInt().coerceIn(0, 255),
        (color.green * 255f).toInt().coerceIn(0, 255),
        (color.blue * 255f).toInt().coerceIn(0, 255),
    )

    /** 简单的 RGB 距离（0–441）。只用来判「肉眼能不能看出是两个颜色」，不是感知色差。 */
    private fun colorDistance(a: Color, b: Color): Float {
        val dr = (a.red - b.red) * 255f
        val dg = (a.green - b.green) * 255f
        val db = (a.blue - b.blue) * 255f
        return kotlin.math.sqrt(dr * dr + dg * dg + db * db)
    }
}
