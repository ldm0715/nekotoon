package com.nekotoon.app.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.nekotoon.app.data.prefs.WorkMode
import com.nekotoon.app.ui.common.AppDropdownDivider
import com.nekotoon.app.ui.common.AppDropdownMenu
import com.nekotoon.app.ui.common.AppDropdownMenuItem
import com.nekotoon.app.ui.common.AppTabRow
import com.nekotoon.app.ui.common.IconButtonSurface
import com.nekotoon.app.ui.common.LocalTopBarBackdrop
import com.nekotoon.app.ui.common.icon
import com.nekotoon.app.ui.common.label
import com.nekotoon.app.ui.common.next
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.appGlass
import com.nekotoon.app.ui.theme.cardContainer
import com.nekotoon.app.ui.theme.glassSolidBorder
import com.nekotoon.app.ui.theme.glassSolidColor

/**
 * 把「到底了」那段余量还给可折叠表头的嵌套滚动连接（投稿者页使用）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberHeaderTopConnection(behavior: TopAppBarScrollBehavior): NestedScrollConnection =
    remember(behavior) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (available.y <= 0f) return Offset.Zero
                val state = behavior.state
                if (state.heightOffset >= 0f) return Offset.Zero
                val before = state.heightOffset
                state.heightOffset = before + available.y
                return Offset(0f, state.heightOffset - before)
            }
        }
    }

/**
 * 首页单行悬浮顶栏：左侧三段切页，右侧 AI 中心与显示级别圆钮（搜索入口独立位于底栏右侧）。
 * 沉浸式模式下左侧切页收进液态玻璃胶囊，避免压在海报上方时文字对比度不足。
 */
@Composable
fun HomeHeader(
    labels: List<String>,
    selectedIndex: Int,
    onSelectTab: (Int) -> Unit,
    workMode: WorkMode,
    onCycleWorkMode: () -> Unit,
    onOpenAiCenter: () -> Unit,
    hasUnreadNotice: Boolean = false,
    modifier: Modifier = Modifier,
    floatingGlass: Boolean = false,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = Sizes.TouchTarget)
            .padding(top = Spacing.sm, start = Spacing.lg, end = Spacing.lg, bottom = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (floatingGlass) {
            FloatingGlassTabPill(
                labels = labels,
                selectedIndex = selectedIndex,
                onSelect = onSelectTab,
            )
            Spacer(Modifier.weight(1f))
        } else {
            AppTabRow(
                labels = labels,
                selectedIndex = selectedIndex,
                onSelect = onSelectTab,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(Spacing.sm))
        }
        IconButtonSurface(
            icon = if (hasUnreadNotice) Icons.Filled.AutoAwesome else Icons.Outlined.AutoAwesome,
            contentDescription = if (hasUnreadNotice) "AI 中心（有未读系统通知）" else "AI 中心",
            emphasized = hasUnreadNotice,
            onClick = onOpenAiCenter,
            size = Sizes.IconButtonSlot,
            iconSize = Sizes.IconBar,
        )
        Spacer(Modifier.width(Spacing.sm))
        IconButtonSurface(
            icon = workMode.icon,
            contentDescription = "显示级别：${workMode.label}（点击切换到${workMode.next().label}）",
            onClick = onCycleWorkMode,
            size = Sizes.IconButtonSlot,
            iconSize = Sizes.IconBar,
        )
    }
}

/**
 * 沉浸式首页左上角单选项下拉玻璃胶囊：只外露当前选中页签，点击弹出统一下拉菜单切换。
 */
@Composable
private fun FloatingGlassTabPill(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val currentLabel = labels.getOrNull(selectedIndex).orEmpty()
    val pillColor = MaterialTheme.colorScheme.cardContainer
    val backdrop = LocalTopBarBackdrop.current
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = Motion.Snappy,
        label = "homeTabDropdownArrow",
    )

    Box {
        Surface(
            shape = AppShapes.Button,
            color = glassSolidColor(pillColor),
            border = glassSolidBorder(BorderStroke(Sizes.Stroke, MaterialTheme.colorScheme.outlineVariant)),
            modifier = Modifier
                .height(Sizes.IconButtonSlot)
                .appGlass(
                    shape = AppShapes.Button,
                    bodyColor = pillColor,
                    backdrop = backdrop,
                    minDimension = Sizes.IconButtonSlot,
                )
                .clip(AppShapes.Button)
                .clickable { expanded = true },
        ) {
            Row(
                modifier = Modifier.padding(start = Spacing.lg, end = Spacing.md),
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = currentLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = "切换首页分区",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(Sizes.IconRow)
                        .graphicsLayer { rotationZ = arrowRotation },
                )
            }
        }

        AppDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            alignEnd = false,
        ) {
            labels.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                val prevSelected = index - 1 == selectedIndex
                if (index > 0 && !selected && !prevSelected) {
                    AppDropdownDivider()
                }
                AppDropdownMenuItem(
                    label = label,
                    selected = selected,
                    onClick = {
                        expanded = false
                        onSelect(index)
                    },
                )
            }
        }
    }
}
