package com.nekotoon.app.ui.common

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import com.nekotoon.app.ui.theme.tabletLayout
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

/**
 * 轻量无外框胶囊切页（「推荐 / 分类 / 排行」「收藏 / 历史 / 标签」）。
 *
 * 去掉外层厚重轨道，选中项用柔和浅主色胶囊 + 主色字，未选中项透明底，
 * 对齐 AVBox 轻盈通透的顶部胶囊分类风格。
 */
@Composable
fun AppTabRow(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    cleanHeight: Dp = Sizes.ChipHeight + Spacing.xs + Spacing.hairline,
) {
    if (tabletLayout) {
        val indicator = remember(labels) { TabIndicator() }
        Row(
            modifier = modifier.horizontalScroll(rememberScrollState())
                .then(indicator.draw(selectedIndex, MaterialTheme.colorScheme.primary, underline = true)),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            labels.forEachIndexed { index, label ->
                val selected = selectedIndex == index
                val tint by animateColorAsState(
                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = Motion.fade(),
                    label = "tabletTabTint",
                )
                Box(
                    indicator.anchor(index).widthIn(min = Sizes.TouchTarget).height(Sizes.TouchTarget)
                        .selectable(selected, role = Role.Tab) { onSelect(index) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label, style = MaterialTheme.typography.titleMedium, color = tint,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = Spacing.xs),
                    )
                }
            }
        }
        return
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labels.forEachIndexed { index, label ->
            val selected = selectedIndex == index
            val container by animateColorAsState(
                targetValue = if (selected) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                } else {
                    Color.Transparent
                },
                animationSpec = Motion.fade(Motion.Duration.Fast),
                label = "tabChipBg",
            )
            val content by animateColorAsState(
                targetValue = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                animationSpec = Motion.fade(Motion.Duration.Fast),
                label = "tabChipFg",
            )
            Box(
                modifier = Modifier
                    .height(cleanHeight)
                    .clip(AppShapes.Button)
                    .background(container)
                    .clickable { onSelect(index) }
                    .padding(horizontal = Spacing.lg),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
