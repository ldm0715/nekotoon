package com.nekotoon.app.ui.common

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.appGlass
import com.nekotoon.app.ui.theme.cardContainer
import com.nekotoon.app.ui.theme.glassActive
import kotlin.math.roundToInt

/**
 * 页面顶部滑动分段胶囊切页（「推荐 / 分类 / 排行」「收藏 / 历史 / 标签」）。
 *
 * 玻璃开启时对顶栏采样源层做真实折射，选中块以 `Motion.tabIndicator` 弹簧滑动。
 */
@Composable
fun AppTabRow(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    cleanHeight: Dp = Sizes.ToolbarHeight,
) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val segmentShape = AppShapes.Button
    val topBackdrop = LocalTopBarBackdrop.current
    val glassOn = glassActive()
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(cleanHeight)
            .then(
                if (glassOn) {
                    Modifier.appGlass(
                        shape = segmentShape,
                        bodyColor = MaterialTheme.colorScheme.cardContainer,
                        backdrop = topBackdrop,
                        minDimension = cleanHeight,
                    )
                } else {
                    Modifier
                        .clip(segmentShape)
                        .background(track)
                },
            )
            .padding(Spacing.xs),
    ) {
        val segmentWidth = maxWidth / labels.size

        // 选中块位移在 layout 阶段读，滑动中不触发重组。
        val progress by animateFloatAsState(
            targetValue = selectedIndex.toFloat(),
            animationSpec = Motion.tabIndicator,
            label = "tabSegment",
        )
        Box(
            modifier = Modifier
                .offset { IntOffset((segmentWidth.toPx() * progress).roundToInt(), 0) }
                .width(segmentWidth)
                .fillMaxHeight()
                .padding(horizontal = Spacing.xs)
                .clip(segmentShape)
                .background(
                    if (glassOn) {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    } else {
                        MaterialTheme.colorScheme.cardContainer
                    },
                ),
        )

        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            labels.forEachIndexed { index, label ->
                SegmentLabel(
                    label = label,
                    selected = selectedIndex == index,
                    shape = segmentShape,
                    onClick = { onSelect(index) },
                )
            }
        }
    }
}

@Composable
private fun RowScope.SegmentLabel(
    label: String,
    selected: Boolean,
    shape: Shape,
    onClick: () -> Unit,
) {
    // 手势节点与选中块同尺寸，按压反馈与胶囊边缘对齐。
    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .padding(horizontal = Spacing.xs)
            .clip(shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
