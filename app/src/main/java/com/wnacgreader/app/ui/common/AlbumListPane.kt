package com.wnacgreader.app.ui.common

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.wnacgreader.app.data.api.dto.AlbumBrief

/** 分页相册列表的统一三态（加载中 / 出错 / 有内容）。搜索、排行共用。 */
@Composable
fun AlbumListPane(
    page: AlbumsPageState,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
    emptyText: String = "没有内容",
) {
    when {
        page.error != null && page.albums.isEmpty() ->
            ErrorBox(page.error, onRetry = onRetry, modifier = modifier.fillMaxWidth())

        page.albums.isEmpty() && !page.loadedOnce -> LoadingBox(modifier.fillMaxWidth())

        page.albums.isEmpty() -> EmptyBox(emptyText, modifier.fillMaxWidth())

        else -> AlbumGrid(
            albums = page.albums,
            imgDomains = imgDomains,
            onAlbumClick = onAlbumClick,
            onLoadMore = onLoadMore,
            modifier = modifier,
            footer = { LoadMoreRow(page.loading, page.hasMore) },
        )
    }
}
