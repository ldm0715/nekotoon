package com.wnacgreader.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

/**
 * 分组卡片风格的主题。配色见 [Colors.kt]，圆角见 [Shape.kt]，
 * 间距见 [Spacing]，排版见 [Type.kt]。
 *
 * ⚠️ **刻意不支持 Material You 动态取色**。
 * 这是一套有明确取向的配色（单一降饱和蓝 + 中性分组底），
 * 动态取色会把它整个覆盖掉 —— 开了就等于没做这套主题。
 */
private val LightColors = lightColorScheme(
    primary = AccentPrimary,
    onPrimary = AccentOnPrimary,
    primaryContainer = AccentPrimaryContainer,
    onPrimaryContainer = AccentOnPrimaryContainer,
    secondary = AccentSecondary,
    onSecondary = AccentOnSecondary,
    secondaryContainer = AccentSecondaryContainer,
    onSecondaryContainer = AccentOnSecondaryContainer,
    tertiary = AccentTertiary,
    onTertiary = AccentOnTertiary,
    tertiaryContainer = AccentTertiaryContainer,
    onTertiaryContainer = AccentOnTertiaryContainer,

    // 页面底色
    background = GroupedBg,
    onBackground = OnSurfaceLight,
    surface = GroupedBg,
    onSurface = OnSurfaceLight,

    // 关键：把 surfaceVariant 让给卡片色，Card 才不会染上 primary 的色调
    surfaceVariant = GroupedCard,
    onSurfaceVariant = OnSurfaceVariantLight,

    surfaceContainerLowest = GroupedBg,
    surfaceContainerLow = GroupedCard,
    surfaceContainer = GroupedCard,
    surfaceContainerHigh = GroupedCardElevated,
    surfaceContainerHighest = GroupedCardElevated,

    outline = NeutralOutlineLight,
    outlineVariant = NeutralOutlineLight,
)

private val DarkColors = darkColorScheme(
    primary = AccentPrimaryDark,
    onPrimary = AccentOnPrimaryDark,
    primaryContainer = AccentPrimaryContainerDark,
    onPrimaryContainer = AccentOnPrimaryContainerDark,
    secondary = AccentSecondaryDark,
    onSecondary = AccentOnSecondaryDark,
    secondaryContainer = AccentSecondaryContainerDark,
    onSecondaryContainer = AccentOnSecondaryContainerDark,
    // ⚠️ 这四条以前是缺的 —— 缺了就会回落到 M3 默认的**紫色**
    tertiary = AccentTertiaryDark,
    onTertiary = AccentOnTertiaryDark,
    tertiaryContainer = AccentTertiaryContainerDark,
    onTertiaryContainer = AccentOnTertiaryContainerDark,

    background = GroupedBgDark,
    onBackground = OnSurfaceDark,
    surface = GroupedBgDark,
    onSurface = OnSurfaceDark,

    surfaceVariant = GroupedCardDark,
    onSurfaceVariant = OnSurfaceVariantDark,

    surfaceContainerLowest = GroupedBgDark,
    surfaceContainerLow = GroupedCardDark,
    surfaceContainer = GroupedCardDark,
    surfaceContainerHigh = GroupedCardElevatedDark,
    surfaceContainerHighest = GroupedCardElevatedDark,

    outline = NeutralOutlineDark,
    outlineVariant = NeutralOutlineDark,
)

@Composable
fun WnacgReaderTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        shapes = M3Shapes,
        typography = AppTypography,
        content = content,
    )
}
