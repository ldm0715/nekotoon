package com.nekotoon.app.ui.shelf

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import com.nekotoon.app.data.api.coverUrl
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.db.DoneRow
import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.data.prefs.AlbumViewMode
import com.nekotoon.app.ui.common.AlbumCard
import com.nekotoon.app.ui.common.AlbumCover
import com.nekotoon.app.ui.common.AlbumRowBody
import com.nekotoon.app.ui.common.AlbumRowMeta
import com.nekotoon.app.ui.common.LONG_CLICK_LABEL
import com.nekotoon.app.ui.common.LocalBottomBarOverlap
import com.nekotoon.app.ui.common.LocalLibraryIds
import com.nekotoon.app.ui.common.LocalMorphFlight
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.RowMetric
import com.nekotoon.app.ui.common.RowMetricIcon
import com.nekotoon.app.ui.common.RowTag
import com.nekotoon.app.ui.common.SeriesGroup
import com.nekotoon.app.ui.common.chapterLabel
import com.nekotoon.app.ui.common.formatBytes
import com.nekotoon.app.ui.common.formatDate
import com.nekotoon.app.ui.common.listColumns
import com.nekotoon.app.ui.common.maskedTitle
import com.nekotoon.app.ui.common.pagesLabel
import com.nekotoon.app.ui.common.seriesReadProgress
import com.nekotoon.app.ui.common.takeCoverOff
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

/**
 * 一张缓存卡的显示数据。
 * [seriesId] / [resumeAid] 只在合集组上有值，分别对应「点卡片进下载管理」和「阅读打开哪一话」。
 */
private data class CachedEntry(
    val card: DoneRow,
    val seriesId: Long?,
    val resumeAid: Long?,
    val progress: Float?,
    val chapterText: String?,
)

/**
 * 书架「已缓存」tab。
 *
 * 单本点击继续阅读，合集卡点击进合集下载管理；列表视图与网格视图统一长按弹出操作菜单
 * （阅读 / 查看详情 / 删除）。
 */
@Composable
fun CachedTab(
    groups: List<SeriesGroup<DoneRow>>,
    imgDomains: List<String>,
    viewMode: AlbumViewMode,
    empty: @Composable () -> Unit,
    onRead: (DoneRow) -> Unit,
    onManageSeries: (Long) -> Unit,
    onReadChapter: (aid: Long, sid: Long) -> Unit,
    selectedOf: (Long) -> Boolean?,
    onRequestDelete: (List<Long>) -> Unit,
    onOpenDetail: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (groups.isEmpty()) {
        empty()
        return
    }
    val entries: List<CachedEntry> = groups.map { group ->
        when (group) {
            is SeriesGroup.Single -> CachedEntry(
                card = group.row,
                seriesId = null,
                resumeAid = null,
                progress = group.row.progress,
                chapterText = null,
            )

            is SeriesGroup.Series -> {
                val resume = group.rows
                    .filter { it.readUpdatedAt != null }
                    .maxByOrNull { it.readUpdatedAt ?: 0L }
                    ?: group.rows.minByOrNull { it.download.chapterIdx }
                    ?: group.rows.first()
                CachedEntry(
                    card = group.asCard(),
                    seriesId = group.key,
                    resumeAid = resume.download.aid,
                    progress = if (resume.readUpdatedAt != null) {
                        seriesReadProgress(
                            chapterIdx = resume.download.chapterIdx,
                            chapterPageIndex = resume.readPageIndex,
                            chapterPageCount = resume.download.pageCount,
                            totalChapters = resume.seriesTotal ?: 0,
                        )
                    } else {
                        null
                    },
                    chapterText = resume.download.chapterIdx
                        .takeIf { it > 0 && resume.readUpdatedAt != null }
                        ?.let(::chapterLabel),
                )
            }
        }
    }
    val open: (CachedEntry) -> Unit = { entry ->
        val sid = entry.seriesId
        if (sid != null) onManageSeries(sid) else onRead(entry.card)
    }
    val read: (CachedEntry) -> Unit = { entry ->
        val sid = entry.seriesId
        val aid = entry.resumeAid
        if (sid != null && aid != null) onReadChapter(aid, sid) else onRead(entry.card)
    }
    val deleteKey: (CachedEntry) -> Unit = { entry ->
        onRequestDelete(listOf(entry.card.download.aid))
    }

    if (viewMode == AlbumViewMode.LIST) {
        BoxWithConstraints(modifier.fillMaxSize()) {
            val columns = listColumns(maxWidth)
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = Spacing.lg,
                    top = Spacing.sm,
                    end = Spacing.lg,
                    bottom = Spacing.lg + LocalBottomBarOverlap.current,
                ),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                items(
                    count = (entries.size + columns - 1) / columns,
                    key = { row -> entries[row * columns].card.download.aid },
                ) { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        for (column in 0 until columns) {
                            val index = row * columns + column
                            if (index >= entries.size) {
                                Spacer(Modifier.weight(1f))
                                continue
                            }
                            val entry = entries[index]
                            key(entry.card.download.aid) {
                                CachedRow(
                                    row = entry.card,
                                    progress = entry.progress,
                                    chapterText = entry.chapterText,
                                    imgDomains = imgDomains,
                                    selected = selectedOf(entry.card.download.aid),
                                    onOpen = { open(entry) },
                                    onRead = { read(entry) },
                                    onOpenDetail = { onOpenDetail(entry.card.download.aid) },
                                    onDelete = { deleteKey(entry) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
    } else {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(Sizes.GridCardMin),
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = Spacing.lg,
                top = Spacing.sm,
                end = Spacing.lg,
                bottom = Spacing.lg + LocalBottomBarOverlap.current,
            ),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            items(entries, key = { it.card.download.aid }) { entry ->
                CachedCard(
                    item = entry.card.download,
                    caption = entry.card.seriesCaption(),
                    category = entry.card.category,
                    progress = entry.progress,
                    imgDomains = imgDomains,
                    selected = selectedOf(entry.card.download.aid),
                    onOpen = { open(entry) },
                    onRead = { read(entry) },
                    onOpenDetail = { onOpenDetail(entry.card.download.aid) },
                    onDelete = { deleteKey(entry) },
                )
            }
        }
    }
}

/**
 * 缓存列表行：与 `AlbumRow` 共用三段式右栏布局 [AlbumRowBody]，
 * 长按弹出与网格视图一致的 [CachedContextMenu]。
 */
@Composable
private fun CachedRow(
    row: DoneRow,
    progress: Float?,
    chapterText: String?,
    imgDomains: List<String>,
    selected: Boolean?,
    onOpen: () -> Unit,
    onRead: () -> Unit,
    onOpenDetail: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val item = row.download
    val shape = AppShapes.Card
    val favorites = LocalLibraryIds.current.favorites
    val meta = remember(row, chapterText) { cachedRowMeta(row, chapterText) }

    var menuOpen by remember { mutableStateOf(false) }
    var coverRect by remember { mutableStateOf<Rect?>(null) }
    val flight = LocalMorphFlight.current

    LaunchedEffect(selected) { if (selected != null) menuOpen = false }

    Box(modifier = modifier) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .combinedClickable(
                    onClick = onOpen,
                    onLongClickLabel = if (selected == null) LONG_CLICK_LABEL else null,
                    onLongClick = if (selected == null) ({ menuOpen = true }) else null,
                ),
            shape = shape,
            color = if (selected == true) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ) {
            Box {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                    verticalAlignment = Alignment.Top,
                ) {
                    AlbumCover(
                        coverUrl = coverUrl(item.cover, imgDomains),
                        albumId = item.aid,
                        iconSize = Sizes.IconRow,
                        badgeSize = Sizes.BadgeList,
                        selected = selected,
                        favorite = item.aid in favorites,
                        modifier = Modifier
                            .width(Sizes.ThumbRowTall)
                            .aspectRatio(Sizes.CoverAspect)
                            .onGloballyPositioned { coverRect = it.boundsInWindow() },
                    )

                    AlbumRowBody(
                        title = maskedTitle(item.title, item.aid, LocalWorkMode.current),
                        meta = meta,
                        modifier = Modifier.weight(1f),
                    )
                }

                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(start = Sizes.ThumbRowTall)
                            .height(Sizes.ProgressSlot),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        trackColor = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
            }
        }

        CachedContextMenu(
            expanded = menuOpen,
            onDismiss = { menuOpen = false },
            onRead = onRead,
            onOpenDetail = {
                flight.takeCoverOff(coverRect, coverUrl(item.cover, imgDomains), item.aid)
                onOpenDetail()
            },
            onDelete = onDelete,
        )
    }
}

/**
 * 缓存网格卡片：复用 [AlbumCard]，长按弹出与列表行一致的 [CachedContextMenu]。
 */
@Composable
private fun CachedCard(
    item: DownloadEntity,
    caption: String?,
    category: String?,
    progress: Float?,
    imgDomains: List<String>,
    selected: Boolean?,
    onOpen: () -> Unit,
    onRead: () -> Unit,
    onOpenDetail: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    var coverRect by remember { mutableStateOf<Rect?>(null) }
    val flight = LocalMorphFlight.current
    LaunchedEffect(selected) { if (selected != null) menuOpen = false }

    Box {
        AlbumCard(
            album = item.toCardAlbum(),
            imgDomains = imgDomains,
            onClick = onOpen,
            onLongClick = if (selected == null) ({ menuOpen = true }) else null,
            clickMorph = false,
            longClickMorph = false,
            onCoverRect = { coverRect = it },
            selected = selected,
            progress = progress,
            category = category?.takeIf { it.isNotBlank() },
            showDownloadBadge = false,
            topStart = caption ?: pagesLabel(item.pageCount, false),
        )

        CachedContextMenu(
            expanded = menuOpen,
            onDismiss = { menuOpen = false },
            onRead = onRead,
            onOpenDetail = {
                flight.takeCoverOff(coverRect, coverUrl(item.cover, imgDomains), item.aid)
                onOpenDetail()
            },
            onDelete = onDelete,
        )
    }
}

/** 缓存列表行与网格卡片共用的长按菜单。 */
@Composable
private fun CachedContextMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onRead: () -> Unit,
    onOpenDetail: () -> Unit,
    onDelete: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text("阅读", maxLines = 1) },
            onClick = {
                onDismiss()
                onRead()
            },
        )
        DropdownMenuItem(
            text = { Text("查看详情") },
            onClick = {
                onDismiss()
                onOpenDetail()
            },
        )
        DropdownMenuItem(
            text = { Text("删除", maxLines = 1) },
            onClick = {
                onDismiss()
                onDelete()
            },
        )
    }
}

/**
 * 缓存列表行的结构化元信息：
 * - 中段胶囊：作品类别（若有）、缓存体积
 * - 左下指标：阅读进度或页数（合集为已缓存话数与续读话序）
 * - 右下日期：下载完成日期
 */
internal fun cachedRowMeta(
    row: DoneRow,
    chapterText: String?,
): AlbumRowMeta {
    val item = row.download
    val tags = listOfNotNull(
        row.category?.takeIf { it.isNotBlank() }?.let { RowTag(it) },
        RowTag(formatBytes(item.bytes)),
    )
    val metrics = if (item.seriesId == SERIES_CARD) {
        val cachedChapters = row.seriesTotal?.takeIf { it > 0 }?.let { "${item.pageCount}/$it 话" }
            ?: "${item.pageCount} 话"
        listOfNotNull(
            RowMetric(RowMetricIcon.SERIES, cachedChapters),
            chapterText?.let { RowMetric(RowMetricIcon.PROGRESS, it) },
        )
    } else {
        val metric = when {
            row.hasProgress && item.pageCount > 0 ->
                RowMetric(RowMetricIcon.PROGRESS, "${(row.readPageIndex ?: 0) + 1}/${item.pageCount}")

            item.pageCount > 0 ->
                RowMetric(RowMetricIcon.PAGES, "${item.pageCount}P")

            else -> null
        }
        listOfNotNull(metric)
    }
    val date = item.updatedAt.takeIf { it > 0L }?.let(::formatDate)
    return AlbumRowMeta(tags = tags, metrics = metrics, date = date)
}

private fun DownloadEntity.toCardAlbum() = AlbumBrief(
    id = aid,
    title = title,
    cover = cover,
    pages = pageCount,
    is_series = seriesId == SERIES_CARD,
)

/** 合集卡的标记：借用 `seriesId` 这一格，真实数据里不会出现这个值。 */
internal const val SERIES_CARD = -1L

private fun SeriesGroup.Series<DoneRow>.asCard(): DoneRow {
    val first = rows.first()
    return DoneRow(
        download = first.download.copy(
            aid = key,
            title = first.seriesTitle ?: first.download.title,
            cover = first.seriesCover ?: first.download.cover,
            pageCount = rows.size,
            bytes = rows.sumOf { it.download.bytes },
            seriesId = SERIES_CARD,
        ),
        category = first.category,
        seriesTotal = first.seriesTotal,
    )
}

/** 合集卡左上角：「已缓存 3/5 话」，总话数不知道时只写已缓存几话。 */
internal fun DoneRow.seriesCaption(): String? =
    if (download.seriesId != SERIES_CARD) null
    else seriesTotal?.takeIf { it > 0 }?.let { "已缓存 ${download.pageCount}/$it 话" }
        ?: "已缓存 ${download.pageCount} 话"
