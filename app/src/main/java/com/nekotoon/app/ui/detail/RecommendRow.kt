package com.nekotoon.app.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.ui.common.AlbumCard
import com.nekotoon.app.ui.common.SectionTitle
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

/**
 * 详情页推荐区块：标题 + 一排自由横滑的作品卡。
 * 三块共用：看过这本的人也看了 / 相似标签推荐 / 热门推荐。
 * 封面和标题在 [AlbumCard] 内部过工作场合模式门禁。
 */
@Composable
fun RecommendRow(
    title: String,
    icon: ImageVector,
    albums: List<AlbumBrief>,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        SectionTitle(
            icon = icon,
            text = title,
            modifier = Modifier.padding(horizontal = Spacing.lg),
        )

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = Spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            items(albums, key = { it.id }) { album ->
                AlbumCard(
                    album = album,
                    imgDomains = imgDomains,
                    onClick = { onAlbumClick(album) },
                    pagesAtTopEnd = true,
                    compact = true,
                    modifier = Modifier.width(Sizes.CardRow),
                )
            }
        }
    }
}
