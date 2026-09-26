package com.nekotoon.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material3.ExperimentalMaterial3Api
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
import com.nekotoon.app.ui.common.AlbumCarousel
import com.nekotoon.app.ui.common.PillButton
import com.nekotoon.app.ui.common.Emphasis
import com.nekotoon.app.ui.common.EmptyBox
import com.nekotoon.app.ui.common.ErrorBox
import com.nekotoon.app.ui.common.LoadingBox
import com.nekotoon.app.ui.common.LocalBottomBarOverlap
import com.nekotoon.app.ui.common.LocalListTopConnection
import com.nekotoon.app.ui.common.PullableState
import com.nekotoon.app.ui.common.SectionHeader
import com.nekotoon.app.ui.common.SecondaryButton
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * 首页「推荐」tab —— `act=home` 返回的分组，每组一条**3D 轮播**的作品行。
 *
 * ## 为什么是轮播
 *
 * 原来是 `LazyRow` 排一排 140dp 的小卡，一屏露 2.5 张。换成轮播之后同一时刻只有一张卡
 * 完整可读，两侧各露 15% 的边缘 —— 「还能往左右滑」这件事仍然一眼可见，但作品的封面
 * 从缩略图变成了主视觉。
 *
 * 取舍要说清楚：**信息密度是下降的**。一屏从「三四个分组的标题 + 十来张缩略图」
 * 变成「两组完整轮播」。这是刻意的，但它是这一版最容易想反悔的地方 ——
 * 要调回去先把卡片改小（见 [AlbumCarousel] 的窥视比例），别把轮播换成横向行。
 *
 * ## 横滑手势的隔离在 [AlbumCarousel] 里
 *
 * 首页的页内 tab 是全 App 唯一接横向手势的 `HorizontalPager`
 * （底部四个大 tab 那个是 `userScrollEnabled = false`）。横向子块默认走**嵌套滚动**，
 * 滚到头之后把用剩的位移传给外层 —— 表现是「滑到头，页面自己翻到了分类」。
 * 这一层不再自己挂 `isolateHorizontalScroll()`：它现在是 [AlbumCarousel] 的组成部分，
 * 换任何横向组件都得带上，放在调用点就是每次都要记得写。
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
                // 下标进 key：两个同分类同标题的区块（服务端下发的配置里可以有）
                // 会让 key 撞上，症状与 `AlbumsPager` 那条一样是整个页面崩掉。
                itemsIndexed(
                    items = state.sections,
                    key = { index, section -> "$index-${section.cate_id}-${section.title}" },
                ) { _, section ->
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
                //
                // ⚠️ 不再需要 `contentPadding` 去消掉右侧内边距：`SectionHeader` 自带左右
                // 16dp，胶囊的右缘自然落在页面的 16dp 竖线上。
                PillButton(
                    text = "更多",
                    icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    onClick = onMore,
                    height = Sizes.ChipSmall,
                )
            },
        )

        // 标题与卡片之间 12dp。原来是 4dp（跟着旧网格的 `vertical = xs` 走的），
        // 用 4dp 会把标题压得贴在卡片上、读起来像卡片的附注。
        //
        // 不再传 `contentPadding` / `horizontalArrangement` —— 轮播自己那套
        // （左右各露多少、卡间距多少）是组件内部的形状，不属于调用方。
        AlbumCarousel(
            items = section.items,
            imgDomains = imgDomains,
            onAlbumClick = onAlbumClick,
            modifier = Modifier.padding(top = Spacing.md),
        )
    }
}
