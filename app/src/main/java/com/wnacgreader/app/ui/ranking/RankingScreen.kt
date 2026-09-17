package com.wnacgreader.app.ui.ranking

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.data.api.dto.AlbumBrief
import com.wnacgreader.app.data.api.dto.RankingType
import com.wnacgreader.app.ui.common.AlbumListPane

private val TYPE_LABELS = mapOf(
    RankingType.DAY to "日榜",
    RankingType.WEEK to "周榜",
    RankingType.MONTH to "月榜",
    RankingType.YEAR to "年榜",
    RankingType.ALL to "总榜",
)

@Composable
fun RankingScreen(
    viewModel: RankingViewModel,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    modifier: Modifier = Modifier,
) {
    val type by viewModel.type.collectAsStateWithLifecycle()
    val page by viewModel.pager.state.collectAsStateWithLifecycle()

    Column(modifier) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(RankingType.entries.toList(), key = { it.name }) { item ->
                FilterChip(
                    selected = type == item,
                    onClick = { viewModel.selectType(item) },
                    label = { Text(TYPE_LABELS[item] ?: item.value) },
                )
            }
        }
        AlbumListPane(
            page = page,
            imgDomains = imgDomains,
            onAlbumClick = onAlbumClick,
            onRetry = viewModel.pager::retry,
            onLoadMore = viewModel.pager::loadMore,
            onRefresh = viewModel.pager::pullRefresh,
            emptyText = "榜单暂时没有内容",
        )
    }
}
