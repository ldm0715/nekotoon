package com.nekotoon.app.ui.detail

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import com.nekotoon.app.data.repo.ReaderPage
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.ReaderPageImage
import com.nekotoon.app.ui.common.SectionActionLink
import com.nekotoon.app.ui.common.SectionTitle
import com.nekotoon.app.ui.common.imagesSuppressed
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.tabletLayout

private const val PHONE_COLUMNS = 3
private const val TABLET_MAX_COLUMNS = 8
private const val TABLET_ROWS = 2
internal const val MAX_PREVIEW_PAGES = TABLET_MAX_COLUMNS * TABLET_ROWS - 1

internal data class PreviewLayout(val columns: Int, val thumbnails: Int) {
    // 缩略图后固定放一格「查看全部」，剩余空位保持列宽。
    val emptyCells: Int get() = (columns - (thumbnails + 1) % columns) % columns
}

internal fun previewLayout(width: Dp, tablet: Boolean, pageCount: Int): PreviewLayout {
    val columns = if (tablet) {
        ((width + Spacing.sm) / (Sizes.PreviewThumbMin + Spacing.sm)).toInt().coerceIn(3, TABLET_MAX_COLUMNS)
    } else PHONE_COLUMNS
    val rows = if (tablet) TABLET_ROWS else 3
    return PreviewLayout(columns, pageCount.coerceIn(0, columns * rows - 1))
}

/** 默认收起，展开后才加载缩略图。平板按详情栏宽度展示最多两行，手机保留九宫格。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PreviewGrid(
    pages: List<ReaderPage>,
    totalPages: Int,
    onOpenPage: (index: Int) -> Unit,
    onOpenAll: () -> Unit,
    modifier: Modifier = Modifier,
    /** 合集切话时按新章节的页数预留位置。 */
    placeholders: Int = 0,
) {
    val tablet = tabletLayout
    val pageCount = if (pages.isEmpty()) placeholders else pages.size
    val suppressed = imagesSuppressed(LocalWorkMode.current)
    val total = totalPages.takeIf { it > 0 } ?: pageCount

    // `rememberSaveable`：展开了去阅读器再回来，还是展开的。
    var expanded by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        SectionTitle(
            text = "内容预览",
            modifier = Modifier.fillMaxWidth(),
            action = {
                SectionActionLink(
                    text = if (expanded) "收起" else "展开",
                    icon = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    onClick = { expanded = !expanded },
                )
            },
        )

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(
                animationSpec = tween(Motion.Duration.Fast, easing = Motion.Easing.Standard),
                expandFrom = Alignment.Top,
            ) + fadeIn(Motion.fade()),
            exit = shrinkVertically(
                animationSpec = tween(Motion.Duration.Fast, easing = Motion.Easing.Standard),
                shrinkTowards = Alignment.Top,
            ) + fadeOut(Motion.fade()),
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val layout = previewLayout(maxWidth, tablet, pageCount)
                // 补齐末行的权重，短章节的最后几张图不会被拉宽。
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    maxItemsInEachRow = layout.columns,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    repeat(layout.thumbnails) { index ->
                        val page = pages.getOrNull(index)
                        if (page == null) {
                            PendingCell(Modifier.weight(1f))
                        } else {
                            ThumbCell(
                                page = page,
                                suppressed = suppressed,
                                onClick = { onOpenPage(page.index) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    OpenAllCell(total, onOpenAll, Modifier.weight(1f))
                    repeat(layout.emptyCells) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun ThumbCell(
    page: ReaderPage,
    suppressed: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.aspectRatio(Sizes.PageAspect),
        shape = AppShapes.Card,
        // 占位色只能用 outlineVariant：surfaceVariant 在本主题里被让给了卡片色（浅色下是白）
        color = MaterialTheme.colorScheme.outlineVariant,
    ) {
        if (suppressed) {
            // 「不出图」档：一个请求都不发，用页码占位。
            // 文案和阅读器 ZoomablePage 在同一个档位下保持一致。
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "第 ${page.displayNumber} 页",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            ReaderPageImage(
                page = page,
                highSpeed = true,
                contentDescription = "第 ${page.displayNumber} 页",
                contentScale = ContentScale.Crop,
                onExhausted = { pageNumber, _ ->
                    // 小格子里放不下重试按钮，标记页码就够了 —— 点开阅读器里还有完整出口
                    PageNumberLabel(pageNumber, modifier = Modifier.fillMaxSize())
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** 页列表还没到时的空格：与缩略图未加载时同一个底，不可点。 */
@Composable
private fun PendingCell(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.aspectRatio(Sizes.PageAspect),
        shape = AppShapes.Card,
        color = MaterialTheme.colorScheme.outlineVariant,
    ) {}
}

@Composable
private fun OpenAllCell(
    totalPages: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.aspectRatio(Sizes.PageAspect),
        shape = AppShapes.Card,
        // 与缩略图加载时的底色保持一致。
        color = MaterialTheme.colorScheme.outlineVariant,
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(Spacing.sm),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = Icons.Filled.GridView,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "查看全部",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = Spacing.xs),
            )
            if (totalPages > 0) {
                Text(
                    text = "共 $totalPages 页",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun PageNumberLabel(pageNumber: Int, modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Text(
            text = "第 $pageNumber 页",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
