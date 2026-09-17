package com.wnacgreader.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.wnacgreader.app.data.api.coverUrl
import com.wnacgreader.app.data.api.dto.AlbumBrief
import com.wnacgreader.app.ui.common.LocalWorkMode
import com.wnacgreader.app.ui.common.imagesSuppressed
import com.wnacgreader.app.ui.common.maskedTitle
import com.wnacgreader.app.ui.common.workSafeImageModel

/** 封面比例。列表页封面基本都是竖版。 */
private const val COVER_ASPECT = 0.72f

/**
 * 默认列数。
 *
 * 三列是实测下来最平衡的：本机屏宽约 395dp，扣掉 10dp 边距 ×2 和 10dp 间距 ×2，
 * 每张卡约 118dp，再去掉 6dp 内边距 ×2，封面约 106dp —— 竖版封面刚好能看清。
 * 四列会掉到 ~80dp，明显糊。
 */
private const val DEFAULT_COLUMNS = 3

/**
 * 相册卡片：白底圆角卡片 + 内嵌封面 + 文字，配合灰底页面形成分组层次。
 *
 * 占位色用 [MaterialTheme.colorScheme.outlineVariant] 而不是 surfaceVariant ——
 * 后者在这套主题里被让给了卡片色（浅色下是白），拿它当占位会看不见。
 */
@Composable
fun AlbumCard(
    album: AlbumBrief,
    imgDomains: List<String>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** 卡片底部那行小字。默认显示类别；书架传「读到 12/67」这类进度文案。 */
    subtitle: String? = null,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(6.dp)) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(COVER_ASPECT)
                    .clip(MaterialTheme.shapes.small),
                color = MaterialTheme.colorScheme.outlineVariant,
            ) {
                if (imagesSuppressed(LocalWorkMode.current)) {
                    // 「不出图」档：显式标出被抑制，免得跟「加载失败」的灰块混淆
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "#${album.id}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    AsyncImage(
                        // cover 的原始域名是 *.wnacg.download（NXDOMAIN），先换域名，
                        // 再按工作场合模式决定原图 / 马赛克
                        model = workSafeImageModel(coverUrl(album.cover, imgDomains)),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Text(
                text = maskedTitle(album.title, album.id, LocalWorkMode.current),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp, start = 2.dp, end = 2.dp),
            )
            // 只留类别（如「同人誌／漢化」）—— 页数这类噪声不放卡片上，
            // 详情页有完整信息
            Text(
                text = subtitle ?: album.category.ifBlank { "未分类" },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp, start = 2.dp, end = 2.dp, bottom = 2.dp),
            )
        }
    }
}

/**
 * 相册网格。[onLoadMore] 在接近底部时触发一次，由调用方保证幂等。
 *
 * 列数见 [DEFAULT_COLUMNS]。注意卡片有 6dp 内边距，封面宽 = 卡片宽 - 12dp，
 * 列数越多内边距占比越高。
 */
@Composable
fun AlbumGrid(
    albums: List<AlbumBrief>,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    modifier: Modifier = Modifier,
    columns: Int = DEFAULT_COLUMNS,
    header: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    onLoadMore: (() -> Unit)? = null,
    /** 每张卡片底部小字的取法。默认 null → 回落到类别，现有调用点行为不变。 */
    subtitleOf: (AlbumBrief) -> String? = { null },
) {
    val gridState = rememberLazyGridState()

    if (onLoadMore != null) {
        val shouldLoadMore by remember {
            derivedStateOf {
                val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: return@derivedStateOf false
                last >= gridState.layoutInfo.totalItemsCount - columns * 2
            }
        }
        LaunchedEffect(gridState) {
            snapshotFlow { shouldLoadMore }.collect { if (it) onLoadMore() }
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        state = gridState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (header != null) {
            item(span = { GridItemSpan(maxLineSpan) }) { header() }
        }
        items(albums, key = { it.id }) { album ->
            AlbumCard(
                album = album,
                imgDomains = imgDomains,
                onClick = { onAlbumClick(album) },
                subtitle = subtitleOf(album),
            )
        }
        if (footer != null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { footer() }
            }
        }
    }
}
