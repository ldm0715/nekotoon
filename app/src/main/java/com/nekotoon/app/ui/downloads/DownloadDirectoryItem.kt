package com.nekotoon.app.ui.downloads

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.nekotoon.app.data.api.coverUrl
import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.data.db.DownloadStatus
import com.nekotoon.app.data.db.QueueRow
import com.nekotoon.app.ui.common.AlbumCover
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.chapterLabel
import com.nekotoon.app.ui.common.maskedTitle
import com.nekotoon.app.ui.common.pagesLabel
import com.nekotoon.app.ui.common.statusIcon
import com.nekotoon.app.ui.common.label
import com.nekotoon.app.ui.common.savingAi
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

/** 合集卡的页数是话数，进度取实际章节。同为排队状态时沿用下载顺序。 */
internal fun directoryTask(members: List<QueueRow>): DownloadEntity =
    members.minBy { row ->
        when (row.download.status) {
            DownloadStatus.RUNNING -> 0
            DownloadStatus.QUEUED -> 1
            DownloadStatus.FAILED -> 2
            else -> if (row.download.doneCount > 0) 3 else 4
        }
    }.download

internal fun DownloadEntity.directoryStatus(): String {
    val label = when (status) {
        DownloadStatus.RUNNING -> if (savingAi) "正在保存 AI 版本" else "下载中"
        DownloadStatus.QUEUED -> "排队中"
        DownloadStatus.PAUSED -> "等待下载"
        DownloadStatus.FAILED -> error?.takeIf { it.isNotBlank() }?.let { "失败：$it" } ?: "下载失败"
        DownloadStatus.CANCELLED -> "已取消"
        DownloadStatus.DONE -> "已完成"
    }
    val prefix = if (seriesId == null) "" else chapterLabel(chapterIdx)
    return prefix + label + (version?.let { " · ${it.label()}" } ?: "")
}

internal fun DownloadEntity.directoryPages(): String = when {
    pageCount > 0 -> "${doneCount.coerceIn(0, pageCount)} / $pageCount 页"
    doneCount > 0 -> "已下 $doneCount 页"
    else -> "页数待定"
}

internal fun DownloadEntity.directoryPercent(): String? =
    if (pageCount > 0) "${doneCount.coerceIn(0, pageCount) * 100L / pageCount}%" else null

@Composable
internal fun DownloadDirectoryItem(
    item: DownloadEntity,
    members: List<QueueRow>,
    imgDomains: List<String>,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val task = remember(members) { directoryTask(members) }
    val cover = item.cover.ifBlank {
        members.firstOrNull { it.download.cover.isNotBlank() }?.download?.cover.orEmpty()
    }
    val colors = MaterialTheme.colorScheme
    val statusColor = when (task.status) {
        DownloadStatus.RUNNING -> colors.primary
        DownloadStatus.FAILED -> colors.error
        else -> colors.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppShapes.Card)
            .background(if (selected) colors.primaryContainer else colors.surface)
            .selectable(selected = selected, onClick = onSelect)
            .padding(Spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AlbumCover(
            coverUrl = remember(cover, imgDomains) { coverUrl(cover, imgDomains) },
            albumId = item.aid,
            iconSize = Sizes.IconRow,
            topStart = if (task.seriesId != null) pagesLabel(members.size, isSeries = true) else null,
            modifier = Modifier
                .width(Sizes.ChapterThumbWidth)
                .aspectRatio(Sizes.CoverAspect)
                .clip(AppShapes.Cover),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = Sizes.ChapterThumbWidth / Sizes.CoverAspect)
                .padding(vertical = Spacing.xs),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = maskedTitle(item.title, item.aid, LocalWorkMode.current),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Icon(
                    imageVector = task.statusIcon(),
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(Sizes.IconInline),
                )
                Text(
                    text = task.directoryStatus(),
                    style = MaterialTheme.typography.bodySmall,
                    color = statusColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            DirectoryProgress(task, statusColor)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DirectoryProgress(task: DownloadEntity, color: Color) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = task.directoryPages(),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
            )
            task.directoryPercent()?.takeUnless { task.savingAi }?.let { percent ->
                Text(text = percent, style = MaterialTheme.typography.labelMedium, color = color)
            }
        }
        val track = Modifier.fillMaxWidth().height(Sizes.ProgressSlot)
        val trackColor = colors.onSurface.copy(alpha = 0.14f)
        if (task.savingAi || task.pageCount <= 0 && task.status == DownloadStatus.RUNNING) {
            LinearProgressIndicator(modifier = track, color = color, trackColor = trackColor)
        } else {
            LinearProgressIndicator(
                progress = { task.progress },
                modifier = track,
                color = color,
                trackColor = trackColor,
                drawStopIndicator = {},
            )
        }
    }
}
