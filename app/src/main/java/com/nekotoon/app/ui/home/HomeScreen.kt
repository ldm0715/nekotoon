package com.nekotoon.app.ui.home

import com.nekotoon.app.ui.theme.tabletLayout
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.di.AppContainer
import com.nekotoon.app.ui.browse.BrowseScreen
import com.nekotoon.app.ui.browse.BrowseViewModel
import com.nekotoon.app.ui.common.ContentRefreshEffect
import com.nekotoon.app.ui.common.FloatingTopBarScaffold
import com.nekotoon.app.ui.common.LocalActiveTab
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.next
import com.nekotoon.app.ui.common.rememberTabPager
import com.nekotoon.app.ui.ranking.RankingScreen
import com.nekotoon.app.ui.ranking.RankingViewModel
import com.nekotoon.app.ui.theme.LocalImmersiveView
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import kotlinx.coroutines.launch

private enum class HomeTab(val label: String) {
    RECOMMEND("推荐"),
    CATEGORY("分类"),
    RANKING("排行"),
}

private val HOME_TAB_LABELS = HomeTab.entries.map { it.label }

/**
 * 首页的三个标签共享一个顶栏，平板固定显示。
 */
@Composable
fun HomeScreen(
    container: AppContainer,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    onOpenAiCenter: () -> Unit,
    hasUnreadNotice: Boolean = false,
    modifier: Modifier = Modifier,
    topInset: Dp = 0.dp,
) {
    val tabPager = rememberTabPager(HomeTab.entries.size)
    var pendingCateId by remember { mutableStateOf<Int?>(null) }
    var heroAtTop by remember { mutableStateOf(false) }
    val workMode = LocalWorkMode.current
    val immersive = LocalImmersiveView.current
    val homeActive = LocalActiveTab.current
    val scope = rememberCoroutineScope()

    val isRecommend = tabPager.index == HomeTab.RECOMMEND.ordinal
    val hideTopScrim = immersive && isRecommend && heroAtTop
    val scrimAlpha by animateFloatAsState(
        targetValue = if (hideTopScrim) 0f else 1f,
        animationSpec = Motion.fade(Motion.Duration.Medium),
        label = "homeTopScrimAlpha",
    )

    FloatingTopBarScaffold(
        topBarHeight = Spacing.sm + Sizes.TouchTarget + Spacing.xs,
        topInset = topInset,
        immersive = immersive,
        scrimAlpha = scrimAlpha,
        // 分类和排行的筛选按钮紧邻顶栏，渐变只在推荐页延伸到头图。
        tabletScrimExtension = if (isRecommend) Spacing.section else 0.dp,
        pauseRecording = { tabPager.pager.isScrollInProgress },
        topBar = {
            HomeHeader(
                labels = HOME_TAB_LABELS,
                selectedIndex = tabPager.index,
                onSelectTab = { tabPager.select(it) },
                workMode = workMode,
                onCycleWorkMode = {
                    scope.launch { container.settings.setWorkMode(workMode.next()) }
                },
                onOpenAiCenter = onOpenAiCenter,
                hasUnreadNotice = hasUnreadNotice,
                floatingGlass = immersive && !tabletLayout,
            )
        },
        modifier = modifier,
    ) {
        HorizontalPager(
            state = tabPager.pager,
            userScrollEnabled = true,
            beyondViewportPageCount = HomeTab.entries.size - 1,
            key = { HomeTab.entries[it].name },
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            if (page !in tabPager.visited) {
                Box(Modifier.fillMaxSize())
                return@HorizontalPager
            }
            when (HomeTab.entries[page]) {
                HomeTab.RECOMMEND -> RecommendPane(
                    viewModel = viewModel(factory = HomeViewModel.factory(container)),
                    imgDomains = imgDomains,
                    onAlbumClick = onAlbumClick,
                    onMore = { section ->
                        pendingCateId = section.cate_id
                        tabPager.select(HomeTab.CATEGORY.ordinal)
                    },
                    immersive = immersive,
                    active = homeActive && isRecommend,
                    onHeroAtTopChanged = { heroAtTop = it },
                )

                HomeTab.CATEGORY -> {
                    val browseViewModel: BrowseViewModel =
                        viewModel(factory = BrowseViewModel.factory(container))
                    ContentRefreshEffect(browseViewModel.contentRefresh, homeActive && tabPager.index == page)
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

                HomeTab.RANKING -> {
                    val rankingViewModel: RankingViewModel =
                        viewModel(factory = RankingViewModel.factory(container))
                    ContentRefreshEffect(rankingViewModel.contentRefresh, homeActive && tabPager.index == page)
                    RankingScreen(
                        viewModel = rankingViewModel,
                        imgDomains = imgDomains,
                        onAlbumClick = onAlbumClick,
                    )
                }
            }
        }
    }
}
