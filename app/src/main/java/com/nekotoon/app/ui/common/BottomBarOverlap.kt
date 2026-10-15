package com.nekotoon.app.ui.common

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.dp
import com.nekotoon.app.ui.theme.Sizes

/**
 * 底栏胶囊**压在页面内容之上**的高度。
 * 由 `AppNavHost` 下发 —— tab 层是 `Sizes.NavBarOverlap`（76dp），别处是 0（二级页没有底栏）。
 *
 * ## 为什么要有这个东西
 *
 * 底栏是**浮层**（`Box` 里的 `align(BottomCenter)`，不再占 `Scaffold` 的 `bottomBar` 槽）——
 * 这是液态玻璃的前提：玻璃底下必须真的压着会滚动的内容，否则模糊只能糊到一片纯色。
 * 代价是页面自己要让出这一段：
 *
 * - 滚动容器的底部 `contentPadding` 加它 —— 末尾那一项才滚得到胶囊上方；
 * - 靠底的浮起件（多选操作条、下载页浮起舱）的底距加它 —— 否则会被胶囊压住。
 *
 * ⚠️ **走 CompositionLocal 而不是参数**，是因为 `AlbumGrid` / `AlbumList` 这类组件
 * 两级页面共用：在书架里要躲底栏，在搜索结果里不用。让它们各自判断身处哪一层，
 * 比让每一处调用点传一个 `Dp` 更难写错。
 *
 * ⚠️ 默认值是 **0**：漏提供时的表现是「内容钻到胶囊底下」，一眼能看出来；
 * 而给个非零默认值换来的是「凭空多一块留白」，看不出来也查不出来。
 */
val LocalBottomBarOverlap = compositionLocalOf { 0.dp }

/**
 * 宽屏下**左侧导航栏**占掉、页面内容要让开的那一段宽度。
 * 由 `AppNavHost` 下发 —— 宽屏是 [Sizes.NavRailWidth] + 两侧边距，窄屏是 0。
 *
 * ## 谁在用
 *
 * - `AppNavHost` 自己：`Scaffold` 与 `NavHost` 各加一条 `padding(start = …)`，
 *   于是 tab 层与二级页的内容区**对齐到同一块**；
 * - `SettingsRowShell`：算整页形变（设置行 → 二级页）的落点矩形。
 *
 * ⚠️ 与 [LocalBottomBarOverlap] 的区别：那个是**浮层压在内容上的高度**（要让出的是可滚动
 * 内容的底部留白），这个是**布局占位**（栏真的占掉了那段宽度，内容区整体右移）。
 * 两者数值上没有关系，别合并。
 *
 * ⚠️ 默认值是 **0**：漏提供时的表现是「内容按整屏居中」，宽屏下与导航栏对不齐。
 */
val LocalContentStartInset = compositionLocalOf { 0.dp }
