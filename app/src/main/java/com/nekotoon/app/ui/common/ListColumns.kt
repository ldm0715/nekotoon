package com.nekotoon.app.ui.common

import androidx.compose.ui.unit.Dp
import com.nekotoon.app.ui.theme.Sizes

/**
 * 列表视图分几列 —— 按**可用宽度**算，与导航分档无关。
 *
 * 目标是让每列都退回「手机单列」那个宽度（[Sizes.ListRowMinWidth]）：窄了单列、宽了两列。
 *
 * ⚠️ **不要用 `LocalWindowWidth` 决定它。** 平板竖持走的是手机端导航（底部胶囊），
 * 但它的列表仍然该排两列 —— 列数与导航是两件事，绑一起会互相牵连。
 *
 * 调用方用 `BoxWithConstraints` 取到 `maxWidth` 再调进来（`LazyColumn` 自己不给宽度）。
 */
internal fun listColumns(availableWidth: Dp): Int =
    (availableWidth / Sizes.ListRowMinWidth).toInt().coerceAtLeast(1)
