package com.nekotoon.app.ui.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import com.materialkolor.PaletteStyle
import com.nekotoon.app.data.prefs.ThemeColorSpec
import com.nekotoon.app.data.prefs.ThemeSource
import com.nekotoon.app.data.prefs.UiStyle

/**
 * 应用主题。
 *
 * 配色由 [source] 决定来源（系统取色 / 自选种子色），见 `Palette.kt`；
 * 圆角见 [Shape.kt]，间距见 [Spacing]，尺寸见 [Sizes]，排版见 [Type.kt]。
 *
 * ## 关于系统动态取色（Material You）
 *
 * 本项目**曾经刻意不接**系统动态取色，理由是「配色被壁纸接管、App 辨识度归零，
 * 且 Android 12 以下没有、等于两套观感」。现在改成**由用户选**（主题页的
 * 「自定义主题」开关），原来那两条顾虑分别这样处理：
 *
 * - **辨识度**：默认仍是 [ThemeSource.CUSTOM] + [DefaultSeedArgb]，即改造前的蓝。
 *   要壁纸取色得用户自己去关那个开关。
 * - **版本差异**：Android 12 以下选了 [ThemeSource.SYSTEM] 也不会退化成 M3 紫基线，
 *   而是回落 [DefaultSeedArgb] —— 低版本机器上看到的是本项目的蓝，不是一套陌生配色。
 *
 * ⚠️ 无论哪种来源，中性族都要过 `remapNeutrals`（见 `Palette.kt`）。系统给的 scheme
 * **不能原样用**：M3 浅色下 `surface` 与 `surfaceBright` 同为 tone 98，设置卡片会与
 * 页面底同色而整个消失。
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
    /** 界面风格。默认 Editorial Glass（简洁档）。 */
    uiStyle: UiStyle = UiStyle.CLEAN,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val windowWidth = rememberWindowWidth()
    val baseColorScheme = remember(source, seedArgb, style, colorSpec, darkTheme, context) {
        appColorScheme(context, source, seedArgb, style, darkTheme, colorSpec)
    }
    val colorScheme = remember(baseColorScheme, uiStyle, darkTheme) {
        baseColorScheme.forUiStyle(uiStyle, darkTheme)
    }

    // 「简洁」档的按压反馈。高光颜色随配色走，所以包一层 `rememberUpdatedState`
    // —— 绘制期读状态，换配色时只失效绘制、不重组整棵树（同 `Glass.kt` 的做法）。
    val pressHighlight = rememberUpdatedState(colorScheme.onSurface)
    val pressIndication = remember { PressIndication(pressHighlight) }
    val materialIndication = LocalIndication.current

    // 简洁档把按钮字重加一档（Medium → SemiBold）。取自 Neri 的 `CleanTypography`，
    // 只动 `labelLarge` —— 按钮 / 标签胶囊都读它，Material 档不变。
    val typography = remember(bundledFont, uiStyle) {
        val base = if (bundledFont) AppTypography else SystemTypography
        if (uiStyle.isClean) base.copy(labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold)) else base
    }

    // 深浅色切换的圆形展开。快照与覆盖层都挂在根节点上，主题页只发请求 —— 见 ThemeReveal.kt。
    val themeReveal = ThemeRevealState.remember()

    MaterialTheme(
        colorScheme = colorScheme,
        shapes = appM3Shapes(uiStyle),
        typography = typography,
    ) {
        // 语义状态色（测速快慢）。M3 的 ColorScheme 没有这类槽位，只能自己挂一个
        // CompositionLocal —— 见 SpeedColors 的说明。
        CompositionLocalProvider(
            LocalSpeedColors provides if (darkTheme) DarkSpeedColors else LightSpeedColors,
            LocalAiColors provides if (darkTheme) DarkAiColors else LightAiColors,
            // 液态玻璃的配置。同样没有 M3 槽位可挂，走 CompositionLocal —— 见 Glass.kt。
            // 另下发一份绘制期快照：玻璃的参数是在绘制里读的，见 `LocalGlassState` 的说明。
            LocalGlass provides glass,
            LocalGlassState provides rememberUpdatedState(glass),
            // 窗口宽度档。全 App 唯一的分档来源，见 WindowSize.kt。
            LocalWindowWidth provides windowWidth,
            // 界面风格。页面只读它来决定形状 / 按压反馈的参数，不写第二套布局。
            LocalUiStyle provides uiStyle,
            LocalAppShapes provides appShapeSet(uiStyle),
            // 裸 `clickable` 的按压反馈。M3 组件内部显式调 `ripple()`，够不着它们，
            // 那些走 `Buttons.kt` / `FilterChipButton` 里的 `pressScale`。
            LocalIndication provides if (uiStyle.isClean) pressIndication else materialIndication,
            // 深浅色切换的请求入口（主题页「主题模式」）。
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
