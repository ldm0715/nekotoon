package com.nekotoon.app.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.cardContainer

/**
 * 锚定在设置行右侧的 iOS 风格弹出下拉菜单行：
 * 行内右侧展示「当前值 + ↕」，点击后从锚点侧弹性缩放弹出，关闭时平滑缩回锚点。
 */
@Composable
fun SettingsDropdownRow(
    title: String,
    options: List<SettingsOption>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val currentLabel = options.getOrNull(selectedIndex)?.label.orEmpty()

    Box(modifier = modifier.fillMaxWidth()) {
        SettingsRowShell(
            onClick = { onExpandedChange(true) },
            enabled = enabled,
            hasSubtitle = !subtitle.isNullOrBlank(),
        ) {
            if (icon != null) {
                SettingsIconBadge(icon)
                Spacer(Modifier.width(Spacing.lg))
            }

            Column(modifier = Modifier.weight(1f)) {
                RowTitle(title = title, enabled = enabled)
                if (!subtitle.isNullOrBlank()) {
                    RowSubtitle(text = subtitle, enabled = enabled)
                }
            }

            Box {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (currentLabel.isNotBlank()) {
                        RowValue(
                            text = currentLabel,
                            enabled = enabled,
                            modifier = Modifier
                                .widthIn(max = Sizes.SettingsValueMaxWidth)
                                .padding(start = Spacing.sm),
                        )
                    }
                    RowChevron(enabled = enabled, isPicker = true)
                }

                AnimatedDropdownPopup(
                    expanded = expanded,
                    onDismissRequest = { onExpandedChange(false) },
                ) {
                    options.forEachIndexed { index, option ->
                        val selected = index == selectedIndex
                        val prevSelected = index - 1 == selectedIndex
                        if (index > 0 && !selected && !prevSelected) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = Spacing.md),
                                thickness = Spacing.divider,
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                        }
                        DropdownOptionItem(
                            label = option.label,
                            selected = selected,
                            onClick = {
                                onSelect(index)
                                onExpandedChange(false)
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * 带完整进出场动画的弹出菜单：替代 M3 `DropdownMenu`（其退场仅 75ms 淡出，观感像瞬间消失）。
 * 用 [MutableTransitionState] 维持 Popup 挂载直到退场动画播完。
 */
@Composable
private fun AnimatedDropdownPopup(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
) {
    val visibleState = remember { MutableTransitionState(false) }
    LaunchedEffect(expanded) {
        visibleState.targetState = expanded
    }
    if (!visibleState.currentState && !visibleState.targetState) return

    val density = LocalDensity.current
    val verticalOffsetPx = with(density) { Spacing.xs.roundToPx() }
    val marginPx = with(density) { Spacing.lg.roundToPx() }
    var openUpward by remember { mutableStateOf(false) }

    val positionProvider = remember(verticalOffsetPx, marginPx) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val x = (anchorBounds.right - popupContentSize.width)
                    .coerceIn(marginPx, (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx))
                val spaceBelow = windowSize.height - anchorBounds.bottom - marginPx
                val below = spaceBelow >= popupContentSize.height + verticalOffsetPx
                openUpward = !below
                val y = if (below) {
                    anchorBounds.bottom + verticalOffsetPx
                } else {
                    (anchorBounds.top - popupContentSize.height - verticalOffsetPx)
                        .coerceAtLeast(marginPx)
                }
                return IntOffset(x, y)
            }
        }
    }

    val origin = TransformOrigin(1f, if (openUpward) 1f else 0f)

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true),
    ) {
        AnimatedVisibility(
            visibleState = visibleState,
            enter = scaleIn(
                animationSpec = Motion.Snappy,
                initialScale = 0.9f,
                transformOrigin = origin,
            ) + fadeIn(animationSpec = tween(Motion.Duration.Instant, easing = Motion.Easing.Decelerate)),
            exit = scaleOut(
                animationSpec = tween(Motion.Duration.Instant, easing = Motion.Easing.Accelerate),
                targetScale = 0.9f,
                transformOrigin = origin,
            ) + fadeOut(animationSpec = tween(Motion.Duration.Instant, easing = Motion.Easing.Accelerate)),
        ) {
            Surface(
                modifier = Modifier
                    .width(IntrinsicSize.Max)
                    .widthIn(min = Sizes.SettingsValueMaxWidth, max = Sizes.ChipMaxWidth),
                shape = AppShapes.Card,
                color = MaterialTheme.colorScheme.cardContainer,
                border = BorderStroke(Spacing.divider, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(modifier = Modifier.padding(Spacing.xs)) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun DropdownOptionItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val bg = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    } else {
        Color.Transparent
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppShapes.Chip)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.md, vertical = Spacing.sm),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
