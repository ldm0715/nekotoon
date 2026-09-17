package com.wnacgreader.app.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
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
    val tab = HomeTab.entries[tabIndex]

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

        when (tab) {
            // 每个 tab 的 ViewModel 只在首次进入时创建，之后随 NavBackStackEntry 复用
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
                    viewModel(factory = BrowseViewModel.factory(container.browseRepo))
                // 从「更多」跳进来时把分类选上；VM 是懒创建的，所以不能直接在外面设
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
                viewModel = viewModel(factory = RankingViewModel.factory(container.browseRepo)),
                imgDomains = imgDomains,
                onAlbumClick = onAlbumClick,
            )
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
