package com.nekotoon.app.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.hct.Hct
import com.materialkolor.palettes.TonalPalette
import com.nekotoon.app.data.prefs.DEFAULT_THEME_SEED_ARGB
import com.nekotoon.app.data.prefs.ThemeColorSpec
import com.nekotoon.app.data.prefs.ThemeSource
import com.nekotoon.app.data.prefs.UiStyle
import java.util.concurrent.ConcurrentHashMap

/**
 * 默认种子色。取自改造前的固定强调色 `#528AD2`，保证「没动过设置」的观感不变。
 *
 * ⚠️ 同时是 `ThemeSource.SYSTEM` 在 Android 12 以下的回落值。
 *
 * 真值定义在 [DEFAULT_THEME_SEED_ARGB]（持久化层要用同一个默认值，不能两处各写一份）。
 */
val DefaultSeedArgb: Int = DEFAULT_THEME_SEED_ARGB

/** 默认生成风格。M3 的默认风格，最克制。 */
val DefaultPaletteStyle: PaletteStyle = PaletteStyle.TonalSpot

/**
 * 预设种子色。取自 AVBox `ThemeConfig.kt` 的 `PresetSeeds`，但**首项换成本项目的
 * [DefaultSeedArgb]**：AVBox 的默认蓝是 `#1B6EF3`（更艳），换掉它才能让「没动过设置的
 * 用户」在新主题页上看到自己当前用的就是选中的那一张色卡。
 *
 * ⚠️ 这些只是**快捷入口**，不再是「全部可选项」—— 用户可用取色器选任意颜色，
 * 所以这里不需要覆盖色相环。
 */
val PresetSeeds: List<Pair<String, Int>> = listOf(
    "蓝" to DefaultSeedArgb,
    "红" to 0xFFD02020.toInt(),
    "橙" to 0xFFE07A00.toInt(),
    "黄" to 0xFF9E9D24.toInt(),
    "绿" to 0xFF208040.toInt(),
    "青" to 0xFF008080.toInt(),
    "紫" to 0xFF6750A4.toInt(),
    "粉" to 0xFFB04080.toInt(),
)

/** 配色风格。取自 AVBox `ThemeConfig.kt` 的 `PaletteStyles`，九种一个不少。 */
val PaletteStyles: List<Pair<PaletteStyle, String>> = listOf(
    PaletteStyle.TonalSpot to "柔和",
    PaletteStyle.Vibrant to "鲜艳",
    PaletteStyle.Expressive to "表现力",
    PaletteStyle.Neutral to "中性",
    PaletteStyle.Monochrome to "单色",
    PaletteStyle.Fidelity to "保真",
    PaletteStyle.Content to "内容",
    PaletteStyle.Rainbow to "彩虹",
    PaletteStyle.FruitSalad to "水果沙拉",
)

/**
 * 风格名 → [PaletteStyle]。未知名字一律回落 [DefaultPaletteStyle]，不抛异常 ——
 * 持久化层存的是 `PaletteStyle.name`，增删风格与读旧值都要能扛住。
 */
fun paletteStyleOf(name: String?): PaletteStyle =
    PaletteStyles.firstOrNull { it.first.name == name }?.first ?: DefaultPaletteStyle

/**
 * 中性族的彩度。**极小**，只够让底色带上一点强调色的色相，不足以变成"彩色背景"。
 *
 * 取 6 是试出来的平衡点：0 就是纯灰（色板之间只剩强调色不同），12 以上底色就
 * 明显有色、看起来像没调好的主题。M3 生成的中性族默认彩度在 4–16 之间，
 * 6 落在低端。
 */
private const val NEUTRAL_CHROMA = 6.0

/**
 * 中性族的**固定明度档**。
 *
 * ⚠️ 这几个数字是这套设计的地基，不是随手取的（Lightness 用 M3 的 0–100 tone）：
 *
 * | 档位 | 浅色 | 深色 | 理由 |
 * |---|---|---|---|
 * | 页面底 | 95 | 6 | 浅色下要够灰才托得住白卡片；深色下**刻意不是纯黑**（0）—— 见 `Colors.kt` 里 OLED 拖影那条 |
 * | 卡片 | 100 | 12 | 浅色是纯白；深色比页面底亮 6 档才浮得起来 |
 * | 抬升面 | 97 | 17 | 夹在两者之间（底栏 indicator 等） |
 * | 设置卡 | 100 | 24 | 见 [TONE_BRIGHT_DARK] |
 *
 * ## 为什么不直接用 M3 生成的 `surface` / `surfaceContainerLow`
 *
 * 生成值浅色下是 tone 98 和 96 —— **只差 2 档**，肉眼几乎看不出边界。本项目整套
 * 层次全靠明度差分建立（零阴影，见 `Colors.kt`「核心手法」第 1 条），差 2 档
 * 等于没有层次。所以明度由这里**定死**，只有色相跟着种子色走。
 *
 * 定死明度的另一个好处：窗口底色（`windowBackground`）与 Compose 画的底色之间
 * 只差一个色相，冷启动那一两帧的过渡肉眼看不出来。
 */
private const val TONE_PAGE = 95
private const val TONE_CARD = 100
private const val TONE_RAISED = 97
private const val TONE_PAGE_DARK = 6
private const val TONE_CARD_DARK = 12
private const val TONE_RAISED_DARK = 17

/**
 * **设置卡片**（`surfaceBright` / [cardContainer]）在深色下的明度档。
 *
 * ⚠️ 这是「设置页背景对不上 TVBox」那条反馈的**正解**，别改回去：
 *
 * AVBox 的设置卡取 `surfaceBright`，M3 深色下该槽位是 **tone 24**；而本项目原先
 * 让设置卡走 `surfaceContainerLow`（[TONE_CARD_DARK]，tone 12）—— tone 12 恰好是
 * AVBox **页面底**（`surfaceContainer`）的值。于是整页看起来是"AVBox 的底色铺满全屏、
 * 卡片浮不起来"，正是用户看到的差异。这里采用 AVBox 的实际取值 24。
 *
 * 浅色下**不**另设档位，沿用 [TONE_CARD]（100，纯白）：AVBox 浅色的 `surfaceBright`
 * 是 tone 98，与纯白相差 2 档、肉眼无从分辨，而 100 能保住 95→100 这段已验证的
 * 对比度余量（98 对 95 只剩 ΔL\* 3，贴着 `PaletteContrastTest` 的下限）。
 */
private const val TONE_BRIGHT_DARK = 24

/**
 * 生成结果的缓存。
 *
 * 同一个 (种子, 风格, 明暗) 只会被算一次。需要缓存有两个理由：
 * 1. `MainActivity` 要拿它算窗口底色，`NekoToonTheme` 要拿它建主题 ——
 *    两处 `remember` 各自算一次是浪费；
 * 2. 主题设置页要给**每一张预设色卡**渲染预览，一屏就是 8 次生成。
 *
 * 用 `ConcurrentHashMap` 是因为生成可能发生在组合线程以外的调用点。
 */
private data class SchemeKey(
    val seedArgb: Int,
    val style: PaletteStyle,
    val dark: Boolean,
    val spec: ThemeColorSpec,
)

private val schemeCache = ConcurrentHashMap<SchemeKey, ColorScheme>()

private val rawSchemeCache = ConcurrentHashMap<SchemeKey, ColorScheme>()

private fun ThemeColorSpec.toKolorSpec(): ColorSpec.SpecVersion = when (this) {
    ThemeColorSpec.SPEC_2021 -> ColorSpec.SpecVersion.SPEC_2021
    ThemeColorSpec.SPEC_2025 -> ColorSpec.SpecVersion.SPEC_2025
}

/**
 * 从种子色派生整套配色。纯函数 + 缓存，可在任意线程调用。
 */
internal fun appColorSchemeFor(
    seedArgb: Int,
    style: PaletteStyle,
    dark: Boolean,
    colorSpec: ThemeColorSpec = ThemeColorSpec.SPEC_2025,
): ColorScheme = schemeCache.getOrPut(SchemeKey(seedArgb, style, dark, colorSpec)) {
    remapNeutrals(
        base = rawColorSchemeFor(seedArgb, style, dark, colorSpec),
        dark = dark,
        hue = Hct.fromInt(seedArgb).hue,
    )
}

/** 未经 [remapNeutrals] 处理的原始 M3 配色。 */
internal fun rawColorSchemeFor(
    seedArgb: Int,
    style: PaletteStyle,
    dark: Boolean,
    colorSpec: ThemeColorSpec = ThemeColorSpec.SPEC_2025,
): ColorScheme = rawSchemeCache.getOrPut(SchemeKey(seedArgb, style, dark, colorSpec)) {
    dynamicColorScheme(
        seedColor = Color(seedArgb),
        isDark = dark,
        style = style,
        specVersion = colorSpec.toKolorSpec(),
    )
}

internal fun systemColorSchemeFor(base: ColorScheme, dark: Boolean): ColorScheme =
    remapNeutrals(base = base, dark = dark, hue = Hct.fromInt(base.primary.toArgb()).hue)

internal fun appColorScheme(
    context: Context,
    source: ThemeSource,
    seedArgb: Int,
    style: PaletteStyle,
    dark: Boolean,
    colorSpec: ThemeColorSpec = ThemeColorSpec.SPEC_2025,
): ColorScheme = when {
    source == ThemeSource.CUSTOM -> appColorSchemeFor(seedArgb, style, dark, colorSpec)

    // 系统取色只有 Android 12（API 31）起才有
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> systemColorSchemeFor(
        base = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context),
        dark = dark,
    )

    // 低版本回落本项目的默认蓝，不用 M3 紫基线
    else -> appColorSchemeFor(DefaultSeedArgb, DefaultPaletteStyle, dark, colorSpec)
}

@Composable
internal fun rememberAppColorScheme(
    seedArgb: Int,
    style: PaletteStyle,
    dark: Boolean,
    colorSpec: ThemeColorSpec = ThemeColorSpec.SPEC_2025,
): ColorScheme = remember(seedArgb, style, dark, colorSpec) {
    appColorSchemeFor(seedArgb, style, dark, colorSpec)
}

/**
 * 把重算好的中性族装回色板，并覆盖 `surfaceVariant` 与 `surfaceBright`。
 *
 * ## `surfaceVariant` 的覆盖必须保留
 *
 * M3 的 `surfaceVariant` 是**容器**角色，`Card` 默认取它。不覆盖的话卡片会染上
 * primary 的色调、整片泛色。
 *
 * ## `surfaceBright` = 设置卡片
 *
 * 取自 AVBox 的 `cardContainer`（见 `Colors.kt` 的扩展）。深色档位的由来见
 * [TONE_BRIGHT_DARK]。
 *
 * ## 三组 `surfaceContainer*` 都指向同一个值是有意的
 *
 * 浅色下 `Lowest` / `Low` / `Container` 全指向卡片色、`High` / `Highest` 全指向
 * 抬升面，目的是让 M3 组件（`Card` / `ModalBottomSheet` 等）取到本项目的两层结构，
 * 而不是 M3 自己那套 5 层几乎无差别的阶梯。
 *
 * @param hue 中性族的色相。自定义配色取种子色的色相，系统取色取 `primary` 的色相。
 */
private fun remapNeutrals(base: ColorScheme, dark: Boolean, hue: Double): ColorScheme {
    val neutral = TonalPalette.fromHueAndChroma(hue = hue, chroma = NEUTRAL_CHROMA)
    val page = Color(neutral.tone(if (dark) TONE_PAGE_DARK else TONE_PAGE))
    val card = Color(neutral.tone(if (dark) TONE_CARD_DARK else TONE_CARD))
    val raised = Color(neutral.tone(if (dark) TONE_RAISED_DARK else TONE_RAISED))
    val bright = Color(neutral.tone(if (dark) TONE_BRIGHT_DARK else TONE_CARD))

    return base.copy(
        background = page,
        surface = page,

        surfaceVariant = card,
        surfaceBright = bright,

        surfaceContainerLowest = page,
        surfaceContainerLow = card,
        surfaceContainer = card,
        surfaceContainerHigh = raised,
        surfaceContainerHighest = raised,
    )
}

/** 窗口底色用。`ColorDrawable` 只吃 ARGB int。 */
internal fun windowBackgroundArgb(
    context: Context,
    source: ThemeSource,
    seedArgb: Int,
    style: PaletteStyle,
    dark: Boolean,
    uiStyle: UiStyle,
    colorSpec: ThemeColorSpec = ThemeColorSpec.SPEC_2025,
): Int = appColorScheme(context, source, seedArgb, style, dark, colorSpec)
    .forUiStyle(uiStyle, dark)
    .background
    .toArgb()
