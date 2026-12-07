package com.nekotoon.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.nekotoon.app.data.prefs.UiStyle

/**
 * 「简洁」档的中性族：**固定灰，不再取种子色的色相**。
 *
 * 这是简洁档和 Material 档最根本的差别。Material 档的中性族走 `remapNeutrals`，
 * 色相跟着种子色走、只把彩度压到 6；选一张暖色卡，整屏页面底 / 卡片 / 胶囊都会泛出
 * 米黄。简洁档改成 NeriPlayer `CleanTheme.kt` 里那套固定灰，只在 1%（深色 1.6%）
 * 的程度上向 primary 偏一点 —— 背景永远是中性灰白，强调色只留给可交互元素。
 *
 * 数值逐条取自 NeriPlayer 的 `CleanLightNeutrals` / `CleanDarkNeutrals`（GPL-3，本项目同协议）。
 */
private data class CleanNeutrals(
    val background: Color,
    val surfaceDim: Color,
    val containerLowest: Color,
    val containerLow: Color,
    val container: Color,
    val containerHigh: Color,
    val containerHighest: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val outline: Color,
    val outlineVariant: Color,
    val inverseSurface: Color,
    val inverseOnSurface: Color,
)

private val CleanLightNeutrals = CleanNeutrals(
    background = Color(0xFFF6F5F2),
    surfaceDim = Color(0xFFE7E4DE),
    containerLowest = Color(0xFFFFFFFF),
    containerLow = Color(0xFFFFFFFF),
    container = Color(0xFFFAF9F6),
    containerHigh = Color(0xFFEFECE6),
    containerHighest = Color(0xFFE6E2DA),
    onSurface = Color(0xFF1A1918),
    onSurfaceVariant = Color(0xFF6B6862),
    outline = Color(0xFF8C8880),
    outlineVariant = Color(0xFFE5E2DC),
    inverseSurface = Color(0xFF282725),
    inverseOnSurface = Color(0xFFF4F3EF),
)

private val CleanDarkNeutrals = CleanNeutrals(
    background = Color(0xFF101012),
    surfaceDim = Color(0xFF0B0B0D),
    containerLowest = Color(0xFF0A0A0C),
    containerLow = Color(0xFF17171B),
    container = Color(0xFF1B1B1F),
    containerHigh = Color(0xFF242429),
    containerHighest = Color(0xFF2E2E35),
    onSurface = Color(0xFFF2F1EE),
    onSurfaceVariant = Color(0xFF9E9B95),
    outline = Color(0xFF84817B),
    outlineVariant = Color(0xFF2C2C32),
    inverseSurface = Color(0xFFE8E6E1),
    inverseOnSurface = Color(0xFF1B1B1E),
)

private const val CleanTintLight = 0.008f
private const val CleanTintDark = 0.012f

/**
 * 换掉中性族。**只动中性槽位**：`primary` / `secondary` / `tertiary` 这些强调色
 * 仍来自种子色，所以按钮、选中前景、TonalButton 还是跟着预设色走。
 *
 * ⚠️ `surfaceBright`（= `cardContainer`）取 `containerLow`：浮起面与内容卡同档，
 * 层次交给页面底与描边。
 * ⚠️ `surfaceVariant` 仍映射成卡片色 —— 本项目多处依赖「拿它当底等于隐形」，
 * 不要改成 Neri 的 `containerHighest`。
 */
internal fun ColorScheme.forUiStyle(style: UiStyle, dark: Boolean): ColorScheme {
    if (style != UiStyle.CLEAN) return this
    val n = if (dark) CleanDarkNeutrals else CleanLightNeutrals
    val amount = if (dark) CleanTintDark else CleanTintLight
    fun neutral(color: Color) = lerp(color, primary, amount)
    val card = neutral(n.containerLow)
    return copy(
        background = neutral(n.background),
        onBackground = n.onSurface,
        surface = neutral(n.background),
        onSurface = n.onSurface,
        surfaceVariant = card,
        onSurfaceVariant = n.onSurfaceVariant,
        // 设置行那圈 40dp 图标底读 `primaryContainer`。它不是「选中」，简洁档里
        // 不该被色卡染色 —— 收回抬升面的中性档，图标色用 onSurfaceVariant。
        primaryContainer = neutral(n.containerHigh),
        onPrimaryContainer = n.onSurfaceVariant,
        // 玻璃的染层读的就是 `surfaceTint`。Material 档它是强调色（玻璃带一点色相），
        // 简洁档必须置空 —— 否则搜索框、图标键、标签、顶栏按钮这些玻璃面全被色卡
        // 点缀成暖色，正是「部分简洁、部分 Material」的来源。
        surfaceTint = Color.Transparent,
        surfaceBright = if (dark) neutral(Color(0xFF1A1A1E)) else card,
        surfaceDim = neutral(n.surfaceDim),
        surfaceContainerLowest = neutral(n.containerLowest),
        surfaceContainerLow = card,
        surfaceContainer = neutral(n.container),
        surfaceContainerHigh = neutral(n.containerHigh),
        surfaceContainerHighest = neutral(n.containerHighest),
        outline = n.outline,
        outlineVariant = n.outlineVariant,
        inverseSurface = n.inverseSurface,
        inverseOnSurface = n.inverseOnSurface,
    )
}
