package com.nekotoon.app.ui.common

import com.nekotoon.app.ui.theme.tabletLayout
import androidx.compose.material3.TextButton
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import com.nekotoon.app.data.api.coverUrl
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

internal val LocalSelectedAlbum = compositionLocalOf<Long?> { null }

/**
 * 相册卡片：**出血封面** + 卡片底面的文字区。
 *
 * 标题在**封面下方**，不在封面上。压在图上就得配一层黑渐变才读得出来，
 * 而那一层会把封面底部压暗、把整张卡读成一块暗区。搬下来之后封面就是一张封面，
 * 标题也回到正常的字色。
 *
 * ## 类别和页数在封面上，不在文字区
 *
 * 底部两枚文字胶囊：类别靠左（`未分类` 兜底）、页数靠右（`67P`，`pages > 0` 才出现）。
 * ⚠️ **别把类别加回文字区** —— 同一张卡上把同一件事说两遍。
 *
 * ## 高度恒定
 *
 * 网格项按内容定高，所以「一行标题的卡」不能比「两行标题的卡」矮：标题锁
 * `minLines = 2`，进度条那格**无条件占位**（[Sizes.ProgressSlot]）。
 * 两条缺任何一个，同一行两张卡的底边就会差一截。
 *
 * 标题强制走 [maskedTitle]，封面走 [AlbumCover] —— 两者都不能绕过，
 * 工作场合模式靠它们生效。
 *
 * [onLongClick] 是**按 tab 变意思**的次要动作：书架「收藏」里是"选分组"，
 * 「浏览记录」里是"看详情"（那里点按是直接接着读）。所以无障碍标签取通用的
 * [LONG_CLICK_LABEL] 而不是写死某一个 —— 写死了在另外两个 tab 上就是错的。
 * **不能**在可点击的 `Surface`
 * 外面再套 `combinedClickable` —— 内层 `clickable` 会先吃掉事件。所以这里用的是
 * **没有 `onClick` 的 `Surface`** 自己挂手势，`clip` 必须在 `combinedClickable` 之前
 * （否则方形水波纹会盖在圆角外面，同 `SearchHistoryBlock.HistoryChip`）。
 */
internal const val LONG_CLICK_LABEL = "更多操作"

@Composable
fun AlbumCard(
    album: AlbumBrief,
    imgDomains: List<String>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * 阅读进度 0f..1f。`null` = 不画这一条，但**那一格照样占位** ——
     * 同屏里有的卡有进度、有的没有，不占位就会高矮不一。
     */
    progress: Float? = null,
    /** 已收藏 / 已缓存角标是否显示收藏那一个。见 [AlbumGrid] 的同名参数。 */
    showFavoriteBadge: Boolean = true,
    /** 多选态。`null` = 不在多选态；否则封面左下角出现选中标记。 */
    selected: Boolean? = null,
    /** 自定义长按回调（如缓存页自管菜单），带按压相对坐标。与 [menuActions] 二选一，前者优先。 */
    onLongClickAt: ((IntOffset) -> Unit)? = null,
    /** 长按操作菜单动作；多选态下自动禁用。 */
    menuActions: AlbumMenuActions? = null,
    /** 点击时封面要不要飞（书架点击进阅读器传 false）。 */
    clickMorph: Boolean = true,
    /** 直接走 [onLongClickAt] 时封面要不要飞。 */
    longClickMorph: Boolean = true,
    /** 封面在窗口里的矩形，每次定位后回调。 */
    onCoverRect: (Rect) -> Unit = {},
    /** 封面右上角胶囊：作品类别；传 null 整块不出现。 */
    category: String? = album.category.ifBlank { "未分类" },
    /** 封面左下角胶囊：收藏分组名；null 不画。 */
    groupLabel: String? = null,
    /** 是否显示封面右下角下载角标。 */
    showDownloadBadge: Boolean = true,
    /** 封面左上角胶囊：默认页数/话数。 */
    topStart: String? = pagesLabel(album.pages, album.is_series),
    /** 将页数/话数胶囊挪到封面右上角并隐藏类别胶囊（首页三列与推荐行用）。 */
    pagesAtTopEnd: Boolean = false,
    /** 紧凑模式（首页三列推荐卡）：收小角标、单行居中标题。 */
    compact: Boolean = false,
    /** 标题下方的一行弱色副信息（如书架合集读到第几话）；null 或紧凑模式不显示。 */
    subtitle: String? = null,
) {
    val shape = AppShapes.Card
    val ids = LocalLibraryIds.current
    val favorite = album.id in ids.favorites
    val useMenu = onLongClickAt == null && selected == null && menuActions?.hasAnyFor(album, favorite) == true
    val tracksPress = onLongClickAt != null || useMenu

    var coverRect by remember { mutableStateOf<Rect?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var menuAnchor by remember { mutableStateOf(IntOffset.Zero) }
    val pressPoint = remember { PressPoint() }
    val flight = LocalMorphFlight.current

    LaunchedEffect(selected) { if (selected != null) menuOpen = false }

    val resolvedLongClick: (() -> Unit)? = when {
        onLongClickAt != null -> {
            {
                if (longClickMorph) {
                    flight.takeCoverOff(coverRect, coverUrl(album.cover, imgDomains), album.id)
                }
                onLongClickAt(pressPoint.offset.round())
            }
        }

        useMenu -> {
            {
                menuAnchor = pressPoint.offset.round()
                menuOpen = true
            }
        }

        else -> null
    }

    Box(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .then(if (tracksPress) Modifier.trackPressPoint(pressPoint) else Modifier)
                .combinedClickable(
                    onClick = {
                        if (clickMorph) {
                            flight.takeCoverOff(coverRect, coverUrl(album.cover, imgDomains), album.id)
                        }
                        onClick()
                    },
                    onLongClickLabel = resolvedLongClick?.let { LONG_CLICK_LABEL },
                    onLongClick = resolvedLongClick,
                ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(Sizes.CoverAspect)
                    .clip(shape)
                    .then(
                        if (selected == true || (selected == null && LocalSelectedAlbum.current == album.id)) {
                            Modifier.border(Spacing.hairline, MaterialTheme.colorScheme.primary, shape)
                        } else {
                            Modifier
                        },
                    )
                    .onGloballyPositioned {
                        val rect = it.boundsInWindow()
                        coverRect = rect
                        onCoverRect(rect)
                    },
            ) {
                val pagesIcon = seriesIconOf(album.is_series)
                AlbumCover(
                    coverUrl = coverUrl(album.cover, imgDomains),
                    albumId = album.id,
                    favorite = showFavoriteBadge && favorite,
                    cached = showDownloadBadge && album.id in ids.cached,
                    queued = showDownloadBadge && album.id in ids.queued,
                    badgeSize = if (compact) Sizes.BadgeList else Sizes.BadgeGrid,
                    selected = selected,
                    topStart = if (pagesAtTopEnd) null else topStart,
                    topStartIcon = if (pagesAtTopEnd) null else pagesIcon,
                    topEnd = if (pagesAtTopEnd) topStart else category,
                    topEndIcon = if (pagesAtTopEnd) pagesIcon else null,
                    bottomStartText = groupLabel,
                    hasMtr = album.has_mtr,
                    hasMcolor = album.has_mcolor,
                    aiPosition = if (pagesAtTopEnd) {
                        AiBadgePosition.TOP_START
                    } else {
                        AiBadgePosition.BOTTOM_START
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(Sizes.ProgressSlot),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.Black.copy(alpha = 0.32f),
                        drawStopIndicator = {},
                    )
                }
            }

            Text(
                text = maskedTitle(album.title, album.id, LocalWorkMode.current),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = if (compact) TextAlign.Center else TextAlign.Start,
                minLines = if (compact) 1 else 2,
                maxLines = if (compact) 1 else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.xs + Spacing.hairline),
            )
            if (tabletLayout && selected == null && menuActions?.onOpenDetail != null) {
                TextButton(onClick = { menuActions.onOpenDetail.invoke(album) }) { Text("详情") }
            }
            if (!compact && !subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Spacing.hairline),
                )
            }
        }

        if (menuActions != null && onLongClickAt == null) {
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
 * 相册网格。[onLoadMore] 在接近底部时触发一次，由调用方保证幂等。
 *
 * 列数按**可用宽度**自适应（`GridCells.Adaptive(Sizes.GridCardMin)`），不按窗口分档 ——
 * 页面边距用 [Spacing.lg]，列间距 [Spacing.md]。
 * 这两个值跟首页推荐流的横向卡片行**必须一致**，否则同一张封面在两个 tab 上
 * 会一边胖一边瘦。
 *
 * [state] 默认内部自己 remember。**由调用方传入的唯一场景是网格/列表视图切换** ——
 * state 挂在父组件上才不会被子组件换掉时销毁，滚动位置才保得住（见 `AlbumListPane`）。
 */
@Composable
fun AlbumGrid(
    albums: List<AlbumBrief>,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
    header: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    onLoadMore: (() -> Unit)? = null,
    /**
     * 「到底了」布尔量之外，让加载触发**重新评估一次**的信号。
     *
     * ⚠️ 那个触发是**边沿触发**：到底 → 加载一页 → 用户还停在底部、布尔量仍是 true，
     * 于是不再发 —— 卡在那一页。筛选后一页只补进几条命中时必现（分页列表通用）。
     * 传「已加载到第几页」这类每次请求都会变的 key，追加完成后再评估一次即可。
     * 默认 `null` 不影响书架。
     */
    loadMoreKey: Any? = null,
    /**
     * 每张卡片的阅读进度 0f..1f。默认 null → 不画条（槽位照样占）。
     *
     * 只有书架传它 —— 「读到哪儿了」是书架才有的信息。
     */
    progressOf: (AlbumBrief) -> Float? = { null },
    /**
     * 每张卡片左下角的**收藏分组名**。默认 null → 不画。
     *
     * 只有书架「收藏」列会传 —— 分组信息挂在收藏上，别的列表没有。
     */
    groupOf: (AlbumBrief) -> String? = { null },
    /**
     * 是否显示封面右上角那个 ♥ 角标（⬇ 角标不受它管，恒定显示）。
     *
     * 书架「收藏」tab 传 `false` —— 那一列每一本都是收藏过的，再给每张封面挂一个 ♥
     * 是纯噪声。其余调用点保持默认。
     */
    showFavoriteBadge: Boolean = true,
    /** 多选态。**`null` = 不在多选态**；否则每张卡片封面左上角出现一个勾选框。 */
    selectedOf: (AlbumBrief) -> Boolean? = { null },
    /** 长按卡片弹出的操作菜单动作。null 时不挂长按；多选态下自动禁用。 */
    menuActions: AlbumMenuActions? = null,
    /**
     * 入场批次。值一变就是「整批换新」，这一批按行错峰浮入一次 ——
     * 见 [AlbumsPageState.entryBatch]。
     *
     * 默认 `0` 只服务书架：那一列的数据在 Room Flow 上、没有「换条件」这回事，
     * 于是首次进页整批铺开一次，之后新增的条目各自浮入。
     */
    entryBatch: Int = 0,
    /** 点击时封面要不要飞。**书架那几列要传 `false`** —— 见 `AlbumCard` 的同名参数。 */
    clickMorph: Boolean = true,
    /** 标题下方的一行弱色副信息（书架网格合集显示读到第几话用）。 */
    subtitleOf: (AlbumBrief) -> String? = { null },
) {
    val gridState = state

    val batch = rememberEntryBatch(entryBatch, albums)
    // 只在播的这段时间里挂图层，播完就摘掉 —— 常态下每张卡少一层。
    val entering by remember(batch.timeline) { derivedStateOf { batch.timeline.value < 1f } }
    val liftPx = with(LocalDensity.current) { Motion.EntryStagger.Lift.toPx() }

    if (onLoadMore != null) {
        val shouldLoadMore by remember {
            derivedStateOf {
                val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: return@derivedStateOf false
                // 提前两屏左右开始取下一页。列数是自适应的（运行时才知道），
                // 这里用固定条数 —— 它只影响「提前多久取」，取早取晚都不出错。
                last >= gridState.layoutInfo.totalItemsCount - 6
            }
        }
        LaunchedEffect(gridState, loadMoreKey) {
            snapshotFlow { shouldLoadMore }.collect { if (it) onLoadMore() }
        }
    }

    LazyVerticalGrid(
        // 按**可用宽度**排，不跟导航分档 —— 见 [Sizes.GridCardMin]。
        columns = GridCells.Adaptive(Sizes.GridCardMin),
        state = gridState,
        modifier = modifier.fillMaxSize(),
        // 上边 8 而不是 16：工具条那一排自己下面已经留了 8dp，合起来才是
        // chip 与第一张卡片之间那 16dp（见 `ListToolbar` 的「上下留白是两边分着给的」）。
        // 底部再加一层底栏浮层压住的高度（二级页里是 0）。
        contentPadding = PaddingValues(
            start = Spacing.lg,
            top = Spacing.sm,
            end = Spacing.lg,
            bottom = Spacing.lg + LocalBottomBarOverlap.current,
        ),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        if (header != null) {
            item(span = { GridItemSpan(maxLineSpan) }) { header() }
        }
        itemsIndexed(albums, key = { _, album -> album.id }) { index, album ->
            // ⚠️ 必须包 `remember`：`isFresh` 会往记账里加一笔，每次重组都调等于
            // 把「新来的」判成「见过的」，谁都不播。项滚出屏幕再被组合回来时这里重跑，
            // 读到的正是「已经播过」—— 于是不重播。
            //
            // ⚠️ key 里必须带 `batch`（= 这一批）。只按 id 记的话，整批换新时视口内
            // 那些项会被记成「新的」，而加载更多时 Compose 按 key 复用它们、
            // `remember` 不重跑 —— 屏幕上的老项会跟着新一页一起再浮一遍。
            val fresh = remember(album.id, batch) { batch.isFresh(album.id) }
            AlbumCard(
                album = album,
                imgDomains = imgDomains,
                onClick = { onAlbumClick(album) },
                progress = progressOf(album),
                groupLabel = groupOf(album),
                subtitle = subtitleOf(album),
                showFavoriteBadge = showFavoriteBadge,
                selected = selectedOf(album),
                menuActions = menuActions,
                clickMorph = clickMorph,
                // 条件性地**加修饰符**，不是条件性地生效 —— 不播的时候整层都不挂。
                // 追加的那几项拿到行号 0（不错峰，一起浮入）。
                modifier = if (fresh && entering) {
                    // 列数是运行时才知道的，这里按两列近似 —— 错峰只是浮入的顺序，
                    // 不精确不影响任何功能。
                    val row = if (batch.whole) index / 2 else 0
                    Modifier.entryFloat(batch.timeline, row, liftPx)
                } else {
                    Modifier
                },
            )
        }
        if (footer != null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { footer() }
            }
        }
    }
}
