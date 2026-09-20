package com.wnacgreader.app.ui.theme

import androidx.compose.ui.unit.dp

/**
 * 间距尺度。只使用以下取值，不得在页面内直接书写 dp 字面量。
 *
 * 全部为 4 的倍数。
 */
object Spacing {
    /** 4dp：图标与紧邻文字。 */
    val xs = 4.dp

    /** 8dp：同一组内的元素间距。 */
    val sm = 8.dp

    /** 12dp：卡片内边距（紧凑）/ 网格纵向间距。 */
    val md = 12.dp

    /** 16dp：**页面左右边距** / 卡片内边距（常规）。 */
    val lg = 16.dp

    /** 24dp：区块与区块之间。 */
    val xl = 24.dp

    /**
     * 28dp：设置页分组之间的间距。取自 AVBox。
     *
     * ⚠️ 不得与 [xl] 合并。设置页的分组信号仅由「组间 28dp 与组内 [hairline] 2dp」
     * 构成，两者差值越大，分组边界越明确。
     */
    val xxl = 28.dp

    /** 2dp：同一分组内相邻卡片之间的间隙，用于替代分割线。 */
    val hairline = 2.dp
}
