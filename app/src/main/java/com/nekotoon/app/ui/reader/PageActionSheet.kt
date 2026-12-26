package com.nekotoon.app.ui.reader

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.round
import com.kyant.backdrop.Backdrop
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

internal data class PageMenuAnchor(val index: Int, val point: Offset)

/** 优先在手指上方展开，空间不足时翻到下方。坐标始终相对阅读器左上角。 */
internal fun pageMenuPosition(point: IntOffset, menu: IntSize, bounds: IntRect, gap: Int): IntOffset {
    val x = (point.x - menu.width / 2).coerceIn(bounds.left, bounds.right - menu.width)
    val above = point.y - bounds.top
    val below = bounds.bottom - point.y
    val y = if (above >= menu.height + gap || above >= below) {
        point.y - gap - menu.height
    } else {
        point.y + gap
    }
    return IntOffset(x, y.coerceIn(bounds.top, bounds.bottom - menu.height))
}

@Composable
internal fun PageActionMenu(
    anchor: PageMenuAnchor,
    pageNumber: Int,
    color: McolorUiState?,
    backdrop: Backdrop?,
    onRepair: () -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val safe = WindowInsets.safeDrawing
    val title = if (color == null) "第 $pageNumber 页" else "第 $pageNumber 页 · ${color.styleLabel()}"
    var entered by remember(anchor) { mutableStateOf(false) }
    LaunchedEffect(anchor) { entered = true }
    val progress by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = Motion.fade(Motion.Duration.Fast),
        label = "page-menu",
    )

    // 与页图留在同一窗口，玻璃可直接采样当前页面。点击背景仅关闭菜单。
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures(onTap = { onDismiss() }) })
        Layout(
            modifier = Modifier.fillMaxSize(),
            content = {
                Column(
                    Modifier.width(IntrinsicSize.Max)
                        .widthIn(min = Sizes.PageMenuMinWidth, max = Sizes.ChipMaxWidth)
                        .readerDarkGlass(AppShapes.Card, backdrop)
                        .background(ReaderGlassBody.copy(alpha = 0.42f), AppShapes.Card)
                        .clip(AppShapes.Card)
                        .semantics { paneTitle = title }
                        .pointerInput(Unit) { detectTapGestures(onTap = {}) }
                        .verticalScroll(rememberScrollState())
                        .padding(Spacing.xs),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelMedium,
                        color = readerChromeTint(muted = true),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = Spacing.md),
                        color = ReaderGlassBorder,
                        thickness = Spacing.divider,
                    )
                    PageMenuItem("保存到相册", Icons.Outlined.SaveAlt, onSave)
                    if (color != null) {
                        PageMenuItem(
                            label = "AI 上色修复",
                            icon = Icons.Outlined.AutoFixHigh,
                            onClick = onRepair,
                            enabled = PAGE_REPAIR_AVAILABLE && color.state == "done" && !color.offlineBusy,
                            status = if (PAGE_REPAIR_AVAILABLE) null else "未上线",
                        )
                    }
                }
            },
        ) { children, constraints ->
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val margin = Spacing.md.roundToPx()
            val left = (safe.getLeft(this, layoutDirection) + margin).coerceAtMost(width)
            val top = (safe.getTop(this) + margin).coerceAtMost(height)
            val bounds = IntRect(
                left, top,
                (width - safe.getRight(this, layoutDirection) - margin).coerceAtLeast(left),
                (height - safe.getBottom(this) - margin).coerceAtLeast(top),
            )
            val menu = children.single().measure(Constraints(maxWidth = bounds.width, maxHeight = bounds.height))
            val point = anchor.point.round()
            val position = pageMenuPosition(point, IntSize(menu.width, menu.height), bounds, Spacing.xl.roundToPx())
            layout(width, height) {
                menu.placeWithLayer(position.x, position.y) {
                    alpha = progress
                    scaleX = 0.94f + 0.06f * progress
                    scaleY = scaleX
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(
                        ((point.x - position.x).toFloat() / menu.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                        if (position.y < point.y) 1f else 0f,
                    )
                }
            }
        }
    }
}

@Composable
private fun PageMenuItem(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    enabled: Boolean = true,
    status: String? = null,
) {
    val tint = readerChromeTint().copy(alpha = if (enabled) 0.95f else 0.4f)
    Row(
        modifier = Modifier.fillMaxWidth()
            .clip(AppShapes.Chip)
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = Sizes.TouchTarget)
            .padding(horizontal = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(Sizes.IconRow))
        Text(
            label,
            modifier = Modifier.weight(1f),
            color = tint,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (status != null) {
            Text(status, color = readerChromeTint(muted = true), style = MaterialTheme.typography.labelSmall)
        }
    }
}
