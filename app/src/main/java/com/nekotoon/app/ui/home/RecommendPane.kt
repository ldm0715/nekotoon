package com.nekotoon.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.api.dto.HomeSection
import com.nekotoon.app.ui.common.AlbumCard
import com.nekotoon.app.ui.common.AppPullRefreshIndicator
import com.nekotoon.app.ui.common.ContentRefreshEffect
import com.nekotoon.app.ui.common.Emphasis
import com.nekotoon.app.ui.common.EmptyBox
import com.nekotoon.app.ui.common.ErrorBox
import com.nekotoon.app.ui.common.LoadingBox
import com.nekotoon.app.ui.common.LocalBottomBarOverlap
import com.nekotoon.app.ui.common.LocalListTopConnection
import com.nekotoon.app.ui.common.LocalSelectedAlbum
import com.nekotoon.app.ui.common.LocalTabletHeroHeight
import com.nekotoon.app.ui.common.LocalTopBarOverlap
import com.nekotoon.app.ui.common.PrimaryButton
import com.nekotoon.app.ui.common.PullableState
import com.nekotoon.app.ui.common.SectionHeader
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.tabletLayout
import kotlinx.coroutines.flow.distinctUntilChanged

/** 首页每个分组最多展示的行数。 */
internal const val HOME_SECTION_MAX_ROWS = 2

private const val HOME_MIN_COLUMNS = 3
private const val HOME_MAX_COLUMNS = 5

/**
 * 首页分组网格列数：手机保底 3 列（2x3 = 6 本），宽屏按可用宽度扩展至最多 5 列（2x5 = 10 本）。
 */
internal fun homeGridColumns(availableWidth: Dp): Int =
    ((availableWidth + Spacing.sm) / (Sizes.HomeGridCardMin + Spacing.sm))
        .toInt()
        .coerceIn(HOME_MIN_COLUMNS, HOME_MAX_COLUMNS)

internal fun tabletHomeColumns(availableWidth: Dp): Int =
    ((availableWidth + Spacing.md) / (Sizes.HomeGridCardMin + Spacing.md))
        .toInt().coerceIn(2, 10)

/** 详情展开后网格变窄，保留选中的封面，关闭详情后恢复原顺序。 */
internal fun tabletSectionItems(items: List<AlbumBrief>, columns: Int, selected: Long?): List<AlbumBrief> {
    val capacity = columns * HOME_SECTION_MAX_ROWS
    val visible = items.take(capacity)
    if (selected == null || items.size <= capacity || visible.any { it.id == selected }) return visible
    val anchor = items.firstOrNull { it.id == selected } ?: return visible
    return visible.dropLast(1) + anchor
}

/** 按实际条数与列数计算首页分组网格的行数，避免数据不足时多出整行空白。 */
internal fun homeGridRows(itemCount: Int, columns: Int): Int {
    if (itemCount <= 0 || columns <= 0) return 0
    return ((itemCount + columns - 1) / columns).coerceAtMost(HOME_SECTION_MAX_ROWS)
}

/**
 * 首页「推荐」tab：每个分组以最多两排自适应列数网格展示作品，纵向顺滑浏览。
 * 网格用 Column + Row 手搭而非嵌套 LazyVerticalGrid，避免在 LazyColumn 中获得无限高约束。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecommendPane(
    viewModel: HomeViewModel,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    onMore: (HomeSection) -> Unit,
    modifier: Modifier = Modifier,
    immersive: Boolean = false,
    active: Boolean = true,
    onHeroAtTopChanged: ((Boolean) -> Unit)? = null,
) {
    ContentRefreshEffect(viewModel.contentRefresh, active)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val heroAlbums = remember(immersive, state.sections) {
        if (immersive) selectHomeHeroAlbums(state.sections) else emptyList()
    }
    val hasHero = heroAlbums.isNotEmpty()

    // 声明在分支之外，保证 pager 切换恢复滚动位置时 remember 顺序稳定
    val listState = rememberLazyListState()

    val listTop = LocalListTopConnection.current
    val listModifier =
        if (listTop == null) Modifier else Modifier.nestedScroll(listTop.nestedScroll)
    LaunchedEffect(listTop, listState) {
        if (listTop == null) return@LaunchedEffect
        snapshotFlow {
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
        }.distinctUntilChanged().collect(listTop.onAtTop)
    }

    // 仅在是否还停留在头图区发生翻转时上报一次，避免逐帧触发外层重组
    val topOverlap = LocalTopBarOverlap.current
    val density = LocalDensity.current
    val heroHeight = LocalTabletHeroHeight.current ?: Sizes.ImmersiveHomeHeroHeight
    val heroFadeThresholdPx = remember(density, topOverlap, heroHeight) {
        with(density) { (heroHeight - topOverlap - Spacing.xxl).coerceAtLeast(Spacing.xxl).toPx() }
    }
    LaunchedEffect(listState, hasHero, heroFadeThresholdPx, onHeroAtTopChanged) {
        val cb = onHeroAtTopChanged ?: return@LaunchedEffect
        if (!hasHero) {
            cb(false)
            return@LaunchedEffect
        }
        snapshotFlow {
            listState.firstVisibleItemIndex == 0 &&
                listState.firstVisibleItemScrollOffset < heroFadeThresholdPx
        }.distinctUntilChanged().collect(cb)
    }

    val refreshState = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = viewModel::refresh,
        state = refreshState,
        indicator = {
            AppPullRefreshIndicator(
                state = refreshState,
                isRefreshing = state.refreshing,
                topOffset = topOverlap,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        },
        modifier = modifier.fillMaxSize(),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val tablet = tabletLayout
            val gridWidth = maxWidth - Spacing.lg * 2
            val columns = if (tablet) tabletHomeColumns(gridWidth) else homeGridColumns(gridWidth)
            val capacity = if (tablet) columns * HOME_SECTION_MAX_ROWS else 0
            LaunchedEffect(viewModel, capacity) { viewModel.setTabletCapacity(capacity) }
            val sections = if (tablet) state.tabletSections else state.sections
            when {
                state.error != null && state.sections.isEmpty() -> PullableState(listModifier) {
                    ErrorBox(state.error!!, onRetry = viewModel::load, modifier = Modifier.fillMaxWidth())
                }

                state.sections.isEmpty() && (state.loading || !state.loadedOnce) -> PullableState(listModifier) {
                    LoadingBox(Modifier.fillMaxWidth())
                }

                state.sections.isEmpty() -> PullableState(listModifier) {
                    EmptyBox(
                        icon = Icons.Outlined.CloudOff,
                        title = "首页没有内容",
                        description = "下拉可以刷新。",
                        modifier = Modifier.fillMaxWidth(),
                        action = { PrimaryButton(onClick = viewModel::refresh) { Text("刷新") } },
                    )
                }

                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().then(listModifier),
                    contentPadding = PaddingValues(
                        top = if (hasHero) 0.dp else Spacing.md + LocalTopBarOverlap.current,
                        bottom = Spacing.lg + LocalBottomBarOverlap.current,
                    ),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xl),
                ) {
                    if (hasHero) {
                        item(key = "immersive_home_hero") {
                            ImmersiveHomeHero(
                                albums = heroAlbums,
                                imgDomains = imgDomains,
                                onAlbumClick = onAlbumClick,
                                autoScrollEnabled = active,
                            )
                        }
                    }
                    itemsIndexed(
                        items = sections,
                        key = { index, section -> "$index-${section.cate_id}-${section.title}" },
                    ) { _, section ->
                        SectionGrid(
                            section = section,
                            columns = columns,
                            tablet = tablet,
                            filling = capacity > state.filledCapacity && section.items.size < capacity,
                            imgDomains = imgDomains,
                            onAlbumClick = onAlbumClick,
                            onMore = { onMore(section) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionGrid(
    section: HomeSection,
    columns: Int,
    tablet: Boolean,
    filling: Boolean,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    onMore: () -> Unit,
) {
    Column {
        SectionHeader(
            title = section.title,
            emphasis = Emphasis.STRONG,
            action = {
                Row(
                    modifier = Modifier
                        .clip(AppShapes.Button)
                        .clickable(onClick = onMore)
                        .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "更多",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(Sizes.IconRow),
                    )
                }
            },
        )

        val selected = if (tablet) LocalSelectedAlbum.current else null
        val items = remember(section.items, columns, selected, tablet) {
            if (tablet) tabletSectionItems(section.items, columns, selected) else section.items
        }
        val rows = if (filling) HOME_SECTION_MAX_ROWS else homeGridRows(items.size, columns)
        if (rows == 0) return@Column
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Spacing.sm, start = Spacing.lg, end = Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            repeat(rows) { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    repeat(columns) { column ->
                        val album = items.getOrNull(row * columns + column)
                        if (album != null) {
                            key(album.id) {
                                AlbumCard(
                                    album = album,
                                    imgDomains = imgDomains,
                                    onClick = { onAlbumClick(album) },
                                    pagesAtTopEnd = true,
                                    compact = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        } else if (filling) {
                            // 补齐前预留封面和单行标题的高度，避免下方分类跳动。
                            val titleHeight = with(LocalDensity.current) {
                                MaterialTheme.typography.bodyMedium.lineHeight.toDp()
                            }
                            Spacer(
                                Modifier.weight(1f)
                                    .padding(bottom = titleHeight + Spacing.xs + Spacing.hairline)
                                    .aspectRatio(Sizes.CoverAspect)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, AppShapes.Card),
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}
