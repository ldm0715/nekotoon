package com.nekotoon.app.ui.common

import androidx.compose.runtime.mutableIntStateOf
import com.nekotoon.app.ui.theme.tabletLayout
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import com.nekotoon.app.data.api.coverUrl
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

/** 列表视图的加载更多阈值：距末尾还剩这么多条时触发。 */
private const val LOAD_MORE_THRESHOLD = 5

/**
 * 作品列表行：左侧 3:4 出血缩略图，右侧三段式信息区（标题、属性胶囊、图标指标与日期），
 * 进度条铺在底边；操作收进长按菜单 [AlbumContextMenu]。
 */
@Composable
fun AlbumRow(
    album: AlbumBrief,
    imgDomains: List<String>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** 结构化元信息；null 或空时回落到 [defaultAlbumRowMeta]。 */
    meta: AlbumRowMeta? = null,
    /** 阅读进度 0f..1f。非 null 时横铺在卡片底边（从封面右缘起）。 */
    progress: Float? = null,
    /** 是否显示封面右下角的收藏角标。 */
    showFavoriteBadge: Boolean = true,
    /** 多选态：null 表示不在多选态；true / false 表示选中 / 未选中。 */
    selected: Boolean? = null,
    /** 长按菜单动作；null 或无可用项时不挂长按。多选态下自动禁用。 */
    menuActions: AlbumMenuActions? = null,
    /** 点击时封面要不要起飞（书架点击进阅读器传 false）。 */
    clickMorph: Boolean = true,
) {
    val resolvedMeta = remember(meta, album) {
        meta?.takeUnless { it.isEmpty } ?: defaultAlbumRowMeta(album)
    }

    val shape = AppShapes.Card
    val ids = LocalLibraryIds.current
    val favorite = album.id in ids.favorites
    val canOpenMenu = selected == null && menuActions?.hasAnyFor(album, favorite) == true

    var coverRect by remember { mutableStateOf<Rect?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var menuAnchor by remember { mutableStateOf(IntOffset.Zero) }
    val pressPoint = remember { PressPoint() }
    val flight = LocalMorphFlight.current

    LaunchedEffect(selected) { if (selected != null) menuOpen = false }

    Box(modifier = modifier) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .then(if (canOpenMenu) Modifier.trackPressPoint(pressPoint) else Modifier)
                .combinedClickable(
                    onClick = {
                        if (clickMorph) {
                            flight.takeCoverOff(coverRect, coverUrl(album.cover, imgDomains), album.id)
                        }
                        onClick()
                    },
                    onLongClickLabel = if (canOpenMenu) LONG_CLICK_LABEL else null,
                    onLongClick = if (canOpenMenu) {
                        {
                            menuAnchor = pressPoint.offset.round()
                            menuOpen = true
                        }
                    } else {
                        null
                    },
                ),
            shape = shape,
            color = if (selected == true || (selected == null && LocalSelectedAlbum.current == album.id)) {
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
                        coverUrl = coverUrl(album.cover, imgDomains),
                        albumId = album.id,
                        iconSize = Sizes.IconRow,
                        favorite = showFavoriteBadge && favorite,
                        cached = album.id in ids.cached,
                        queued = album.id in ids.queued,
                        badgeSize = Sizes.BadgeList,
                        selected = selected,
                        hasMtr = album.has_mtr,
                        hasMcolor = album.has_mcolor,
                        aiPosition = AiBadgePosition.TOP_START,
                        modifier = Modifier
                            .width(Sizes.ThumbRowTall)
                            .aspectRatio(Sizes.CoverAspect)
                            .onGloballyPositioned { coverRect = it.boundsInWindow() },
                    )

                    AlbumRowBody(
                        title = maskedTitle(album.title, album.id, LocalWorkMode.current),
                        meta = resolvedMeta,
                        modifier = Modifier.weight(1f),
                    )
                    if (tabletLayout && selected == null && menuActions?.onOpenDetail != null) {
                        TextButton(onClick = { menuActions.onOpenDetail.invoke(album) }) { Text("详情") }
                    }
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

        if (menuActions != null) {
            AnchoredMenuBox(menuAnchor) {
                AlbumContextMenu(
                    album = album,
                    expanded = menuOpen,
                    actions = menuActions,
                    onDismiss = { menuOpen = false },
                    onBeforeOpenDetail = {
                        flight.takeCoverOff(coverRect, coverUrl(album.cover, imgDomains), album.id)
                    },
                )
            }
        }
    }
}

/**
 * 相册列表。和 [AlbumGrid] 一一对应，按可用宽度自适应单列 / 双列。
 */
@Composable
fun AlbumList(
    albums: List<AlbumBrief>,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    header: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    onLoadMore: (() -> Unit)? = null,
    loadMoreKey: Any? = null,
    /** 每行的结构化元信息；返回 null 或空时回落到 [defaultAlbumRowMeta]。 */
    metaOf: (AlbumBrief) -> AlbumRowMeta? = { null },
    progressOf: (AlbumBrief) -> Float? = { null },
    showFavoriteBadge: Boolean = true,
    selectedOf: (AlbumBrief) -> Boolean? = { null },
    menuActions: AlbumMenuActions? = null,
    entryBatch: Int = 0,
    clickMorph: Boolean = true,
) {
    val batch = rememberEntryBatch(entryBatch, albums)
    val entering by remember(batch.timeline) { derivedStateOf { batch.timeline.value < 1f } }
    val liftPx = with(LocalDensity.current) { Motion.EntryStagger.Lift.toPx() }

    if (onLoadMore != null) {
        val shouldLoadMore by remember {
            derivedStateOf {
                val last = state.layoutInfo.visibleItemsInfo.lastOrNull()?.index
                    ?: return@derivedStateOf false
                last >= state.layoutInfo.totalItemsCount - LOAD_MORE_THRESHOLD
            }
        }
        LaunchedEffect(state, loadMoreKey) {
            snapshotFlow { shouldLoadMore }.collect { if (it) onLoadMore() }
        }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val columns = listColumns(maxWidth)
        if (tabletLayout) {
            // 在网格重新测量前记下首个条目，避免分栏切换后同一行号指向另一批作品。
            var previousColumns by remember(state) { mutableIntStateOf(columns) }
            val anchor = remember(state, columns) {
                val headerRows = if (header == null) 0 else 1
                val row = state.firstVisibleItemIndex - headerRows
                if (previousColumns == columns || row < 0) null
                else (headerRows + row * previousColumns / columns) to state.firstVisibleItemScrollOffset
            }
            LaunchedEffect(state, columns) {
                previousColumns = columns
                anchor?.let { (index, offset) -> state.requestScrollToItem(index, offset) }
            }
        }
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = Spacing.lg,
                top = Spacing.sm,
                end = Spacing.lg,
                bottom = Spacing.lg + LocalBottomBarOverlap.current,
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            if (header != null) {
                item { header() }
            }
            items(
                count = (albums.size + columns - 1) / columns,
                key = { row -> albums[row * columns].id },
            ) { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    for (column in 0 until columns) {
                        val index = row * columns + column
                        if (index >= albums.size) {
                            Spacer(Modifier.weight(1f))
                            continue
                        }
                        val album = albums[index]
                        key(album.id) {
                            val fresh = remember(album.id, batch) { batch.isFresh(album.id) }
                            AlbumRow(
                                album = album,
                                imgDomains = imgDomains,
                                onClick = { onAlbumClick(album) },
                                meta = metaOf(album),
                                progress = progressOf(album),
                                showFavoriteBadge = showFavoriteBadge,
                                selected = selectedOf(album),
                                menuActions = menuActions,
                                clickMorph = clickMorph,
                                modifier = Modifier.weight(1f).then(
                                    if (fresh && entering) {
                                        val r = if (batch.whole) row else 0
                                        Modifier.entryFloat(batch.timeline, r, liftPx)
                                    } else {
                                        Modifier
                                    },
                                ),
                            )
                        }
                    }
                }
            }
            if (footer != null) {
                item {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { footer() }
                }
            }
        }
    }
}
