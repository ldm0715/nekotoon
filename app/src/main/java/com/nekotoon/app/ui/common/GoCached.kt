package com.nekotoon.app.ui.common

import androidx.compose.runtime.compositionLocalOf

/**
 * 「去看已缓存的」：切到书架 tab，并**落到「已缓存」那一列**。
 *
 * 由下载页顶部那条读数右边的入口触发（`DownloadsSummaryBar`）。
 *
 * ⚠️ 它做的是**两件**事，缺一不可 —— 外层切 tab 只是其中一半，另一半是把书架的**内层**
 * 列也切过去。两半合在一个 lambda 里由 `AppNavHost` 提供（那里同时握着 `pagerState` 和
 * `ShelfViewModel`），所以调用方只需 `LocalGoCached.current()`。
 *
 * ⚠️ 二级页里（如从「设置 → 存储 → 去下载页管理」压上来的那个下载页）还必须**先 pop 掉
 * 二级页** —— 那时光切 tab 是没用的，二级页还压在 tab 层上面。忘了这一条的症状是
 * 「按钮点了没反应」。同 [LocalGoHome]。
 *
 * ⚠️ 默认值是空 lambda —— 没接的层点了没反应，不是崩溃。**新增用它的页面时要确认
 * 自己那一层有没有 provider**。
 */
val LocalGoCached = compositionLocalOf { {} }
