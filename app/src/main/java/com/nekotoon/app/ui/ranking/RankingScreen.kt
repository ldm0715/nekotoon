package com.nekotoon.app.ui.ranking

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.api.dto.RankingType
import com.nekotoon.app.ui.common.AlbumListPane
import com.nekotoon.app.ui.common.EmptyBox
import com.nekotoon.app.ui.common.ListToolbar
import com.nekotoon.app.ui.common.LocalTopBarOverlap
import com.nekotoon.app.ui.common.ToolbarFilter

internal val TYPE_LABELS = mapOf(
    RankingType.DAY to "日榜",
    RankingType.WEEK to "周榜",
    RankingType.MONTH to "月榜",
    RankingType.YEAR to "年榜",
    RankingType.ALL to "总榜",
)

/**
 * 首页「排行」tab。
 *
 * 五个榜单**收进左上角的筛选按钮**，点开是底部弹层（见 [RankingBoardSheet]）——
 * 原来那排 `FilterChip` 横占一整行，把首屏内容压下去一大截。
 * 右边对称地放视图切换键。
 *
 * ⚠️ [RankingType.WEEK] 是**默认榜**（见 `RankingViewModel` 的初值），
 * 所以 `filterActive == false` 的含义是「停在默认榜」，**不是**「还没选」。
 */
@Composable
fun RankingScreen(
    viewModel: RankingViewModel,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    modifier: Modifier = Modifier,
) {
    val type by viewModel.type.collectAsStateWithLifecycle()
    val page by viewModel.pager.state.collectAsStateWithLifecycle()
    val viewMode by viewModel.viewMode.collectAsStateWithLifecycle()

    var sheetOpen by rememberSaveable { mutableStateOf(false) }

    // fillMaxSize + weight(1f)：Column 给非 weight 子项的是完整入站高度约束，
    // 不加 weight 的话 `AlbumListPane` 里的 fillMaxSize 列表会拿满全屏高，
    // 底部被工具条顶出屏幕（同 `ShelfScreen` 里那条注释）。
    Column(modifier.fillMaxSize().padding(top = LocalTopBarOverlap.current)) {
        ListToolbar(
            viewMode = viewMode,
            onViewModeChange = viewModel::setViewMode,
            // 不带前置图标：「周榜」两个字已经说清楚了，再加个图形是噪声
            filters = listOf(
                ToolbarFilter(
                    label = TYPE_LABELS[type] ?: type.value,
                    active = type != RankingType.WEEK,
                    onClick = { sheetOpen = true },
                ),
            ),
        )
        AlbumListPane(
            page = page,
            imgDomains = imgDomains,
            onAlbumClick = onAlbumClick,
            onRetry = viewModel.pager::retry,
            onLoadMore = viewModel.pager::loadMore,
            onRefresh = viewModel.pager::pullRefresh,
            viewMode = viewMode,
            emptyContent = {
                EmptyBox(
                    icon = Icons.Outlined.Inbox,
                    title = "榜单暂时没有内容",
                    description = "换个榜单看看。",
                )
            },
            onAddDownload = viewModel::addToQueue,
            onAddFavorite = viewModel::addFavorite,
            onRemoveFavorite = viewModel::removeFavorite,
            modifier = Modifier.weight(1f),
        )
    }

    if (sheetOpen) {
        RankingBoardSheet(
            selected = type,
            onDismiss = { sheetOpen = false },
            onSelect = {
                viewModel.selectType(it)
                sheetOpen = false
            },
        )
    }
}
