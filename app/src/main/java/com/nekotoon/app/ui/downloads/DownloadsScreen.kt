package com.nekotoon.app.ui.downloads

import androidx.compose.material3.VerticalDivider
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.saveable.rememberSaveable
import com.nekotoon.app.ui.theme.supportsTwoPanes
import com.nekotoon.app.ui.common.LocalSelectedAlbum
import androidx.compose.foundation.background
import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Downloading
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.api.coverUrl
import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.data.db.DownloadStatus
import com.nekotoon.app.data.db.QueueRow
import com.nekotoon.app.ui.common.AppDialog
import com.nekotoon.app.data.download.needsNotificationAsk
import com.nekotoon.app.ui.common.AlbumCover
import com.nekotoon.app.ui.common.EmptyBox
import com.nekotoon.app.ui.common.LocalActiveTab
import com.nekotoon.app.ui.common.LocalBottomBarOverlap
import com.nekotoon.app.ui.common.LocalGoCached
import com.nekotoon.app.ui.common.LocalGoHome
import com.nekotoon.app.ui.common.LocalLibraryIds
import com.nekotoon.app.ui.common.LocalMorphFlight
import com.nekotoon.app.ui.common.LocalNotifier
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.PrimaryButton
import com.nekotoon.app.ui.common.RowActionButton
import com.nekotoon.app.ui.common.SelectionToolbar
import com.nekotoon.app.ui.common.SeriesGroup
import com.nekotoon.app.ui.common.chapterLabel
import com.nekotoon.app.ui.common.chapterSubtitles
import com.nekotoon.app.ui.common.estimatedBytes
import com.nekotoon.app.ui.common.formatBytes
import com.nekotoon.app.ui.common.groupBySeries
import com.nekotoon.app.ui.common.listColumns
import com.nekotoon.app.ui.common.maskedTitle
import com.nekotoon.app.ui.common.statusIcon
import com.nekotoon.app.ui.common.statusText
import com.nekotoon.app.ui.common.takeCoverOff
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import kotlinx.coroutines.flow.filter

/**
 * 下载页：只管理尚未下完的队列任务，下完后自动移至书架「已缓存」。
 * 合集卡片直接控制整组开始 / 暂停 / 删除，点击卡片原地展开查看和单控各话。
 */
@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel,
    imgDomains: List<String>,
    onOpenDetail: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val cards = remember(state.queue) { queueCards(state.queue) }
    val favorites = LocalLibraryIds.current.favorites
    val flight = LocalMorphFlight.current

    val goHome = LocalGoHome.current
    val notify = LocalNotifier.current
    val goCached = LocalGoCached.current

    var pendingDelete by remember { mutableStateOf<PendingDelete?>(null) }
    var focusedAid by rememberSaveable { mutableStateOf<Long?>(null) }
    var collapsedSeries by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var expandedSeries by remember { mutableStateOf<Set<Long>>(emptySet()) }

    var notifyAsked by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val notifyPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) notify("没有通知权限，下载进度不会显示在通知栏")
    }
    val startDownload: (() -> Unit) -> Unit = { action ->
        action()
        if (!notifyAsked && needsNotificationAsk(context)) {
            notifyAsked = true
            notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    var menuOpen by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val allRunning = !state.queue.any { it.download.status.canStart }
    val showMenu = state.queue.isNotEmpty() && !state.selecting

    LaunchedEffect(showMenu) { if (!showMenu) menuOpen = false }
    LaunchedEffect(state.selecting) { if (state.selecting) expandedSeries = emptySet() }

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .filter { it }
            .collect { menuOpen = false }
    }

    BackHandler(enabled = LocalActiveTab.current && state.selecting) {
        viewModel.setSelecting(false)
    }

    Column(modifier.fillMaxSize()) {
        if (state.selecting) {
            SelectionToolbar(
                selectedCount = state.selectedCount,
                allSelected = state.allSelected,
                onToggleSelectAll = viewModel::toggleSelectAll,
                onExit = { viewModel.setSelecting(false) },
            )
        } else {
            DownloadsSummaryBar(
                runningCount = state.runningCount,
                waitingCount = state.waitingCount,
                onGoCached = goCached,
            )
        }

        Box(Modifier.weight(1f)) {
            if (state.queue.isEmpty()) {
                EmptyBox(
                    icon = Icons.Outlined.CloudDownload,
                    title = "队列是空的",
                    description = "在作品详情页点「下载」把书加进队列。",
                    modifier = Modifier.fillMaxSize(),
                    action = { PrimaryButton(onClick = goHome) { Text("去首页逛逛") } },
                )
            } else {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val split = supportsTwoPanes && LocalSelectedAlbum.current == null && !state.selecting
                    val focused = cards.firstOrNull { it.row.download.aid == focusedAid } ?: cards.first()
                    val shown = if (split) listOf(focused) else cards
                    val columns = if (split) 1 else listColumns(maxWidth)
                    val directoryWidth = (maxWidth * 0.32f).coerceIn(Sizes.DirectoryMin, Sizes.DirectoryMax)
                    Row(Modifier.fillMaxSize()) {
                        if (split) {
                            val workMode = LocalWorkMode.current
                            LazyColumn(
                                modifier = Modifier.width(directoryWidth).fillMaxHeight(),
                                contentPadding = PaddingValues(Spacing.md),
                                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                            ) {
                                items(cards.size, key = { cards[it].row.download.aid }) { index ->
                                    val card = cards[index]
                                    val download = card.row.download
                                    val selected = card == focused
                                    val colors = MaterialTheme.colorScheme
                                    Column(
                                        Modifier.fillMaxWidth().clip(AppShapes.Card)
                                            .background(if (selected) colors.primaryContainer else colors.surface)
                                            .selectable(selected) { focusedAid = download.aid }
                                            .padding(Spacing.md),
                                        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                                    ) {
                                        Text(
                                            maskedTitle(download.title, download.aid, workMode),
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            if (card.isSeries) "共 " + card.members.size + " 话" else download.statusText(),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            VerticalDivider()
                        }
                        LazyColumn(
                            state = if (split) key(focused.row.download.aid) { rememberLazyListState() } else listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = Spacing.lg,
                                top = Spacing.sm,
                                end = Spacing.lg,
                                bottom = Spacing.md + Sizes.TouchTarget + Spacing.sm +
                                    LocalBottomBarOverlap.current,
                            ),
                            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            items(
                                count = (shown.size + columns - 1) / columns,
                                key = { row -> shown[row * columns].row.download.aid },
                            ) { row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                                ) {
                                    for (column in 0 until columns) {
                                        val index = row * columns + column
                                        if (index >= shown.size) {
                                            Spacer(Modifier.weight(1f))
                                            continue
                                        }
                                        val card = shown[index]
                                        key(card.row.download.aid) {
                                            if (card.isSeries) {
                                                val sid = card.row.download.aid
                                                val memberAids = card.members.map { it.download.aid }
                                                val allSelected = memberAids.isNotEmpty() &&
                                                    memberAids.all { it in state.selected }
                                                val expanded = if (split) sid !in collapsedSeries else sid in expandedSeries && !state.selecting

                                                SeriesDownloadCard(
                                                    item = card.row.download,
                                                    members = card.members,
                                                    totalPages = card.totalPages,
                                                    category = card.row.category,
                                                    imgDomains = imgDomains,
                                                    selecting = state.selecting,
                                                    selected = allSelected,
                                                    expanded = expanded,
                                                    favorite = sid in favorites,
                                                    onCardClick = {
                                                        menuOpen = false
                                                        if (state.selecting) {
                                                            viewModel.toggleSelectionMany(memberAids)
                                                        } else if (split) {
                                                            collapsedSeries = if (sid in collapsedSeries) {
                                                                collapsedSeries - sid
                                                            } else {
                                                                collapsedSeries + sid
                                                            }
                                                        } else {
                                                            expandedSeries = if (sid in expandedSeries) {
                                                                expandedSeries - sid
                                                            } else {
                                                                expandedSeries + sid
                                                            }
                                                        }
                                                    },
                                                    onStartSeries = {
                                                        startDownload { viewModel.startMany(memberAids) }
                                                    },
                                                    onPauseSeries = { viewModel.pauseMany(memberAids) },
                                                    onDeleteSeries = {
                                                        pendingDelete = PendingDelete(
                                                            aids = memberAids,
                                                            seriesAid = sid,
                                                            seriesTitle = card.row.download.title,
                                                        )
                                                    },
                                                    onStartChapter = { aid ->
                                                        startDownload { viewModel.start(aid) }
                                                    },
                                                    onPauseChapter = viewModel::pause,
                                                    onDeleteChapter = { aid ->
                                                        pendingDelete = PendingDelete(aids = listOf(aid))
                                                    },
                                                    onOpenDetail = { coverRect ->
                                                        menuOpen = false
                                                        flight.takeCoverOff(
                                                            coverRect,
                                                            coverUrl(card.row.download.cover, imgDomains),
                                                            sid,
                                                        )
                                                        onOpenDetail(sid)
                                                    },
                                                    modifier = Modifier.weight(1f).animateItem(),
                                                )
                                            } else {
                                                val download = card.row.download
                                                DownloadRow(
                                                    item = download,
                                                    category = card.row.category,
                                                    imgDomains = imgDomains,
                                                    selecting = state.selecting,
                                                    selected = download.aid in state.selected,
                                                    favorite = download.aid in favorites,
                                                    modifier = Modifier.weight(1f).animateItem(),
                                                    onClick = { coverRect ->
                                                        menuOpen = false
                                                        if (state.selecting) {
                                                            viewModel.toggleSelection(download.aid)
                                                        } else {
                                                            flight.takeCoverOff(
                                                                coverRect,
                                                                coverUrl(download.cover, imgDomains),
                                                                download.aid,
                                                            )
                                                            onOpenDetail(download.aid)
                                                        }
                                                    },
                                                    onStart = { startDownload { viewModel.start(download.aid) } },
                                                    onPause = { viewModel.pause(download.aid) },
                                                    onDelete = {
                                                        pendingDelete = PendingDelete(aids = listOf(download.aid))
                                                    },
                                                    onRead = {},
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (showMenu) {
                QueueActionsMenu(
                    expanded = menuOpen,
                    onExpandedChange = { menuOpen = it },
                    allRunning = allRunning,
                    onToggleQueue = {
                        if (allRunning) viewModel.pauseAll() else startDownload(viewModel::startAll)
                    },
                    onSelectMode = {
                        menuOpen = false
                        viewModel.setSelecting(true)
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(
                            end = Spacing.lg,
                            bottom = Spacing.md + LocalBottomBarOverlap.current,
                        ),
                )
            }

            if (state.selecting) {
                DownloadSelectionActions(
                    selectedCount = state.selectedCount,
                    startableCount = state.startableCount,
                    onStart = { startDownload(viewModel::startSelected) },
                    onDelete = { pendingDelete = PendingDelete(aids = state.selected.toList()) },
                    modifier = Modifier.align(Alignment.BottomEnd),
                )
            }
        }
    }

    pendingDelete?.let { pending ->
        DeleteDialog(
            aids = pending.aids,
            items = state.queue.map { it.download },
            seriesAid = pending.seriesAid,
            seriesTitle = pending.seriesTitle,
            onConfirm = {
                viewModel.removeMany(pending.aids)
                pendingDelete = null
                notify(
                    if (pending.seriesTitle != null) "已删除合集的 ${pending.aids.size} 话下载"
                    else "已删除 ${pending.aids.size} 本的下载",
                )
            },
            onDismiss = { pendingDelete = null },
        )
    }
}

/**
 * 下载页的合集卡：头部与单本 [DownloadRow] 同形状（开始 / 暂停 + 删除），
 * 点击整卡原地展开组内各话列表以单独控制或跳转合集详情。
 */
@Composable
private fun SeriesDownloadCard(
    item: DownloadEntity,
    members: List<QueueRow>,
    totalPages: Int,
    category: String?,
    imgDomains: List<String>,
    selecting: Boolean,
    selected: Boolean,
    expanded: Boolean,
    favorite: Boolean,
    onCardClick: () -> Unit,
    onStartSeries: () -> Unit,
    onPauseSeries: () -> Unit,
    onDeleteSeries: () -> Unit,
    onStartChapter: (Long) -> Unit,
    onPauseChapter: (Long) -> Unit,
    onDeleteChapter: (Long) -> Unit,
    onOpenDetail: (Rect?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val orderedMembers = remember(members) {
        members.map { it.download }.sortedWith(compareBy({ it.chapterIdx }, { it.aid }))
    }
    val summary = remember(orderedMembers) { seriesQueueSummary(orderedMembers) }
    val subtitles = remember(orderedMembers, item.title) {
        chapterSubtitles(orderedMembers.associate { it.aid to it.title }, item.title)
    }
    val workMode = LocalWorkMode.current
    val failedOnly = summary.failedCount > 0 && !summary.hasActive
    val sizeCaption = remember(item.bytes, totalPages) {
        if (item.bytes > 0L) formatBytes(item.bytes) else "≈${formatBytes(estimatedBytes(totalPages))}"
    }
    var coverRect by remember { mutableStateOf<Rect?>(null) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(Motion.settleSize),
        shape = AppShapes.Card,
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AppShapes.Card)
                    .clickable(onClick = onCardClick),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                    verticalAlignment = Alignment.Top,
                ) {
                    AlbumCover(
                        coverUrl = coverUrl(item.cover, imgDomains),
                        albumId = item.aid,
                        iconSize = Sizes.IconRow,
                        selected = if (selecting) selected else null,
                        badgeSize = Sizes.BadgeList,
                        favorite = favorite,
                        topEnd = category?.takeIf { it.isNotBlank() },
                        bottomStartText = sizeCaption,
                        modifier = Modifier
                            .width(Sizes.ThumbRowTall)
                            .aspectRatio(Sizes.CoverAspect)
                            .onGloballyPositioned { coverRect = it.boundsInWindow() },
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(top = Spacing.sm, bottom = Spacing.sm, end = Spacing.md),
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        Text(
                            text = maskedTitle(item.title, item.aid, workMode),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            minLines = 2,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = summary.icon(),
                                contentDescription = null,
                                tint = if (failedOnly) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier
                                    .padding(end = Spacing.xs)
                                    .size(Sizes.IconInline),
                            )
                            Text(
                                text = summary.text,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (failedOnly) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (!selecting) {
                                Icon(
                                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    contentDescription = if (expanded) "收起章节" else "展开章节",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .padding(start = Spacing.xs)
                                        .size(Sizes.IconInline),
                                )
                            }
                        }

                        if (!selecting) {
                            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                RowActionButton(
                                    text = if (summary.hasActive) "暂停" else "开始",
                                    onClick = if (summary.hasActive) onPauseSeries else onStartSeries,
                                    modifier = Modifier.weight(1f),
                                    primary = true,
                                    icon = if (summary.hasActive) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                )
                                RowActionButton(
                                    text = "删除",
                                    onClick = onDeleteSeries,
                                    modifier = Modifier.weight(1f),
                                    icon = Icons.Outlined.DeleteOutline,
                                )
                            }
                        }
                    }
                }

                // 收起态把正在下载那一话的进度铺在卡片底边；展开后由各话子行各自展示
                if (!expanded) {
                    summary.running?.let { running ->
                        LinearProgressIndicator(
                            progress = { running.progress },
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

            if (expanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                orderedMembers.forEach { chapter ->
                    key(chapter.aid) {
                        SeriesChapterQueueRow(
                            item = chapter,
                            subtitle = subtitles[chapter.aid].orEmpty(),
                            onStart = { onStartChapter(chapter.aid) },
                            onPause = { onPauseChapter(chapter.aid) },
                            onDelete = { onDeleteChapter(chapter.aid) },
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenDetail(coverRect) }
                        .heightIn(min = Sizes.TouchTarget)
                        .padding(horizontal = Spacing.lg),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "查看合集详情",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(Sizes.IconRow),
                    )
                }
            }
        }
    }
}

/** 合集卡展开后的单话队列子行：话序、副标题、状态进度与单话开始/暂停/删除。 */
@Composable
private fun SeriesChapterQueueRow(
    item: DownloadEntity,
    subtitle: String,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onDelete: () -> Unit,
) {
    val active = item.status.canPause
    val failed = item.status == DownloadStatus.FAILED
    val workMode = LocalWorkMode.current
    val heading = buildString {
        append(chapterLabel(item.chapterIdx))
        if (subtitle.isNotBlank()) {
            append(" · ")
            append(maskedTitle(subtitle, item.aid, workMode))
        }
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Sizes.ListRowMin)
                .padding(start = Spacing.lg, end = Spacing.xs, top = Spacing.xs, bottom = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(Spacing.hairline),
            ) {
                Text(
                    text = heading,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = item.statusIcon(),
                        contentDescription = null,
                        tint = if (failed) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(Sizes.IconInline),
                    )
                    Text(
                        text = item.statusText(),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (failed) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            IconButton(onClick = if (active) onPause else onStart) {
                Icon(
                    imageVector = if (active) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (active) "暂停" else "开始",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(Sizes.IconRow),
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "删除",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(Sizes.IconRow),
                )
            }
        }

        if (item.status == DownloadStatus.RUNNING ||
            (item.status == DownloadStatus.PAUSED && item.doneCount > 0)
        ) {
            LinearProgressIndicator(
                progress = { item.progress },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(Sizes.ProgressSlot),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                trackColor = MaterialTheme.colorScheme.outlineVariant,
            )
        }
    }
}

private fun SeriesQueueSummary.icon(): ImageVector = when {
    running != null -> Icons.Outlined.Downloading
    queuedCount > 0 -> Icons.Outlined.HourglassEmpty
    failedCount > 0 -> Icons.Outlined.ErrorOutline
    else -> Icons.Outlined.Schedule
}

@Composable
private fun DeleteDialog(
    aids: List<Long>,
    items: List<DownloadEntity>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    seriesAid: Long = 0L,
    seriesTitle: String? = null,
) {
    val titles = aids.mapNotNull { aid -> items.firstOrNull { it.aid == aid }?.title }
    val mode = LocalWorkMode.current

    AppDialog(
        onDismissRequest = onDismiss,
        title = when {
            seriesTitle != null -> "删除合集的 ${aids.size} 话下载？"
            aids.size == 1 -> "删除这条下载？"
            else -> "删除这 ${aids.size} 条？"
        },
        confirmText = "删除",
        destructive = true,
        onConfirm = onConfirm,
        dismissText = "取消",
        onDismiss = onDismiss,
    ) {
        Text(
            text = when {
                seriesTitle != null ->
                    "将删除《${maskedTitle(seriesTitle, seriesAid, mode)}》下这 ${aids.size} 话任务及已下载页图。"

                aids.size == 1 && titles.size == 1 ->
                    "将移出《${maskedTitle(titles.first(), aids.first(), mode)}》并删除已下载页图。"

                else -> "将移出选中任务并删除已下载页图。"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private data class PendingDelete(
    val aids: List<Long>,
    val seriesAid: Long = 0L,
    val seriesTitle: String? = null,
)

private const val SERIES_CARD = -1L

private data class QueueCard(
    val row: QueueRow,
    val members: List<QueueRow>,
    val isSeries: Boolean,
    val totalPages: Int,
)

private fun queueCards(queue: List<QueueRow>): List<QueueCard> =
    groupBySeries(queue, { it.download.aid }, { it.download.seriesId }).map { group ->
        when (group) {
            is SeriesGroup.Single -> QueueCard(
                row = group.row,
                members = listOf(group.row),
                isSeries = false,
                totalPages = group.row.download.pageCount,
            )

            is SeriesGroup.Series -> {
                val first = group.rows.first()
                QueueCard(
                    row = first.copy(
                        download = first.download.copy(
                            aid = group.key,
                            title = first.seriesTitle ?: first.download.title,
                            cover = first.seriesCover ?: first.download.cover,
                            doneCount = 0,
                            pageCount = group.rows.size,
                            bytes = group.rows.sumOf { it.download.bytes },
                            seriesId = SERIES_CARD,
                        ),
                    ),
                    members = group.rows,
                    isSeries = true,
                    totalPages = group.rows.sumOf { it.download.pageCount },
                )
            }
        }
    }
