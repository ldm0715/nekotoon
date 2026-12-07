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
import com.nekotoon.app.data.prefs.DEFAULT_THEME_SEED_ARGB
import com.nekotoon.app.data.prefs.ThemeColorSpec
import com.nekotoon.app.data.prefs.ThemeSource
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
 * 生成结果的缓存。
 *
 * 同一个 (种子, 风格, 明暗, 规范) 只算一次。
 */
private data class SchemeKey(
    val seedArgb: Int,
    val style: PaletteStyle,
    val dark: Boolean,
    val spec: ThemeColorSpec,
)

private val schemeCache = ConcurrentHashMap<SchemeKey, ColorScheme>()

private fun ThemeColorSpec.toKolorSpec(): ColorSpec.SpecVersion = when (this) {
    ThemeColorSpec.SPEC_2021 -> ColorSpec.SpecVersion.SPEC_2021
    ThemeColorSpec.SPEC_2025 -> ColorSpec.SpecVersion.SPEC_2025
}

/**
 * 从种子色派生整套配色并替换为固定中性族。纯函数 + 缓存，可在任意线程调用。
 */
internal fun appColorSchemeFor(
    seedArgb: Int,
    style: PaletteStyle,
    dark: Boolean,
    colorSpec: ThemeColorSpec = ThemeColorSpec.SPEC_2025,
): ColorScheme = schemeCache.getOrPut(SchemeKey(seedArgb, style, dark, colorSpec)) {
    dynamicColorScheme(
        seedColor = Color(seedArgb),
        isDark = dark,
        style = style,
        specVersion = colorSpec.toKolorSpec(),
    ).applyCleanNeutrals(dark)
}

internal fun systemColorSchemeFor(base: ColorScheme, dark: Boolean): ColorScheme =
    base.applyCleanNeutrals(dark)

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

/** 窗口底色用。`ColorDrawable` 只吃 ARGB int。 */
internal fun windowBackgroundArgb(
    context: Context,
    source: ThemeSource,
    seedArgb: Int,
    style: PaletteStyle,
    dark: Boolean,
    colorSpec: ThemeColorSpec = ThemeColorSpec.SPEC_2025,
): Int = appColorScheme(context, source, seedArgb, style, dark, colorSpec)
    .background
    .toArgb()
