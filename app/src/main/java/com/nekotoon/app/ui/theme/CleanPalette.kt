package com.nekotoon.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * 中性族色板：固定灰白/深炭中性色，仅轻微向强调色 primary 偏移（浅色 0.8%、深色 1.2%），
 * 保证页面底与卡片不泛底色，强调色只落在可交互元素上。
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
    background = Color(0xFFF4F5F7),
    surfaceDim = Color(0xFFE6E9EE),
    containerLowest = Color(0xFFFFFFFF),
    containerLow = Color(0xFFFFFFFF),
    container = Color(0xFFF9FAFB),
    containerHigh = Color(0xFFECEEF2),
    containerHighest = Color(0xFFE3E6EC),
    onSurface = Color(0xFF181A1F),
    onSurfaceVariant = Color(0xFF646A75),
    outline = Color(0xFF8A909C),
    outlineVariant = Color(0xFFE1E4EA),
    inverseSurface = Color(0xFF252830),
    inverseOnSurface = Color(0xFFF4F5F7),
)

private val CleanDarkNeutrals = CleanNeutrals(
    background = Color(0xFF101114),
    surfaceDim = Color(0xFF0B0C0E),
    containerLowest = Color(0xFF0A0B0D),
    containerLow = Color(0xFF181A1F),
    container = Color(0xFF1C1E24),
    containerHigh = Color(0xFF252830),
    containerHighest = Color(0xFF2E323C),
    onSurface = Color(0xFFF2F4F8),
    onSurfaceVariant = Color(0xFF9AA0AD),
    outline = Color(0xFF818794),
    outlineVariant = Color(0xFF2B2E38),
    inverseSurface = Color(0xFFE8EBF0),
    inverseOnSurface = Color(0xFF1A1C21),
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
internal fun ColorScheme.applyCleanNeutrals(dark: Boolean): ColorScheme {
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
        surfaceBright = if (dark) neutral(Color(0xFF1E2128)) else card,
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
