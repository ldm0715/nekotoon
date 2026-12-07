package com.nekotoon.app.ui.theme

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

    /** 20dp：区块与区块之间。 */
    val xl = 20.dp

    /** 20dp：设置页分组之间的间距。 */
    val xxl = 20.dp

    /** 28dp：大标题下方与重要分区呼吸留白。 */
    val section = 28.dp

    /** 2dp：同一分组内相邻卡片之间的间隙，用于替代分割线。 */
    val hairline = 2.dp

    /** 0.5dp：整组设置卡片内部行间发丝分割线。 */
    val divider = 0.5.dp
}
