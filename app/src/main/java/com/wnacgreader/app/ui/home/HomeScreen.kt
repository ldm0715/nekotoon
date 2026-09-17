package com.wnacgreader.app.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wnacgreader.app.data.api.dto.AlbumBrief
import com.wnacgreader.app.di.AppContainer
import com.wnacgreader.app.ui.browse.BrowseScreen
import com.wnacgreader.app.ui.browse.BrowseViewModel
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

        TabRow(selectedTabIndex = tabIndex) {
            HomeTab.entries.forEachIndexed { index, item ->
                Tab(
                    selected = tabIndex == index,
                    onClick = { tabIndex = index },
                    text = { Text(item.label) },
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
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        shape = MaterialTheme.shapes.extraSmall,
        // 白底胶囊压在灰底页面上 —— 这套主题里卡片色是 surfaceContainerLow
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "搜索作品",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}
