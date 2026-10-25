package com.nekotoon.app.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.LocalUiStyle
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.isClean

/**
 * 页面顶部那条「推荐 / 分类 / 排行」式的三段切页。
 *
 * Material 档沿用 `PrimaryTabRow`（下划线指示器）；简洁档换成**分段胶囊**：
 * 整条是一枚浅色底胶囊，选中项是其中一块更亮的胶囊（浅色下即白色），
 * 文字用常规色而不是强调色 —— 选中反馈靠「块」而不是颜色。
 */
@Composable
fun AppTabRow(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (LocalUiStyle.current.isClean) {
        CleanTabRow(labels, selectedIndex, onSelect, modifier)
    } else {
        PrimaryTabRow(
            selectedTabIndex = selectedIndex,
            modifier = modifier,
            divider = {},
            containerColor = MaterialTheme.colorScheme.background,
        ) {
            labels.forEachIndexed { index, label ->
                Tab(
                    selected = selectedIndex == index,
                    onClick = { onSelect(index) },
                    text = { Text(label) },
                    selectedContentColor = MaterialTheme.colorScheme.primary,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun CleanTabRow(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier,
) {
    // 轨道要读得出来是「一条底」：浅色下 `surfaceContainer` 几乎与页面同色，
    // 用 `surfaceContainerHighest`（浅色 #EAEAEF / 深色 #2A2A2F）。
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(Sizes.ToolbarHeight)
            .clip(AppShapes.Button)
            .background(track)
            .padding(Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labels.forEachIndexed { index, label ->
            val selected = selectedIndex == index
            val background by animateColorAsState(
                targetValue = if (selected) {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                } else {
                    Color.Transparent
                },
                animationSpec = Motion.fade(),
                label = "tabSegment",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    // 分段之间留一点内缩，胶囊块才不贴边；文字也因此有左右余量。
                    .padding(horizontal = Spacing.xs)
                    .clip(AppShapes.Button)
                    .background(background)
                    .clickable { onSelect(index) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    // 中文标签比参照里的英文长（「浏览记录」四字），用 `labelMedium`(12sp)
                    // 而不是 `titleSmall`(14sp)，三段平分宽度时才不会挤到省略号。
                    style = MaterialTheme.typography.labelMedium,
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
    }
}
