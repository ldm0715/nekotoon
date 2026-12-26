package com.nekotoon.app.ui.common

import androidx.compose.animation.core.animateRectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.toSize
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

/** 使用同一个容器内的实际位置，兼容不等宽标签和靠底的设置入口。 */
internal class TabIndicator {
    private val positions = mutableStateMapOf<Int, Rect>()

    fun anchor(index: Int): Modifier = Modifier.onPlaced { coordinates ->
        positions[index] = Rect(coordinates.positionInParent(), coordinates.size.toSize())
    }

    @Composable
    fun draw(selected: Int, color: Color, underline: Boolean = false): Modifier {
        val target = positions[selected] ?: return Modifier
        val bounds = animateRectAsState(target, Motion.tabletIndicator, label = "tabBounds")
        return Modifier.drawBehind {
            val rect = bounds.value
            if (underline) {
                val width = Sizes.TouchTarget.toPx()
                val height = Spacing.hairline.toPx()
                drawRect(
                    color,
                    topLeft = Offset(rect.center.x - width / 2, rect.bottom - height),
                    size = Size(width, height),
                )
            } else {
                // 侧栏条目顶部是与搜索按钮等大的图标区，文字在圆形下方。
                val radius = Sizes.TouchTarget.toPx() / 2
                drawCircle(color, radius, Offset(rect.center.x, rect.top + radius))
            }
        }
    }
}
