package com.wnacgreader.app.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wnacgreader.app.data.api.dto.AlbumBrief
import com.wnacgreader.app.di.AppContainer
import com.wnacgreader.app.ui.browse.BrowseScreen
import com.wnacgreader.app.ui.browse.BrowseViewModel
import com.wnacgreader.app.ui.common.BarButton
import com.wnacgreader.app.ui.common.switchTo
import com.wnacgreader.app.ui.ranking.RankingScreen
import com.wnacgreader.app.ui.ranking.RankingViewModel

private enum class HomeTab(val label: String) {
    RECOMMEND("推荐"),
    CATEGORY("分类"),
    RANKING("排行"),
}

/**
 * 首页：顶部固定搜索栏 + 三个 tab。
 *
 * 搜索栏是**假的输入框**（点了跳转到搜索页）而不是内联搜索 ——
 * 搜索页有联想词和结果列表，塞进首页会把三个 tab 都挤没。
 */
@Composable
fun HomeScreen(
    container: AppContainer,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    onSearchClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 存序号而不是枚举本身 —— 免得依赖 rememberSaveable 对 enum 的打包行为
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }

    /**
     * 三个内部 tab 用**禁用了拖拽的 pager**，不是裸 `when`。
     *
     * ## 为什么不能用裸 `when`
     *
     * `when` 切走时会把整棵子树销毁，而且**外层没有任何 `SaveableStateProvider`
     * 接着它** —— 「保存 → 恢复」这条路压根不存在，所以翻到第 5 页、切走再切回来
     * 必然回到顶部。pager 会给每一页套上这个 provider，而
     * `rememberLazyGridState` / `rememberLazyListState` 本来就是 `rememberSaveable` 的。
     *
     * ## ⚠️ 恢复的前提
     *
     * 要求**每一页的滚动 state 都在任何提前返回之前无条件声明**。
     * `RecommendPane` 的 list state 早先声明在 `else ->` 分支里，正好踩了这个坑
     * （表现就是"推荐切走再回来回到顶部"），已经提到函数顶部了。
     *
     * ## `visited` 门禁 + 全部常驻
     *
     * 三页都常驻组合（`beyondViewportPageCount` 给满），位置和状态由 `remember`
     * 的原生语义保住，不经过任何隐式恢复。
     *
     * 但没访问过的页只渲染空 `Box` —— 否则 `BrowseViewModel` / `RankingViewModel`
     * 会在**启动时**就被创建、各发一次请求。这个项目的接口是限流敏感的
     * （见 `docs/rate-limit.md`），不能让中间页白白初始化。
     *
     * ## 为什么不能是可拖拽的 pager
     *
     * 那会和外层（底部 tab）的 pager **抢横向手势**，结果是「在正文区域横滑
     * 永远切不了底部 tab」—— 正好毁掉外层那个改造的主诉求。
     * `userScrollEnabled = false` 让这一层不消费横向拖拽，只保留程序化切换的滑动动画。
     */
    val innerPager = rememberPagerState(pageCount = { HomeTab.entries.size })

    // 初值取 tabIndex（`rememberSaveable` 已经把它恢复了），所以进程被杀后重建
    // 也能直接落到正确的那一页，不会白屏。
    val visited = remember { mutableStateListOf(tabIndex) }

    LaunchedEffect(tabIndex) {
        // 先登记再切：目标页要在动画开始前就组合好，否则顿挫会落在动画中途
        if (tabIndex !in visited) visited += tabIndex
        innerPager.switchTo(tabIndex)
    }

    // 「更多」跳过来时要选中的分类。用 null 表示没有待处理项，
    // 分类 id 从 0 起，所以不能用 0 当哨兵
    var pendingCateId by remember { mutableStateOf<Int?>(null) }

    Column(modifier.fillMaxSize()) {
        SearchEntry(onClick = onSearchClick)

        // PrimaryTabRow 而不是已废弃的 TabRow。
        // ⚠️ `divider = {}` 不能省：这两个 API 默认都会在 tab 条底部画一条
        // **通栏 HorizontalDivider**，横穿整个屏幕宽度，看起来就是一条
        // 跟选中项无关的下划线。去掉之后 tab 条直接浮在页面底色上。
        PrimaryTabRow(selectedTabIndex = tabIndex, divider = {}) {
            HomeTab.entries.forEachIndexed { index, item ->
                Tab(
                    selected = tabIndex == index,
                    onClick = { tabIndex = index },
                    text = { Text(item.label) },
                    // ⚠️ 这两个必须显式传。`PrimaryTabRow` 的默认内容色 token 是
                    // `Primary`，而 `Tab` 的 `unselectedContentColor` 默认**等于**
                    // `selectedContentColor` —— 不传的话三个标签全是主色，分不出选中的是哪个。
                    selectedContentColor = MaterialTheme.colorScheme.primary,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        HorizontalPager(
            state = innerPager,
            userScrollEnabled = false,
            beyondViewportPageCount = HomeTab.entries.size - 1,
            key = { HomeTab.entries[it].name },
            modifier = Modifier.weight(1f),
        ) { page ->
            if (page !in visited) {
                // 没访问过：不组合内容 = 不创建 ViewModel = 不发请求
                Box(Modifier.fillMaxSize())
                return@HorizontalPager
            }
            when (HomeTab.entries[page]) {
                // 每个 tab 的 ViewModel 只在**首次切到**时创建，之后随 Activity 复用，
                // 切回来不重新请求。
                HomeTab.RECOMMEND -> RecommendPane(
                    viewModel = viewModel(factory = HomeViewModel.factory(container.browseRepo)),
                    imgDomains = imgDomains,
                    onAlbumClick = onAlbumClick,
                    onMore = { section ->
                        pendingCateId = section.cate_id
                        tabIndex = HomeTab.CATEGORY.ordinal
                    },
                )

                HomeTab.CATEGORY -> {
                    val browseViewModel: BrowseViewModel =
                        viewModel(factory = BrowseViewModel.factory(container))
                    // 从「更多」跳进来时把分类选上；VM 是懒创建的，所以不能直接在外面设。
                    // 这一页是在 pager 滑过来的过程中才进入组合的，所以 pendingCateId
                    // 一定还没被消费掉。
                    LaunchedEffect(pendingCateId) {
                        pendingCateId?.let {
                            browseViewModel.selectCate(it)
                            pendingCateId = null
                        }
                    }
                    BrowseScreen(
                        viewModel = browseViewModel,
                        imgDomains = imgDomains,
                        onAlbumClick = onAlbumClick,
                    )
                }

                HomeTab.RANKING -> RankingScreen(
                    viewModel = viewModel(factory = RankingViewModel.factory(container)),
                    imgDomains = imgDomains,
                    onAlbumClick = onAlbumClick,
                )
            }
        }
    }
}

@Composable
private fun SearchEntry(onClick: () -> Unit) {
    BarButton(
        label = "搜索作品",
        onClick = onClick,
        leadingIcon = Icons.Filled.Search,
    )
}
