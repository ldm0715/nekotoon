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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
 * 全 App 统一的弹出下拉菜单（设置页下拉选单、长按操作菜单、顶栏更多菜单共用）：
 * 16dp 连续曲率圆角 + 纯白/暖炭 `cardContainer` + 0.5dp 发丝描边 + 利落的锚点缩放进出场动画。
 */
@Composable
fun AppDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    /** true = 锚定在触发件右缘（设置下拉、顶栏更多）；false = 从触点/左缘展开（长按菜单）。 */
    alignEnd: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val visibleState = remember { MutableTransitionState(false) }
    LaunchedEffect(expanded) {
        visibleState.targetState = expanded
    }
    if (!visibleState.currentState && !visibleState.targetState) return

    val density = LocalDensity.current
    val verticalOffsetPx = with(density) { Spacing.xs.roundToPx() }
    val marginPx = with(density) { Spacing.lg.roundToPx() }
    var origin by remember { mutableStateOf(TransformOrigin(if (alignEnd) 1f else 0f, 0f)) }

    val positionProvider = remember(verticalOffsetPx, marginPx, alignEnd) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val maxX = (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx)
                val preferredX = if (alignEnd) {
                    anchorBounds.right - popupContentSize.width
                } else {
                    anchorBounds.left
                }
                val x = preferredX.coerceIn(marginPx, maxX)
                val pivotX = when {
                    popupContentSize.width <= 0 -> if (alignEnd) 1f else 0f
                    alignEnd -> 1f
                    else -> ((anchorBounds.left - x).toFloat() / popupContentSize.width).coerceIn(0f, 1f)
                }

                val spaceBelow = windowSize.height - anchorBounds.bottom - marginPx
                val spaceAbove = anchorBounds.top - marginPx
                val below = spaceBelow >= popupContentSize.height + verticalOffsetPx || spaceBelow >= spaceAbove
                val maxY = (windowSize.height - popupContentSize.height - marginPx).coerceAtLeast(marginPx)
                val y = if (below) {
                    (anchorBounds.bottom + verticalOffsetPx).coerceAtMost(maxY)
                } else {
                    (anchorBounds.top - popupContentSize.height - verticalOffsetPx)
                        .coerceAtLeast(marginPx)
                }
                origin = TransformOrigin(pivotX, if (below) 0f else 1f)
                return IntOffset(x, y)
            }
        }
    }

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
                modifier = modifier
                    .width(IntrinsicSize.Max)
                    .widthIn(min = Sizes.SettingsValueMaxWidth, max = Sizes.ChipMaxWidth)
                    .heightIn(max = Sizes.DropdownMaxHeight),
                shape = AppShapes.Card,
                color = MaterialTheme.colorScheme.cardContainer,
                border = BorderStroke(Spacing.divider, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(Spacing.xs),
                    content = content,
                )
            }
        }
    }
}

/** 菜单项间的 0.5dp 缩进发丝分割线。 */
@Composable
fun AppDropdownDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = Spacing.md),
        thickness = Spacing.divider,
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

/**
 * 统一下拉菜单项：支持前置图标、淡主色背景选中态、禁用态与破坏性红字态。
 */
@Composable
fun AppDropdownMenuItem(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    destructive: Boolean = false,
) {
    val bg = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    } else {
        Color.Transparent
    }
    val fg = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        destructive -> MaterialTheme.colorScheme.error
        selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    val iconTint = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
        destructive -> MaterialTheme.colorScheme.error
        selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(AppShapes.Chip)
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = Spacing.md, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(Sizes.IconRow),
            )
            Spacer(Modifier.width(Spacing.sm))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
