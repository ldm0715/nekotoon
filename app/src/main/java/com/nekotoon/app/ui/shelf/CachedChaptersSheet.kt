package com.nekotoon.app.ui.shelf

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.nekotoon.app.data.db.DoneRow
import com.nekotoon.app.ui.common.GroupCard
import com.nekotoon.app.ui.common.GroupScroll
import com.nekotoon.app.ui.common.GroupSheetBody
import com.nekotoon.app.ui.common.GroupSheetDivider
import com.nekotoon.app.ui.common.GroupSheetHint
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.SHEET_PADDING
import com.nekotoon.app.ui.common.chapterLabel
import com.nekotoon.app.ui.common.chapterSubtitles
import com.nekotoon.app.ui.common.formatBytes
import com.nekotoon.app.ui.common.label
import com.nekotoon.app.ui.common.maskedTitle
import com.nekotoon.app.ui.reader.chapterGapLabel
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

/**
 * 书架「已缓存」合集长按「选择章节」弹层：
 * 按话序展示本机已缓存的各话，点击整行直接阅读，行尾可单话删除。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CachedChaptersSheet(
    sid: Long,
    seriesTitle: String,
    seriesTotal: Int?,
    chapters: List<DoneRow>,
    onReadChapter: (aid: Long) -> Unit,
    onDeleteChapter: (aid: Long) -> Unit,
    onDismiss: () -> Unit,
    resumeAid: Long? = null,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val ordered = remember(chapters) {
        chapters.sortedWith(compareBy({ it.download.chapterIdx }, { it.download.aid }))
    }
    val subtitles = remember(ordered, seriesTitle) {
        chapterSubtitles(ordered.associate { it.download.aid to it.download.title }, seriesTitle)
    }
    val totalBytes = remember(ordered) { ordered.sumOf { it.download.bytes } }
    val workMode = LocalWorkMode.current

    val summary = remember(ordered.size, seriesTotal, totalBytes) {
        val countPart = seriesTotal?.takeIf { it > 0 }?.let { "已下载 ${ordered.size}/$it 话" }
            ?: "已下载 ${ordered.size} 话"
        "$countPart · 共 ${formatBytes(totalBytes)}"
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SHEET_PADDING, vertical = Spacing.xs),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Text(
                text = maskedTitle(seriesTitle, sid, workMode),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            GroupSheetHint(
                text = summary,
                modifier = Modifier.padding(bottom = Spacing.sm),
            )
        }
        GroupSheetDivider()

        GroupSheetBody {
            GroupScroll {
                GroupCard {
                    ordered.forEachIndexed { index, chapter ->
                        if (index > 0) {
                            val gap = chapterGapLabel(
                                ordered[index - 1].download.chapterIdx,
                                chapter.download.chapterIdx,
                            )
                            if (gap != null) {
                                CachedChapterGapRow(gap)
                            }
                        }
                        val item = chapter.download
                        val isResume = item.aid == resumeAid
                        val subtitle = subtitles[item.aid].orEmpty()
                        val heading = buildString {
                            append(chapterLabel(item.chapterIdx))
                            if (subtitle.isNotBlank()) {
                                append(" · ")
                                append(maskedTitle(subtitle, item.aid, workMode))
                            }
                        }
                        val detailText = cachedChapterDetailText(chapter)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onDismiss()
                                    onReadChapter(item.aid)
                                }
                                .heightIn(min = Sizes.ListRowMin)
                                .padding(
                                    start = Spacing.lg,
                                    end = Spacing.xs,
                                    top = Spacing.xs,
                                    bottom = Spacing.xs,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(Spacing.hairline),
                            ) {
                                Text(
                                    text = heading,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isResume || chapter.hasProgress) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isResume) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = detailText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (isResume) {
                                Icon(
                                    imageVector = Icons.Filled.Place,
                                    contentDescription = "上次读到",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .padding(end = Spacing.xs)
                                        .size(Sizes.IconRow),
                                )
                            }
                            IconButton(onClick = { onDeleteChapter(item.aid) }) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "删除这一话下载",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(Sizes.IconRow),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CachedChapterGapRow(label: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Box(
            Modifier
                .weight(1f)
                .height(Spacing.divider)
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Box(
            Modifier
                .weight(1f)
                .height(Spacing.divider)
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
    }
}

/** 缓存章节弹层每一行的次要信息（进度/页数与体积）。 */
internal fun cachedChapterDetailText(row: DoneRow): String {
    val item = row.download
    val pagePart = when {
        row.hasProgress && item.pageCount > 0 ->
            "读到 ${(row.readPageIndex ?: 0) + 1}/${item.pageCount}"

        item.pageCount > 0 -> "${item.pageCount}P"

        else -> null
    }
    return listOfNotNull(pagePart, formatBytes(item.bytes), item.version?.label()).joinToString(" · ")
}
