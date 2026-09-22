package com.nekotoon.app.ui.common

import androidx.compose.runtime.compositionLocalOf

/**
 * 当前这一页是不是**前台那个 tab**（且没有二级页压着）。
 *
 * tab 层的四页**全部常驻组合**（`beyondViewportPageCount` 给满），一旦访问过就再也不会
 * 销毁 —— 于是页面级的 `BackHandler` 会一直挂在返回调度器上，只是 `enabled` 随状态翻转。
 * 这个值回答的就是「现在轮到谁」。
 *
 * ⚠️ **不判断它会直接产生新 bug**：书架的 `selecting` 挂在 `remember(tabPager.index)` 上，
 * 那是**页内**子 tab，切外层 tab（点底栏）不会重置它。于是「在书架进多选 → 切到下载页 →
 * 按返回」退出的是书架那个**看不见的**多选态，下载页毫无反应。这不是假设。
 *
 * ⚠️ 用 `compositionLocalOf` 而不是 `static`：后者一变会让整个 provider 子树重组，
 * 而这里的读写方分处 tab 层与页面内部。
 */
val LocalActiveTab = compositionLocalOf { false }
