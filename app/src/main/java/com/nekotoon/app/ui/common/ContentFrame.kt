package com.nekotoon.app.ui.common

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nekotoon.app.ui.theme.Sizes

/**
 * 宽屏下把内容限制在 [Sizes.ContentMaxWidth] 内并**水平居中**；窄屏无操作。
 *
 * ## 为什么是 `Modifier` 而不是包一层 `Box`
 *
 * 包 `Box` 意味着每个调用点都要多一层嵌套、多一次缩进重排。做成修饰符之后，页面只要在
 * **已有的**根节点上追加一个 `.contentFrame()` 就行 —— `pageChrome()` 里已经内置了它，
 * 二级页一行都不用改。
 *
 * ## ⚠️ 节点仍然满宽，只有**内容**居中
 *
 * 这条链报给上层的是**原宽度**（`layout(constraints.maxWidth, …)`），只是把内容按上限
 * 测窄、再居中放置。所以它**之前**挂的 `background` 照旧铺满整屏 —— 宽屏两侧的留白
 * 不会露出没铺底的空带。这也正是它不能换成「把节点本身测窄」的原因。
 */
@Composable
fun Modifier.contentFrame(startInset: Dp = 0.dp): Modifier {
    val density = LocalDensity.current
    val maxWidthPx = with(density) { Sizes.ContentMaxWidth.roundToPx() }
    val startPx = with(density) { startInset.roundToPx() }
    // `remember`：重组时不必重建这个布局节点。两个 px 值变（换字体缩放 / 切档）才重建。
    val frame = remember(maxWidthPx, startPx) {
        Modifier.layout { measurable, constraints ->
            // 可用的那一段是**扣掉左侧让位**之后的 —— 宽屏下导航栏真的占掉了那段宽度。
            val usable = (constraints.maxWidth - startPx).coerceAtLeast(0)
            val contentMax = minOf(usable, maxWidthPx)
            // `minWidth = 0`：内容的宽度由它自己决定（页面根节点一般 `fillMaxSize`），
            // 这里只封顶。保留 `minHeight` / `maxHeight` —— 纵向的填充要求不该被这条改动。
            val placeable = measurable.measure(
                constraints.copy(minWidth = 0, maxWidth = contentMax),
            )
            val x = startPx + (usable - placeable.width) / 2
            layout(constraints.maxWidth, placeable.height) { placeable.place(x, 0) }
        }
    }
    return this.then(frame)
}

/**
 * 弹层（`ModalBottomSheet`）在宽屏下按**内容区**居中，而不是整屏。
 *
 * 弹层是**独立 window**、默认居中于屏幕；而左侧导航栏把内容区整体推右了
 * [LocalContentStartInset]——不补这一条的话，弹层会比它下面那一页偏左半个栏宽。
 * `sheetMaxWidth` 那套自动居中仍然生效，只是居中的基准变成了「窗口 − 左侧让位」。
 *
 * 用法：`ModalBottomSheet(modifier = Modifier.sheetAlign(), …)`。
 */
@Composable
fun Modifier.sheetAlign(): Modifier = this.padding(start = LocalContentStartInset.current)
