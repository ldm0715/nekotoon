package com.nekotoon.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.api.dto.HomeSection
import com.nekotoon.app.ui.common.AlbumCard
import com.nekotoon.app.ui.common.AppTextButton
import com.nekotoon.app.ui.common.Emphasis
import com.nekotoon.app.ui.common.EmptyBox
import com.nekotoon.app.ui.common.ErrorBox
import com.nekotoon.app.ui.common.LoadingBox
import com.nekotoon.app.ui.common.LocalBottomBarOverlap
import com.nekotoon.app.ui.common.LocalListTopConnection
import com.nekotoon.app.ui.common.PullableState
import com.nekotoon.app.ui.common.SectionHeader
import com.nekotoon.app.ui.common.SecondaryButton
import com.nekotoon.app.ui.common.isolateHorizontalScroll
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import kotlinx.coroutines.flow.distinctUntilChanged

/** 每块横向行显示几张作品卡。 */
private const val ROW_ITEMS = 6

/**
 * 首页「推荐」tab —— `act=home` 返回的分组，每组一条**横向滑动**的作品行。
 *
 * ## 为什么是横向行而不是网格
 *
 * 原来是 2×2 的固定网格：一屏纵向只能放下两组，而每组要占掉整屏高度。
 * 改成横向行之后同一屏能看到三四个分组的标题，扫首页的速度完全不同 ——
 * 横向滚动是**有提示的**（末位那张卡片露一半），纵向不用付这个代价。
 *
 * 实现取 `LazyRow` 而不是 M3 的 `Carousel`：后者在 `material3 1.5.0-alpha`
 * 线上是 `CarouselState` + keyline 那一套很新的 API，而这里要的只是
 * 「一排等宽卡片 + 能横滑」，`LazyRow` 已经够且没有 alpha 风险。
 *
 * ## ⚠️ 必须挂 `isolateHorizontalScroll()`
 *
 * 首页的页内 tab 是全 App 唯一接横向手势的 `HorizontalPager`
 * （底部四个大 tab 那个是 `userScrollEnabled = false`）。横向子块默认会走**嵌套滚动**，
 * 滚到头之后把用剩的位移传给外层 —— 表现是「滑到最后一张，页面自己翻到了分类」。
 * 这一层的 KDoc 里写着「以后任何『横向可滚的子块 + 外层是可滑 pager』的组合都该挂上它」，
 * 这是它的第二个调用点（第一个是书架收藏页的分组条）。
 *
 * ## 卡片宽度
 *
 * `Sizes.CardRow`，一屏露出约 2.5 张。**高度不用给定** —— `AlbumCard` 是
 * 「封面（`aspectRatio(Sizes.CoverAspect)`）+ 固定两行的标题区」，所以每张卡等高。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecommendPane(
    viewModel: HomeViewModel,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    onMore: (HomeSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // ⚠️ **声明在分支之外**。`LazyColumn` 不传 `state` 时会自己 `rememberLazyListState()`，
    // 但那个调用落在下面的 `else ->` 分支里 —— 而外层 pager 切走时这一整页会被销毁，
    // 位置只能靠 `SaveableStateHolder` 恢复，那条路要求所有 `remember*`
    // 每次组合都以相同顺序执行。放在这里就没有这个前提了。
    val listState = rememberLazyListState()

    /**
     * 首页表头要的信号。见 `ui/common/ListTopConnection.kt`。
     *
     * - 连接**必须挂在 `PullToRefreshBox` 的内容这一层**：挂在更外面收不到，
     *   PTR 在 `distanceFraction < 1` 时把下拉余量整个吃掉。
     * - 位置上报是为了**程序性复位**（换条件之后列表瞬间回顶，一帧位移都不产生）。
     */
    val listTop = LocalListTopConnection.current
    val listModifier =
        if (listTop == null) Modifier else Modifier.nestedScroll(listTop.nestedScroll)
    LaunchedEffect(listTop, listState) {
        if (listTop == null) return@LaunchedEffect
        snapshotFlow {
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
        }.distinctUntilChanged().collect(listTop.onAtTop)
    }

    PullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = viewModel::refresh,
        modifier = modifier.fillMaxSize(),
    ) {
        when {
            state.error != null && state.sections.isEmpty() -> PullableState(listModifier) {
                ErrorBox(state.error!!, onRetry = viewModel::load, modifier = Modifier.fillMaxWidth())
            }

            state.sections.isEmpty() && !state.loadedOnce -> PullableState(listModifier) {
                LoadingBox(Modifier.fillMaxWidth())
            }

            state.sections.isEmpty() -> PullableState(listModifier) {
                EmptyBox(
                    icon = Icons.Outlined.CloudOff,
                    title = "首页没有内容",
                    description = "下拉可以刷新。",
                    modifier = Modifier.fillMaxWidth(),
                    // 描边而不是实心：下拉刷新是同一件事的主路径，这颗只是给它一个看得见的位置
                    action = { SecondaryButton(onClick = viewModel::refresh) { Text("刷新") } },
                )
            }

            else -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().then(listModifier),
                // 顶部 16dp：tab 条的指示器就画在它自己那 48dp 的**下边缘**上，
                // 内容贴着它起头（原来 8dp）会像从 tab 缝里挤出来的。
                // 底部再加一层底栏浮层压住的高度（二级页里是 0）。
                contentPadding = PaddingValues(
                    top = Spacing.lg,
                    bottom = Spacing.lg + LocalBottomBarOverlap.current,
                ),
                verticalArrangement = Arrangement.spacedBy(Spacing.xl),
            ) {
                items(state.sections, key = { "${it.cate_id}-${it.title}" }) { section ->
                    SectionRow(
                        section = section,
                        imgDomains = imgDomains,
                        onAlbumClick = onAlbumClick,
                        onMore = { onMore(section) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionRow(
    section: HomeSection,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    onMore: () -> Unit,
) {
    Column {
        SectionHeader(
            title = section.title,
            emphasis = Emphasis.STRONG,
            action = {
                // 跳到「分类」tab 并选中这一组对应的分类（HomeSection 自带 cate_id）。
                //
                // ⚠️ 入口只有这一个。曾经在横向行的**末位**放过一张「查看更多」卡片，
                // 两个问题让它退回来了：
                // 1. 它的点击要用 M3 的 `Surface(onClick = …)` 重载时**要点两次**才触发
                //    （换成 `clip().clickable()` 之后好了，但下面第 2 条仍然成立）。
                // 2. 发现性反而更差 —— 得先横滑 6 张才看得到，而这里一步可达。
                //
                // 尾部的箭头是**纯提示**：这个按钮不是展开，是跳走 ——
                // 光一个「更多」，用户不知道点下去是就地展开还是换页。
                AppTextButton(
                    onClick = onMore,
                    // ⚠️ 右边那 12dp 必须去掉。`SectionHeader` 本身已经左右各 16dp，
                    // 再叠一层按钮内边距，箭头的右缘会落在距屏幕 28dp 处 ——
                    // 比下面卡片行的 16dp 多缩进一圈，看着就是不贴边。
                    // 左边保留：那块是文字，本来就该离图标/文字有呼吸。
                    contentPadding = PaddingValues(start = Spacing.md, end = 0.dp),
                ) {
                    Text("更多")
                    Spacer(Modifier.width(Spacing.xs))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(Sizes.IconInline),
                    )
                }
            },
        )

        LazyRow(
            modifier = Modifier
                // 标题与卡片之间 12dp。原来是 4dp（跟着旧网格的 `vertical = xs` 走的），
                // 换成横向行之后 4dp 会把标题压得贴在卡片上、读起来像卡片的附注。
                .padding(top = Spacing.md)
                .isolateHorizontalScroll(),
            // 左右边距与 SectionHeader 自带的 Spacing.lg 对齐，首卡与标题左边缘齐平。
            contentPadding = PaddingValues(horizontal = Spacing.lg),
            // Spacing.sm 与 AlbumGrid 的 horizontalArrangement 同一个值 ——
            // 两处不一致的话，首页的作品卡会比分类页的胖一圈或瘦一圈。
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            // 数量不足 ROW_ITEMS 时**不补占位** —— 横向行按内容排布，
            // （原来的网格必须补 Spacer(weight(1f))，否则最后一行会被拉变形，这里没有这个问题。）
            items(section.items.take(ROW_ITEMS), key = { it.id }) { album ->
                AlbumCard(
                    album = album,
                    imgDomains = imgDomains,
                    onClick = { onAlbumClick(album) },
                    modifier = Modifier.width(Sizes.CardRow),
                )
            }
        }
    }
}
