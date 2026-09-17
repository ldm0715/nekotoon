package com.wnacgreader.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

/**
 * iOS 系统分组卡片风格的主题。配色与形状取值见 [Colors.kt] 的说明与出处。
 *
 * ⚠️ **刻意不支持 Material You 动态取色**。
 * 原设计是一套有明确取向的配色（降饱和蓝 + 中性分组底），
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

    // 页面底色 = iOS systemGroupedBackground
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

/**
 * 大圆角是这套观感的一半。Material3 的用途约定：
 * DropdownMenu / TextField 用 `extraSmall`，Chip 用 `small`，
 * **Card / Snackbar 用 `medium`**，Dialog / BottomSheet 用 `extraLarge`。
 */
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun WnacgReaderTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        shapes = AppShapes,
        content = content,
    )
}
