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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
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
import kotlin.math.roundToInt
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.LocalUiStyle
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.appGlass
import com.nekotoon.app.ui.theme.cardContainer
import com.nekotoon.app.ui.theme.glassActive
import com.nekotoon.app.ui.theme.isClean

/**
 * 页面顶部那条「推荐 / 分类 / 排行」式的三段切页。
 *
 * Material 档沿用 `PrimaryTabRow`（下划线指示器）；简洁档换成**分段胶囊**：
 * 整条是一枚浅色底胶囊，选中项是其中一块更亮的胶囊（浅色下即白色），
 * 文字用常规色而不是强调色 —— 选中反馈靠「块」而不是颜色。
 *
 * @param cleanHeight 简洁档胶囊的高度。首页表头收起时传图标键的尺寸，与右侧两枚键同高；
 *   Material 档的 `PrimaryTabRow` 高度固定，不受它影响。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTabRow(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    cleanHeight: Dp = Sizes.ToolbarHeight,
) {
    if (LocalUiStyle.current.isClean) {
        CleanTabRow(labels, selectedIndex, onSelect, cleanHeight, modifier)
    } else {
        PrimaryTabRow(
            selectedTabIndex = selectedIndex,
            modifier = modifier,
            divider = {},
            containerColor = MaterialTheme.colorScheme.background,
            indicator = {
                TabRowDefaults.PrimaryIndicator(
                    modifier = Modifier.tabIndicatorOffset(selectedIndex, matchContentSize = false),
                    width = Sizes.IconBar,
                )
            },
        ) {
            labels.forEachIndexed { index, label ->
                // ⚠️ 用**面向自定义内容的** `Tab` 重载，不用 `text = { Text(...) }`：
                // 后者的文字槽左右各留 16dp（M3 的 `HorizontalTextPadding`）。361dp 的机器上
                // 每格 82dp，扣掉 32dp 只剩 50dp，而「浏览记录」四字在 1.15 字号缩放下约 64dp，
                // 会被迫换成两行。这个重载没有内边距，四格平分后文字拿得到整格宽度。
                Tab(
                    selected = selectedIndex == index,
                    onClick = { onSelect(index) },
                    modifier = Modifier.height(Sizes.ToolbarHeight),
                    selectedContentColor = MaterialTheme.colorScheme.primary,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        // 宁可省略也不换行：换行会把整条 tab 行撑高
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun CleanTabRow(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    height: Dp,
    modifier: Modifier,
) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val segmentShape = AppShapes.Button
    val topBackdrop = LocalTopBarBackdrop.current
    val glassOn = glassActive() && topBackdrop != null
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .then(
                if (glassOn) {
                    Modifier.appGlass(
                        shape = segmentShape,
                        bodyColor = MaterialTheme.colorScheme.cardContainer,
                        backdrop = topBackdrop,
                        minDimension = height,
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

        // 选中块是一颗滑动的胶囊，与底栏选中背景同一档弹簧（`Motion.tabIndicator`）。
        // 位移在 layout 阶段读，拖动中不触发重组。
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
    // 手势节点与选中块同尺寸，按压反馈才不会和胶囊差一圈。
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
