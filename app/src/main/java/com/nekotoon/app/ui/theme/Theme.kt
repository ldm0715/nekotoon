package com.nekotoon.app.ui.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import com.materialkolor.PaletteStyle
import com.nekotoon.app.data.prefs.ThemeColorSpec
import com.nekotoon.app.data.prefs.ThemeSource

/** 当前是否开启沉浸式视图（首页顶部精选轮播 + 详情页全幅头图）。 */
val LocalImmersiveView = compositionLocalOf { false }

/** 当前主题是否处于深色模式，供动态氛围色混合读取。 */
val LocalDarkTheme = compositionLocalOf { false }

/**
 * 应用主题（Editorial Glass 单一风格）。
 *
 * 配色由 [source] 决定来源（系统取色 / 自选种子色），中性族统一替换为固定中性色，见 `Palette.kt`；
 * 圆角见 `Shape.kt`，间距见 [Spacing]，尺寸见 [Sizes]，排版见 `Type.kt`。
 */
@Composable
fun NekoToonTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    source: ThemeSource = ThemeSource.SYSTEM,
    seedArgb: Int = DefaultSeedArgb,
    style: PaletteStyle = DefaultPaletteStyle,
    colorSpec: ThemeColorSpec = ThemeColorSpec.SPEC_2025,
    glass: GlassConfig = GlassConfig.Default,
    /** 用打包进来的字体。关掉即跟随系统字体 —— 两套的差别只在字体族，见 [Type.kt]。 */
    bundledFont: Boolean = true,
    /** 沉浸式视图（首页精选轮播 + 详情页全幅头图）。 */
    immersiveView: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val windowWidth = rememberWindowWidth()
    val colorScheme = remember(source, seedArgb, style, colorSpec, darkTheme, context) {
        appColorScheme(context, source, seedArgb, style, darkTheme, colorSpec)
    }

    // 按压反馈。高光颜色随配色走，包一层 `rememberUpdatedState` 在绘制期读状态，
    // 换配色时只失效绘制、不重组整棵树。
    val pressHighlight = rememberUpdatedState(colorScheme.onSurface)
    val pressIndication = remember { PressIndication(pressHighlight) }

    // 按钮与标签胶囊字重取 SemiBold。
    val typography = remember(bundledFont) {
        val base = if (bundledFont) AppTypography else SystemTypography
        base.copy(labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold))
    }

    // 深浅色切换的圆形展开。快照与覆盖层都挂在根节点上，主题页只发请求 —— 见 ThemeReveal.kt。
    val themeReveal = ThemeRevealState.remember()

    MaterialTheme(
        colorScheme = colorScheme,
        shapes = AppM3Shapes,
        typography = typography,
    ) {
        CompositionLocalProvider(
            LocalSpeedColors provides if (darkTheme) DarkSpeedColors else LightSpeedColors,
            LocalAiColors provides if (darkTheme) DarkAiColors else LightAiColors,
            LocalGlass provides glass,
            LocalGlassState provides rememberUpdatedState(glass),
            LocalWindowWidth provides windowWidth,
            LocalDarkTheme provides darkTheme,
            LocalImmersiveView provides immersiveView,
            // 裸 `clickable` 的按压反馈；M3 组件内部显式调 `ripple()` 的走 `pressScale`。
            LocalIndication provides pressIndication,
            LocalThemeReveal provides themeReveal,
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
            // ⚠️ 必须包住**全部 content**，不能只包二级页 —— 阅读器自己铺纯黑
            //   （`ReaderScreen`），它的浮层回落到纯黑同样看不见。
            //   `pageChrome()` 负责的是二级页的**底色**，这里补的是它的另一半。
            //
            // ⚠️ 换配色时这层会跟着重组，**不要**给它加 `key(...)` 之类的优化 ——
            //   它在链路上是 contentColor 的唯一来源，重建代价远小于搞错的风险。
            Box(Modifier.fillMaxSize()) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                    contentColor = MaterialTheme.colorScheme.onBackground,
                    content = content,
                )
                // 深浅切换的快照覆盖层，画在全部内容之上。没有切换时它不产生任何节点。
                ThemeRevealHost(themeReveal, darkTheme)
            }
        }
    }
}
