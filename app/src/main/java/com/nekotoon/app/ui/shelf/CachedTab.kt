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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import com.nekotoon.app.data.api.coverUrl
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.db.DoneRow
import com.nekotoon.app.data.prefs.AlbumViewMode
import com.nekotoon.app.ui.common.AiBadgePosition
import com.nekotoon.app.ui.common.AlbumCard
import com.nekotoon.app.ui.common.AlbumCover
import com.nekotoon.app.ui.common.AlbumRowBody
import com.nekotoon.app.ui.common.AlbumRowMeta
import com.nekotoon.app.ui.common.AnchoredMenuBox
import com.nekotoon.app.ui.common.AppDropdownDivider
import com.nekotoon.app.ui.common.AppDropdownMenu
import com.nekotoon.app.ui.common.AppDropdownMenuItem
import com.nekotoon.app.ui.common.LONG_CLICK_LABEL
import com.nekotoon.app.ui.common.LocalBottomBarOverlap
import com.nekotoon.app.ui.common.LocalLibraryIds
import com.nekotoon.app.ui.common.label
import com.nekotoon.app.ui.common.LocalMorphFlight
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.PressPoint
import com.nekotoon.app.ui.common.RowMetric
import com.nekotoon.app.ui.common.RowMetricIcon
import com.nekotoon.app.ui.common.RowTag
import com.nekotoon.app.ui.common.SeriesGroup
import com.nekotoon.app.ui.common.SeriesIcon
import com.nekotoon.app.ui.common.chapterLabel
import com.nekotoon.app.ui.common.formatBytes
import com.nekotoon.app.ui.common.formatDate
import com.nekotoon.app.ui.common.listColumns
import com.nekotoon.app.ui.common.maskedTitle
import com.nekotoon.app.ui.common.pagesLabel
import com.nekotoon.app.ui.common.seriesReadProgress
import com.nekotoon.app.ui.common.takeCoverOff
import com.nekotoon.app.ui.common.trackPressPoint
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

/**
 * 一张缓存卡的显示数据。
 * 合集卡保留 [chapters] 供长按「选择章节」弹层展示和单话删除。
 */
private data class CachedEntry(
    val card: DoneRow,
    val seriesId: Long?,
    val resumeAid: Long?,
    val progress: Float?,
    val chapterText: String?,
    val chapters: List<DoneRow> = emptyList(),
)

/**
 * 书架「已缓存」tab：
 * 单本与合集点击一律直接续读（多选态下勾选），长按弹出统一操作菜单，
 * 合集可通过长按菜单中的「选择章节」打开轻量弹层切话或单话删除。
 */
@Composable
fun CachedTab(
    groups: List<SeriesGroup<DoneRow>>,
    imgDomains: List<String>,
    viewMode: AlbumViewMode,
    empty: @Composable () -> Unit,
    onRead: (DoneRow) -> Unit,
    onReadChapter: (aid: Long, sid: Long) -> Unit,
    onToggleSelect: (key: Long) -> Unit,
    selectedOf: (Long) -> Boolean?,
    /** 请求删除真实的下载 aid 列表；isChapter 为 true 表示单话删除。 */
    onRequestDelete: (aids: List<Long>, isChapter: Boolean) -> Unit,
    onOpenDetail: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var sheetSeriesId by remember { mutableStateOf<Long?>(null) }

    if (groups.isEmpty()) {
        sheetSeriesId = null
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
                    chapters = group.rows,
                )
            }
        }
    }

    val read: (CachedEntry) -> Unit = { entry ->
        val sid = entry.seriesId
        val aid = entry.resumeAid
        if (sid != null && aid != null) onReadChapter(aid, sid) else onRead(entry.card)
    }
    val tap: (CachedEntry) -> Unit = { entry ->
        val key = entry.card.download.aid
        if (selectedOf(key) != null) onToggleSelect(key) else read(entry)
    }
    val deleteEntry: (CachedEntry) -> Unit = { entry ->
        val aids = if (entry.seriesId != null) {
            entry.chapters.map { it.download.aid }
        } else {
            listOf(entry.card.download.aid)
        }
        onRequestDelete(aids, false)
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
                                    onTap = { tap(entry) },
                                    onRead = { read(entry) },
                                    onPickChapter = entry.seriesId?.let { sid -> { sheetSeriesId = sid } },
                                    onOpenDetail = { onOpenDetail(entry.card.download.aid) },
                                    onDelete = { deleteEntry(entry) },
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
                    row = entry.card,
                    caption = entry.card.seriesCaption(),
                    subtitle = entry.chapterText?.let { "读到$it" } ?: entry.card.download.version?.label(),
                    progress = entry.progress,
                    imgDomains = imgDomains,
                    selected = selectedOf(entry.card.download.aid),
                    onTap = { tap(entry) },
                    onRead = { read(entry) },
                    onPickChapter = entry.seriesId?.let { sid -> { sheetSeriesId = sid } },
                    onOpenDetail = { onOpenDetail(entry.card.download.aid) },
                    onDelete = { deleteEntry(entry) },
                )
            }
        }
    }

    val sheetEntry = sheetSeriesId?.let { sid -> entries.firstOrNull { it.seriesId == sid } }
    if (sheetEntry != null && sheetEntry.seriesId != null) {
        CachedChaptersSheet(
            sid = sheetEntry.seriesId,
            seriesTitle = sheetEntry.card.download.title,
            seriesTotal = sheetEntry.card.seriesTotal,
            chapters = sheetEntry.chapters,
            resumeAid = sheetEntry.resumeAid,
            onReadChapter = { aid -> onReadChapter(aid, sheetEntry.seriesId) },
            onDeleteChapter = { aid -> onRequestDelete(listOf(aid), true) },
            onDismiss = { sheetSeriesId = null },
        )
    } else if (sheetSeriesId != null) {
        sheetSeriesId = null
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
    onTap: () -> Unit,
    onRead: () -> Unit,
    onPickChapter: (() -> Unit)?,
    onOpenDetail: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val item = row.download
    val shape = AppShapes.Card
    val favorites = LocalLibraryIds.current.favorites
    val meta = remember(row, chapterText) { cachedRowMeta(row, chapterText) }

    var menuOpen by remember { mutableStateOf(false) }
    var menuAnchor by remember { mutableStateOf(IntOffset.Zero) }
    val pressPoint = remember { PressPoint() }
    var coverRect by remember { mutableStateOf<Rect?>(null) }
    val flight = LocalMorphFlight.current

    LaunchedEffect(selected) { if (selected != null) menuOpen = false }

    Box(modifier = modifier) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .then(if (selected == null) Modifier.trackPressPoint(pressPoint) else Modifier)
                .combinedClickable(
                    onClick = onTap,
                    onLongClickLabel = if (selected == null) LONG_CLICK_LABEL else null,
                    onLongClick = if (selected == null) {
                        {
                            menuAnchor = pressPoint.offset.round()
                            menuOpen = true
                        }
                    } else {
                        null
                    },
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
                        hasMtr = row.hasMtr,
                        hasMcolor = row.hasMcolor,
                        aiPosition = AiBadgePosition.TOP_START,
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

        AnchoredMenuBox(menuAnchor) {
            CachedContextMenu(
                expanded = menuOpen,
                onDismiss = { menuOpen = false },
                onRead = onRead,
                onPickChapter = onPickChapter,
                onOpenDetail = {
                    flight.takeCoverOff(coverRect, coverUrl(item.cover, imgDomains), item.aid)
                    onOpenDetail()
                },
                onDelete = onDelete,
            )
        }
    }
}

/**
 * 缓存网格卡片：复用 [AlbumCard]，长按弹出与列表行一致的 [CachedContextMenu]。
 */
@Composable
private fun CachedCard(
    row: DoneRow,
    caption: String?,
    subtitle: String?,
    progress: Float?,
    imgDomains: List<String>,
    selected: Boolean?,
    onTap: () -> Unit,
    onRead: () -> Unit,
    onPickChapter: (() -> Unit)?,
    onOpenDetail: () -> Unit,
    onDelete: () -> Unit,
) {
    val item = row.download
    var menuOpen by remember { mutableStateOf(false) }
    var menuAnchor by remember { mutableStateOf(IntOffset.Zero) }
    var coverRect by remember { mutableStateOf<Rect?>(null) }
    val flight = LocalMorphFlight.current
    LaunchedEffect(selected) { if (selected != null) menuOpen = false }

    Box {
        AlbumCard(
            album = row.toCardAlbum(),
            imgDomains = imgDomains,
            onClick = onTap,
            onLongClickAt = if (selected == null) {
                { pos ->
                    menuAnchor = pos
                    menuOpen = true
                }
            } else {
                null
            },
            clickMorph = false,
            longClickMorph = false,
            onCoverRect = { coverRect = it },
            selected = selected,
            progress = progress,
            category = row.category?.takeIf { it.isNotBlank() },
            showDownloadBadge = false,
            topStart = caption ?: pagesLabel(item.pageCount, false),
            subtitle = subtitle,
        )

        AnchoredMenuBox(menuAnchor) {
            CachedContextMenu(
                expanded = menuOpen,
                onDismiss = { menuOpen = false },
                onRead = onRead,
                onPickChapter = onPickChapter,
                onOpenDetail = {
                    flight.takeCoverOff(coverRect, coverUrl(item.cover, imgDomains), item.aid)
                    onOpenDetail()
                },
                onDelete = onDelete,
            )
        }
    }
}

/** 缓存列表行与网格卡片共用的长按菜单。 */
@Composable
private fun CachedContextMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onRead: () -> Unit,
    onPickChapter: (() -> Unit)?,
    onOpenDetail: () -> Unit,
    onDelete: () -> Unit,
) {
    val isSeries = onPickChapter != null
    AppDropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        AppDropdownMenuItem(
            label = if (isSeries) "继续阅读" else "阅读",
            leadingIcon = Icons.AutoMirrored.Outlined.MenuBook,
            onClick = {
                onDismiss()
                onRead()
            },
        )
        if (onPickChapter != null) {
            AppDropdownDivider()
            AppDropdownMenuItem(
                label = "选择章节",
                leadingIcon = SeriesIcon,
                onClick = {
                    onDismiss()
                    onPickChapter()
                },
            )
        }
        AppDropdownDivider()
        AppDropdownMenuItem(
            label = "查看详情",
            leadingIcon = Icons.Outlined.Info,
            onClick = {
                onDismiss()
                onOpenDetail()
            },
        )
        AppDropdownDivider()
        AppDropdownMenuItem(
            label = if (isSeries) "删除全部下载" else "删除",
            leadingIcon = Icons.Outlined.DeleteOutline,
            destructive = true,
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
        item.version?.let { RowTag(it.label()) },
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

private fun DoneRow.toCardAlbum() = AlbumBrief(
    id = download.aid,
    title = download.title,
    cover = download.cover,
    pages = download.pageCount,
    is_series = download.seriesId == SERIES_CARD,
    has_mtr = hasMtr,
    has_mcolor = hasMcolor,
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
            version = rows.map { it.download.version }.distinct().singleOrNull(),
        ),
        category = first.category,
        seriesTotal = first.seriesTotal,
        hasMtr = rows.any { it.hasMtr },
        hasMcolor = rows.any { it.hasMcolor },
    )
}

/** 合集卡左上角：「已下载 3/5 话」，总话数不知道时只写已下载几话。 */
internal fun DoneRow.seriesCaption(): String? =
    if (download.seriesId != SERIES_CARD) null
    else seriesTotal?.takeIf { it > 0 }?.let { "已下载 ${download.pageCount}/$it 话" }
        ?: "已下载 ${download.pageCount} 话"
