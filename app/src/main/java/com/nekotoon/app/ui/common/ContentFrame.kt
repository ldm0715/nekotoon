package com.nekotoon.app.ui.common

import androidx.compose.foundation.layout.padding
import com.nekotoon.app.ui.theme.tabletLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nekotoon.app.ui.theme.Sizes

/** 平板按导航栏实际宽度让位。手机保留原来的横屏限宽和居中规则。 */
@Composable
fun Modifier.contentFrame(startInset: Dp = 0.dp): Modifier {
    if (tabletLayout) return padding(start = startInset)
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
