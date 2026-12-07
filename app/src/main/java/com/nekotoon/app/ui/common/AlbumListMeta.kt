package com.nekotoon.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

/** 中段只读胶囊的可选图标。 */
enum class RowTagIcon {
    FOLDER,
}

/** 中段只读属性胶囊（如类别、连载状态、所属分组、缓存体积）。 */
data class RowTag(
    val text: String,
    val icon: RowTagIcon? = null,
)

/** 底栏左侧指标的图标语义。 */
enum class RowMetricIcon {
    PAGES,
    SERIES,
    PROGRESS,
    FAVORITES,
}

/** 底栏左侧的一枚图标指标。 */
data class RowMetric(
    val icon: RowMetricIcon,
    val text: String,
)

/**
 * 列表行右侧的结构化元信息：
 * - [tags]：紧跟标题下方的只读属性胶囊
 * - [metrics]：贴底左侧的图标指标
 * - [date]：贴底右侧的日期文字（自带时间图标）
 */
data class AlbumRowMeta(
    val tags: List<RowTag> = emptyList(),
    val metrics: List<RowMetric> = emptyList(),
    val date: String? = null,
) {
    val isEmpty: Boolean get() = tags.isEmpty() && metrics.isEmpty() && date.isNullOrBlank()
}

/**
 * 浏览列表（分类、排行、搜索、投稿者）的默认结构化元信息。
 * 可空字段（favs）为 null 时不显示，不以 0 兜底。
 */
internal fun defaultAlbumRowMeta(album: AlbumBrief): AlbumRowMeta {
    val tags = listOfNotNull(
        RowTag(album.category.ifBlank { "未分类" }),
        seriesStatusLabel(album.series_status).takeIf { album.is_series }?.let { RowTag(it) },
    )
    val metrics = listOfNotNull(
        pagesLabel(album.pages, album.is_series)?.let { label ->
            RowMetric(
                icon = if (album.is_series) RowMetricIcon.SERIES else RowMetricIcon.PAGES,
                text = label,
            )
        },
        album.favs?.let { RowMetric(RowMetricIcon.FAVORITES, "$it") },
    )
    val date = album.time.takeIf { it.isNotBlank() }
    return AlbumRowMeta(tags = tags, metrics = metrics, date = date)
}

/**
 * 列表行右栏的三段式内容区（供 [AlbumRow] 与 `CachedRow` 共用）：
 * 顶部标题与中段胶囊编为一组，底栏锚在卡片下缘，总高保持在缩略图高度内。
 */
@Composable
internal fun AlbumRowBody(
    title: String,
    meta: AlbumRowMeta,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .heightIn(min = Sizes.ThumbRowHeight)
            .padding(top = Spacing.sm, bottom = Spacing.sm, end = Spacing.md),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )

            if (meta.tags.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    meta.tags.forEachIndexed { index, tag ->
                        val tagModifier = if (meta.tags.size > 1 && (index == 0 || index == meta.tags.lastIndex)) {
                            Modifier.weight(1f, fill = false)
                        } else {
                            Modifier
                        }
                        RowInfoTag(tag = tag, modifier = tagModifier)
                    }
                }
            }
        }

        if (meta.metrics.isNotEmpty() || !meta.date.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (meta.metrics.isNotEmpty()) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        meta.metrics.forEachIndexed { index, metric ->
                            val itemModifier = if (index == meta.metrics.lastIndex) {
                                Modifier.weight(1f, fill = false)
                            } else {
                                Modifier
                            }
                            RowMetricItem(metric = metric, modifier = itemModifier)
                        }
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }

                if (!meta.date.isNullOrBlank()) {
                    RowDateItem(date = meta.date)
                }
            }
        }
    }
}

@Composable
private fun RowInfoTag(
    tag: RowTag,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .background(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = AppShapes.Chip,
            )
            .padding(horizontal = Spacing.sm, vertical = Spacing.hairline),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tag.icon?.let { icon ->
            Icon(
                imageVector = icon.toVector(),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(Sizes.IconInline),
            )
        }
        Text(
            text = tag.text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RowMetricItem(
    metric: RowMetric,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(Spacing.hairline),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = metric.icon.toVector(),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(Sizes.IconInline),
        )
        Text(
            text = metric.text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RowDateItem(
    date: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(Spacing.hairline),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Outlined.Schedule,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(Sizes.IconInline),
        )
        Text(
            text = date,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
        )
    }
}

private fun RowTagIcon.toVector(): ImageVector = when (this) {
    RowTagIcon.FOLDER -> Icons.Outlined.Folder
}

private fun RowMetricIcon.toVector(): ImageVector = when (this) {
    RowMetricIcon.PAGES -> Icons.Outlined.Description
    RowMetricIcon.SERIES -> SeriesIcon
    RowMetricIcon.PROGRESS -> Icons.AutoMirrored.Outlined.MenuBook
    RowMetricIcon.FAVORITES -> Icons.Outlined.FavoriteBorder
}
