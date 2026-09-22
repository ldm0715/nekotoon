package com.nekotoon.app.ui.common

import androidx.compose.runtime.compositionLocalOf

/**
 * 「切回首页 tab」。空态里那颗「去首页逛逛」用它 —— 在一屏「这里什么都没有」上，
 * 用户唯一的去处就是首页。
 *
 * 由 `AppNavHost` 下发，动作与返回键回首页**是同一件事**（`animateScrollToPage(HOME_PAGE)`），
 * 不新造机制。
 *
 * ⚠️ 二级页里（如从「设置 → 存储 → 去下载页管理」压上来的那个下载页）必须**另给一份**：
 * 那时光切 tab 是没用的，二级页还压在 tab 层上面，得先 pop 掉。忘了这一条的症状是
 * 「按钮点了没反应」。
 *
 * ⚠️ 默认值是空 lambda —— 没接的层点了没反应，不是崩溃。所以**新增用它的页面时要确认
 * 自己那一层有没有 provider**。
 */
val LocalGoHome = compositionLocalOf { {} }
