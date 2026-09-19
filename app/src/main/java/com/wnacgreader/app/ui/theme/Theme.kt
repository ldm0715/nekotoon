package com.wnacgreader.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier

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
    ) {
        // 语义状态色（测速快慢）。M3 的 ColorScheme 没有这类槽位，只能自己挂一个
        // CompositionLocal —— 见 SpeedColors 的说明。
        CompositionLocalProvider(
            LocalSpeedColors provides if (darkTheme) DarkSpeedColors else LightSpeedColors,
        ) {
            // ⚠️ 这层 `Surface` **不是装饰**，两个都不能省：
            //
            // - **底色**：`Surface` 会把 `background` 铺满，冷启动 / 旋转那一帧不至于透出窗口色。
            // - **`LocalContentColor`** ← 真正的原因。`MaterialTheme` 只提供 `colorScheme`，
            //   **不提供** `LocalContentColor`，后者的默认值是写死的 `Color.Black`。
            //   提供它的只有 `Surface`（`Scaffold` 内部也是靠一层 `Surface`）。
            //
            //   而 `AppNavHost` 里二级页那一层是 `Scaffold` 的**兄弟节点**（压在它上面），
            //   **不坐在 Scaffold 的 `Surface` 里**（分层理由见 `AppNavHost` 里那段注释）。
            //   于是二级页——搜索 / 详情 / 设置子页 / 阅读器——全部拿不到 contentColor，
            //   凡是没显式写颜色的 `Text` / `Icon`（M3 的 `Text`、`IconButton` 都会回落到它）
            //   都渲染成**纯黑**：亮色下碰巧正常，暗色下黑底黑字直接看不见。
            //   搜索页的联想词就是这么"消失"的。
            //
            //   ⚠️ 必须包住**全部 content**，不能只包二级页 —— 阅读器自己铺纯黑
            //   （`ReaderScreen`），它的浮层回落到纯黑同样看不见。
            //   `pageChrome()` 负责的是二级页的**底色**，这里补的是它的另一半。
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.onBackground,
                content = content,
            )
        }
    }
}
