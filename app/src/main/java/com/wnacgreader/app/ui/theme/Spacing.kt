package com.wnacgreader.app.ui.theme

import androidx.compose.ui.unit.dp

/**
 * 间距尺度。**只用这几个值**，不要在各页面现写 14.dp / 18.dp / 22.dp。
 *
 * 之前全项目有 ~130 处内联 dp 字面量，同一个"页面边距"在不同页面是 10 / 14 / 16dp，
 * 这就是评审说的"间距规则不统一"的来源。
 *
 * 全部是 4 的倍数，方便嵌套时心算。
 *
 * 用普通 `object` 而不是 `CompositionLocal` —— dp 不随主题变化
 * （深浅色用的是同一套间距），包一层没有任何收益，还多一次组合期查找。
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
}
