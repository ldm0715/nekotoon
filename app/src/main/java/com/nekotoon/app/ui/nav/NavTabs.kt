package com.nekotoon.app.ui.nav

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * 导航的一项，同时是 `HorizontalPager` 的一页。
 *
 * [key] **不再是路由**（tab 早就不在 NavHost 里了），只剩两个用途：
 * 给 pager 当 `key`（决定 `SaveableStateHolder` 按什么恢复滚动位置），
 * 以及日志 / 调试时认人。改它等于清掉那一页保存的状态。
 *
 * [icon] / [iconSelected] 成对：未选中用描边、选中用填充 —— 这是 Material 的标准做法，
 * 比「换个颜色」更能一眼看出选了哪个，而且四个图标风格统一
 * （之前「书架」用的是 `Icons.Filled.List`，一个纯列表图形，和 Home / Settings 不是一套）。
 *
 * ⚠️ **单独开一个文件，是因为两个导航形态共用它**：窄屏的底部胶囊（`AppNav.kt` 的
 * `TabBar`）与宽屏的左侧导航栏（`NavRail.kt`）。定义在任一实现里都会让另一边反向依赖它。
 */
internal data class Tab(
    val key: String,
    val label: String,
    val icon: ImageVector,
    val iconSelected: ImageVector,
)

// 图标来自 material-icons-extended。core 只有 49 个图标，
// 没有 CollectionsBookmark 这类书架语义的图形，见 libs.versions.toml 的说明。
/** 四个 tab，顺序即 `HorizontalPager` 的页序。 */
internal val TABS = listOf(
    Tab("home", "首页", Icons.Outlined.Home, Icons.Filled.Home),
    Tab("shelf", "书架", Icons.Outlined.CollectionsBookmark, Icons.Filled.CollectionsBookmark),
    Tab("downloads", "下载", Icons.Outlined.Download, Icons.Filled.Download),
    Tab("settings", "设置", Icons.Outlined.Settings, Icons.Filled.Settings),
)
