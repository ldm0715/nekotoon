package com.nekotoon.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nekotoon.app.ui.theme.Sizes

/**
 * 宽屏下把**内容**限制在 [Sizes.ContentMaxWidth] 内、并**水平居中于整屏**；窄屏无操作。
 *
 * ## 为什么是 `Modifier` 而不是包一层 `Box`
 *
 * 包 `Box` 意味着每个调用点都要多一层嵌套、多一次缩进重排。做成修饰符之后，页面只要在
 * **已有的**根节点上追加一个 `.contentFrame()` 就行 —— `pageChrome()` 里已经内置了它，
 * 二级页一行都不用改。
 *
 * ## ⚠️ 居中基准是**整屏**，不是「扣掉左侧导航栏那一截」★
 *
 * 宽屏下左侧有一条导航栏（[Sizes.NavRailWidth] + 两侧边距 = [LocalContentStartInset]）。
 * 但它在项目里是**浮层**（与底部胶囊同一族，见 `AppNav` 里 `Scaffold` 的注释），
 * 不是与内容平级的布局列 —— 于是它**不参与居中**：
 *
 * ```
 * x = maxOf(导航栏右缘, (整屏宽 − 内容宽) / 2)
 * ```
 *
 * `startInset` 退化成一条**下限**：窗口窄到「居中会把内容推进导航栏底下」时
 * （约 928dp 以下），内容最多贴到栏边，不会钻进去。
 *
 * ⚠️ **曾经按「扣掉导航栏那一截」居中过**，那是把浮层当成了布局列：内容整体右偏半个栏宽
 * （1138dp 上偏 52dp）。而内容宽固定 [Sizes.ContentMaxWidth]、两侧本来就该留一样的白，
 * 那半个栏宽的偏移没有任何用处 —— 左白 261 / 右白 157 只是"浪费得更不对称"。
 *
 * ## ⚠️ 节点仍然满宽，只有**内容**居中
 *
 * 这条链报给上层的是**原宽度**（`layout(constraints.maxWidth, …)`），只是把内容按上限
 * 测窄、再居中放置。所以它**之前**挂的 `background` 照旧铺满整屏 —— 宽屏两侧的留白
 * 不会露出没铺底的空带。这也正是它不能换成「把节点本身测窄」的原因。
 *
 * ## 弹层不跟着让位
 *
 * 曾经有个 `Modifier.sheetAlign()`：给弹层补一条左侧内边距让它跟着内容区右移。
 * 居中基准换成整屏之后它**不再需要**（`ModalBottomSheet` 本来就居中于整屏，
 * 与内容天然对齐），连同 13 个调用点一起删掉了。
 */
@Composable
fun Modifier.contentFrame(startInset: Dp = 0.dp): Modifier {
    val density = LocalDensity.current
    val maxWidthPx = with(density) { Sizes.ContentMaxWidth.roundToPx() }
    val startPx = with(density) { startInset.roundToPx() }
    // `remember`：重组时不必重建这个布局节点。两个 px 值变（换字体缩放 / 切档）才重建。
    val frame = remember(maxWidthPx, startPx) {
        Modifier.layout { measurable, constraints ->
            // 能摆下的那一段是**扣掉左侧让位**之后的 —— 再宽就会钻进导航栏底下。
            val usable = (constraints.maxWidth - startPx).coerceAtLeast(0)
            val contentMax = minOf(usable, maxWidthPx)
            // `minWidth = 0`：内容的宽度由它自己决定（页面根节点一般 `fillMaxSize`），
            // 这里只封顶。保留 `minHeight` / `maxHeight` —— 纵向的填充要求不该被这条改动。
            val placeable = measurable.measure(
                constraints.copy(minWidth = 0, maxWidth = contentMax),
            )
            val x = maxOf(startPx, (constraints.maxWidth - placeable.width) / 2)
            layout(constraints.maxWidth, placeable.height) { placeable.place(x, 0) }
        }
    }
    return this.then(frame)
}
