package com.nekotoon.app.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.di.AppContainer
import com.nekotoon.app.ui.browse.BrowseScreen
import com.nekotoon.app.ui.browse.BrowseViewModel
import com.nekotoon.app.ui.common.FloatingTopBarScaffold
import com.nekotoon.app.ui.common.ListTopConnection
import com.nekotoon.app.ui.common.LocalListTopConnection
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.next
import com.nekotoon.app.ui.common.rememberTabPager
import com.nekotoon.app.ui.ranking.RankingScreen
import com.nekotoon.app.ui.ranking.RankingViewModel
import com.nekotoon.app.ui.theme.LocalUiStyle
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.isClean
import kotlinx.coroutines.launch

private enum class HomeTab(val label: String) {
    RECOMMEND("推荐"),
    CATEGORY("分类"),
    RANKING("排行"),
}

/** 表头的 tab 文字。提在文件级，免得每次重组都 `map` 一份新列表 —— 那会换掉
 *  `PrimaryTabRow` 内容 lambda 的身份、逼它重新 subcompose。 */
private val HOME_TAB_LABELS = HomeTab.entries.map { it.label }

/**
 * 首页：顶部表头（搜索 + 三个 tab）+ 三个 tab 的 pager。
 *
 * 搜索栏是**假的输入框**（点了跳转到搜索页）而不是内联搜索 ——
 * 搜索页有联想词和结果列表，塞进首页会把三个 tab 都挤没。
 *
 * ## 表头随滚动收起
 *
 * 表头本身在 [HomeHeader] 里，这里只负责建 `behavior`、把它挂到滚动上。
 *
 * ⚠️ pager 上**只有 M3 那一个连接**（收起量完全由它累加，**不自研增量记账** ——
 * 参照实现 `AVBox/` 自研过两轮、两轮装机 bug）。`topConnection` 不能挂在这里：
 * 它必须在每个 pane 的 `PullToRefreshBox` **内容**上，比下拉刷新更深，才收得到那段余量。
 * 下发走 [LocalListTopConnection]，理由见那个 CompositionLocal 的说明。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    container: AppContainer,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    onSearchClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    /**
     * 三个内部 tab 用 **pager** 而不是裸 `when`，而且**这一层就是可滑的那一层**。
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
     * ## 手势归属（2026-09-18 反转）
     *
     * 横滑**只切这一层** —— 底部四个大 tab 那个 pager 是 `userScrollEnabled = false`。
     * 和 tab-pager 改造那一版正好相反：那时外层可滑、这一层
     * `userScrollEnabled = false`（因为可滑的嵌套 pager 会抢走外层的手势）。
     *
     * ## `visited` 门禁
     *
     * 三页全部常驻组合（`beyondViewportPageCount` 给满），位置和状态由 `remember`
     * 的原生语义保住，不经过任何隐式恢复。
     *
     * 但没访问过的页只渲染空 `Box` —— 否则 `BrowseViewModel` / `RankingViewModel`
     * 会在**启动时**就被创建、各发一次请求。这个项目的接口是限流敏感的
     * （见 `docs/rate-limit.md`），不能让中间页白白初始化。
     *
     * 门禁的登记时机和「点跨页 tab 时中间页只是路过」那个坑，都在
     * [`TabPager`] 的 KDoc 里 —— 两个页面共用同一套。
     */
    val tabPager = rememberTabPager(HomeTab.entries.size)

    // 「更多」跳过来时要选中的分类。用 null 表示没有待处理项，
    // 分类 id 从 0 起，所以不能用 0 当哨兵
    var pendingCateId by remember { mutableStateOf<Int?>(null) }

    // 头部那枚显示级别切换键。写回 DataStore 走 `rememberCoroutineScope` ——
    // 与 `AppNavHost` 里首启向导那条写入同一个做法（首页是常驻 tab，作用域不会中途死）。
    val workMode = LocalWorkMode.current
    val scope = rememberCoroutineScope()

    // M3 的滚动记账 + 「列表到底了」的两条信号。见函数头的说明。
    val behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val topConnection = rememberHeaderTopConnection(behavior)
    val listTop = remember(behavior, topConnection) {
        ListTopConnection(
            nestedScroll = topConnection,
            // 程序性复位（换分类 / 点「更多」跳分类）**一帧滚动位移都不产生**，
            // 位移钩子没有东西可收 —— 那一路只能靠位置主动报一声。见 LocalListTopConnection。
            onAtTop = { atTop ->
                if (atTop && behavior.state.heightOffset < 0f) {
                    behavior.state.heightOffset = 0f
                    behavior.state.contentOffset = 0f
                }
            },
        )
    }

    val isClean = LocalUiStyle.current.isClean
    val pagerContent: @Composable (Modifier) -> Unit = { pagerModifier ->
        HorizontalPager(
            state = tabPager.pager,
            userScrollEnabled = true,
            beyondViewportPageCount = HomeTab.entries.size - 1,
            key = { HomeTab.entries[it].name },
            modifier = pagerModifier,
        ) { page ->
            if (page !in tabPager.visited) {
                Box(Modifier.fillMaxSize())
                return@HorizontalPager
            }
            when (HomeTab.entries[page]) {
                HomeTab.RECOMMEND -> RecommendPane(
                    viewModel = viewModel(factory = HomeViewModel.factory(container.browseRepo)),
                    imgDomains = imgDomains,
                    onAlbumClick = onAlbumClick,
                    onMore = { section ->
                        pendingCateId = section.cate_id
                        tabPager.select(HomeTab.CATEGORY.ordinal)
                    },
                )

                HomeTab.CATEGORY -> {
                    val browseViewModel: BrowseViewModel =
                        viewModel(factory = BrowseViewModel.factory(container))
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

    // 三个 pane 都在 HomeScreen 的子树里；简洁档顶栏悬浮并透出下方滚动内容，不折叠。
    CompositionLocalProvider(LocalListTopConnection provides if (isClean) null else listTop) {
        if (isClean) {
            FloatingTopBarScaffold(
                topBarHeight = Spacing.sm + Sizes.TouchTarget + Spacing.xs,
                pauseRecording = { tabPager.pager.isScrollInProgress },
                topBar = {
                    HomeHeader(
                        behavior = behavior,
                        labels = HOME_TAB_LABELS,
                        selectedIndex = tabPager.index,
                        onSelectTab = { tabPager.select(it) },
                        workMode = workMode,
                        onCycleWorkMode = {
                            scope.launch { container.settings.setWorkMode(workMode.next()) }
                        },
                        onSearchClick = onSearchClick,
                    )
                },
                modifier = modifier,
            ) {
                pagerContent(Modifier.fillMaxSize())
            }
        } else {
            Column(modifier.fillMaxSize()) {
                HomeHeader(
                    behavior = behavior,
                    labels = HOME_TAB_LABELS,
                    selectedIndex = tabPager.index,
                    onSelectTab = { tabPager.select(it) },
                    workMode = workMode,
                    onCycleWorkMode = {
                        scope.launch { container.settings.setWorkMode(workMode.next()) }
                    },
                    onSearchClick = onSearchClick,
                )
                pagerContent(
                    Modifier
                        .weight(1f)
                        .nestedScroll(behavior.nestedScrollConnection),
                )
            }
        }
    }
}
