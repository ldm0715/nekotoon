package com.nekotoon.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration

/**
 * 窗口宽度分档。**只有两档。**
 *
 * 阈值取 M3 window size class 的 expanded 线（840dp）：平板**竖持**约 711dp 落在 [COMPACT]，
 * 于是它走的就是手机那套显示 —— 这不是疏漏，是有意的：竖着拿的平板和一台大手机没区别，
 * 再给它单独一套（三列网格 + 侧栏）只是多一种要维护、又没更好的形态。
 * 10 寸横屏约 1138dp 落在 [EXPANDED]，那才是真正需要宽屏布局的形态。
 *
 * ⚠️ **全 App 唯一的分档来源。** 页面里不许再写 `screenWidthDp > 840` 这类比较 ——
 * 加页面时漏了这件事，那一页就会在宽屏上单独坏掉，而且很难自查。
 */
enum class WindowWidth {
    /** < 840dp：**手机端显示**。2 列网格、底部浮动胶囊、内容不限宽。平板竖持也走这一档。 */
    COMPACT,

    /** ≥ 840dp：平板横屏。4 列网格、左侧导航栏、内容限宽居中。 */
    EXPANDED,
}

/**
 * 宽度 → 档。
 *
 * 抽成纯函数是为了能在 JVM 上钉边界（`WindowSizeTest`）—— 阈值是整套适配的根，
 * 差 1dp 就会让某个尺寸的机器落错档。
 */
fun windowWidthOf(widthDp: Int): WindowWidth =
    if (widthDp < 840) WindowWidth.COMPACT else WindowWidth.EXPANDED

/**
 * 读当前窗口宽度并取档。**全 App 唯一读窗口宽度的地方**，由 `NekoToonTheme` 调用。
 *
 * ⚠️ `NekoToonTheme` **不是 layout 节点**，`BoxWithConstraints` 在那里不可用 ——
 * `LocalConfiguration` 是唯一选择。它随 `Configuration` 变化更新，而 Manifest 的
 * `configChanges` 已含 `screenSize`（旋转不重建 Activity、靠重组），不需要额外处理。
 *
 * ⚠️ 量的是**窗口**宽，不是屏幕宽 —— 分屏 / 自由窗口下这两者不同。
 */
@Composable
fun rememberWindowWidth(): WindowWidth =
    windowWidthOf(LocalConfiguration.current.screenWidthDp)

/**
 * 当前窗口宽度档。由 `NekoToonTheme` 下发（唯一 provider）。
 *
 * ⚠️ 默认 `COMPACT`：漏提供时的表现是「宽屏上退回手机布局」，比「内容被拉变形」安全。
 *
 * ⚠️ 这里量的是**窗口**宽度。左侧导航栏出现后内容区窄了 [Sizes.NavRailWidth]，
 * 由 `AppNavHost` 按内容区实际宽度覆盖一次 —— 别在这里预先扣。
 */
val LocalWindowWidth = compositionLocalOf { WindowWidth.COMPACT }

// ⚠️ **列数不在这里。** 网格与列表的列数按**可用宽度**自适应，与导航分档**解耦** ——
// 平板竖持走的是手机端导航（底部胶囊），但它的网格仍然该多排几列。
// 两者绑在一起的话，改阈值就会连带把列数一起改掉。
