package com.wnacgreader.app.ui.common

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.wnacgreader.app.data.api.dto.AlbumBrief

/**
 * 分页相册列表的统一三态（加载中 / 出错 / 有内容）+ **下拉刷新**。
 * 分类、排行、搜索三处共用。
 *
 * 下拉指示器绑的是 [AlbumsPageState.refreshing]，不是 `loading` ——
 * 首屏加载和换条件也会走 loading，那时候转圈的应该是页面中央的 LoadingBox，
 * 顶上一个转圈的下拉头会很怪。
 *
 * 三态都包了 [PullableState] —— **加载失败的时候恰恰最想下拉重试**，
 * 早先只有列表能拉，接口一挂下拉就整个失效。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumListPane(
    page: AlbumsPageState,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    emptyText: String = "没有内容",
) {
    PullToRefreshBox(
        isRefreshing = page.refreshing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxWidth(),
    ) {
        when {
            page.error != null && page.albums.isEmpty() -> PullableState {
                ErrorBox(page.error, onRetry = onRetry, modifier = Modifier.fillMaxWidth())
            }

            page.albums.isEmpty() && !page.loadedOnce -> PullableState {
                LoadingBox(Modifier.fillMaxWidth())
            }

            page.albums.isEmpty() -> PullableState {
                EmptyBox(emptyText, Modifier.fillMaxWidth())
            }

            else -> AlbumGrid(
                albums = page.albums,
                imgDomains = imgDomains,
                onAlbumClick = onAlbumClick,
                onLoadMore = onLoadMore,
                footer = { LoadMoreRow(page.loading, page.hasMore) },
            )
        }
    }
}
