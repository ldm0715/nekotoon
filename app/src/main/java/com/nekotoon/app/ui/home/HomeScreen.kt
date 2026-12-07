package com.nekotoon.app.ui.home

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
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.di.AppContainer
import com.nekotoon.app.ui.browse.BrowseScreen
import com.nekotoon.app.ui.browse.BrowseViewModel
import com.nekotoon.app.ui.common.FloatingTopBarScaffold
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.next
import com.nekotoon.app.ui.common.rememberTabPager
import com.nekotoon.app.ui.ranking.RankingScreen
import com.nekotoon.app.ui.ranking.RankingViewModel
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
 * 首页：悬浮玻璃顶栏（推荐 / 分类 / 排行 + 显示级别键）与三页 HorizontalPager。
 */
@Composable
fun HomeScreen(
    container: AppContainer,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    @Suppress("UNUSED_PARAMETER") onSearchClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tabPager = rememberTabPager(HomeTab.entries.size)
    var pendingCateId by remember { mutableStateOf<Int?>(null) }
    val workMode = LocalWorkMode.current
    val scope = rememberCoroutineScope()

    FloatingTopBarScaffold(
        topBarHeight = Spacing.sm + Sizes.TouchTarget + Spacing.xs,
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
}
