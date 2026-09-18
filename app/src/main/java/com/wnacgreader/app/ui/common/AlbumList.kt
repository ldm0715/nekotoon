package com.wnacgreader.app.ui.common

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wnacgreader.app.data.api.coverUrl
import com.wnacgreader.app.data.api.dto.AlbumBrief
import com.wnacgreader.app.ui.theme.AppShapes
import com.wnacgreader.app.ui.theme.Spacing

/** 缩略图宽度。56dp 是和书架「缓存下载」行对齐的既有尺寸。 */
private val THUMB_WIDTH = 56.dp

/** 排名数字的最小占位宽度。用 `defaultMinSize` 而不是固定宽度 —— 大字体下不会把数字裁掉。 */
private val RANK_MIN_WIDTH = 24.dp

/**
 * 列表视图的加载更多阈值：距末尾还剩这么多条时触发。
 *
 * 和 [AlbumGrid] 的 `columns * 2` 不是一回事 —— 列表没有列数，硬套会算出 6 条。
 */
private const val LOAD_MORE_THRESHOLD = 5

/**
 * 作品列表行 —— 网格卡片的信息量出口。
 *
 * 网格卡片塞不下 `pages` / `comments` / `time`，排行接口多给的 `favs` / `rank`
 * 更是从来没露过面。这一行把它们都摊开：
 *
 * ```
 * ┌────┬──────────────────────────────────────┐
 * │  1 │ ▣  标题（最多两行）                    │
 * │    │    同人誌／漢化                        │
 * │    │    24P · 3 评论 · 收藏 2734 · 2024-09-17│
 * └────┴──────────────────────────────────────┘
 * ```
 *
 * 标题强制走 [maskedTitle]、封面走 [AlbumCover] —— 和 [AlbumCard] 一样，
 * 两者都绕不过去，工作场合模式靠它们生效。
 *
 * @param rank 左侧的排名数字。只有排行接口会返回（`null` 就不占位）。
 * @param meta 底部那行元信息。**返回 `null` 或空白串都表示「我不提供」**——
 *   两种都回落到 [defaultAlbumMeta]；回落之后仍为空则整行不渲染。
 * @param onLongClick 同 [AlbumCard]：**按 tab 变意思**的次要动作，标签取通用的
 *   [LONG_CLICK_LABEL]。用的是**没有 `onClick` 的 `Surface`** 自己挂
 *   `combinedClickable`，`clip` 必须在它之前。
 */
@Composable
fun AlbumRow(
    album: AlbumBrief,
    imgDomains: List<String>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    rank: Int? = null,
    meta: String? = null,
    onLongClick: (() -> Unit)? = null,
) {
    // ⚠️ 空白串必须先归一化成 `null` 再走 `?:`。
    // `meta ?: defaultAlbumMeta(album)` 是不够的 —— `?:` 只认 `null`，
    // 调用方给 `""` 时会**跳过**默认元信息，直接落进下面的渲染判断里。
    // 书架的进度文案（`metaOf`）在边界上就可能给空串。
    val metaText = meta?.takeIf { it.isNotBlank() } ?: defaultAlbumMeta(album)

    val shape = MaterialTheme.shapes.medium

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .combinedClickable(
                onClick = onClick,
                onLongClickLabel = onLongClick?.let { LONG_CLICK_LABEL },
                onLongClick = onLongClick,
            ),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            // 默认 Top 对齐：文字可能比缩略图高，封面不能被拉长
            verticalAlignment = Alignment.Top,
        ) {
            if (rank != null) {
                Text(
                    text = rank.toString(),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.defaultMinSize(minWidth = RANK_MIN_WIDTH),
                )
            }

            AlbumCover(
                coverUrl = coverUrl(album.cover, imgDomains),
                albumId = album.id,
                // 缩略图只有 56dp，占位图标要跟着缩，否则会顶满整格
                iconSize = 20.dp,
                modifier = Modifier
                    .width(THUMB_WIDTH)
                    .aspectRatio(COVER_ASPECT)
                    .clip(AppShapes.Cover),
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Text(
                    text = maskedTitle(album.title, album.id, LocalWorkMode.current),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = album.category.ifBlank { "未分类" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // 空白时**整个 Text 不渲染** —— 渲染空串仍会吃掉一行高度和内边距。
                // 书架的作品来自本地库，这几个字段一个都没有，一定会走到这一支。
                if (!metaText.isNullOrBlank()) {
                    Text(
                        text = metaText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * 相册列表。和 [AlbumGrid] 一一对应，只是换成一行一条。
 *
 * [onLoadMore] 在接近底部时触发一次，由调用方保证幂等。
 */
@Composable
fun AlbumList(
    albums: List<AlbumBrief>,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    header: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    onLoadMore: (() -> Unit)? = null,
    /**
     * 每行底部小字的取法。
     *
     * **契约：返回 `null` 或空白串都表示「我不提供」**，由 [AlbumRow] 回落到
     * [defaultAlbumMeta]。调用方不用自己判空 —— 但**也别用空白串表示别的意思**，
     * 它和 `null` 是同一个语义。
     */
    metaOf: (AlbumBrief) -> String? = { null },
    /** 长按某一行。只有书架「收藏」tab 用，其余调用点不传即无长按。 */
    onAlbumLongClick: ((AlbumBrief) -> Unit)? = null,
) {
    if (onLoadMore != null) {
        val shouldLoadMore by remember {
            derivedStateOf {
                val last = state.layoutInfo.visibleItemsInfo.lastOrNull()?.index
                    ?: return@derivedStateOf false
                last >= state.layoutInfo.totalItemsCount - LOAD_MORE_THRESHOLD
            }
        }
        LaunchedEffect(state) {
            snapshotFlow { shouldLoadMore }.collect { if (it) onLoadMore() }
        }
    }

    LazyColumn(
        state = state,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        if (header != null) {
            item { header() }
        }
        items(albums, key = { it.id }) { album ->
            AlbumRow(
                album = album,
                imgDomains = imgDomains,
                onClick = { onAlbumClick(album) },
                rank = album.rank,
                meta = metaOf(album),
                // ⚠️ 显式绑 `cb`，理由同 `AlbumGrid`：嵌套的隐式 `it` 会静默指错对象。
                onLongClick = onAlbumLongClick?.let { cb -> { cb(album) } },
            )
        }
        if (footer != null) {
            item {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { footer() }
            }
        }
    }
}

/**
 * 列表行的默认元信息：`24P · 0 评论 · 收藏 2734 · 2024-09-17`。
 *
 * 缺项直接不出现 —— 和 `DetailScreen.detailMeta` 同一条规则。
 * 硬凑成固定几段的话，非排行页每一行都会挂一串「0 评论」这种噪声。
 *
 * ⚠️ **「0」和「没有」是两回事**，这里靠可空类型区分，具体见 `AlbumBrief` 的说明：
 *
 * - `comments` 为 `0` 时**照样显示**「0 评论」—— 那是真实的 0（没人评论）。
 * - `favs` 为 `null` 时**不显示**。分类 / 搜索页拿到的就是 `null`（服务端不返回这个字段），
 *   写成 `?: 0` 会在每一行上陈述一个我们并不掌握的数字。排行页的 `favs` 是真实值，
 *   且榜单作品最低也几百，所以那样兜底**只会在分类页制造一整屏假的「0 收藏」**。
 * - 书架那两页 `comments` 也是 `null`（本地库没有这一列），自然不显示。
 *
 * 字段全空时返回 `null`，由 [AlbumRow] 整行略过。
 */
private fun defaultAlbumMeta(album: AlbumBrief): String? = listOfNotNull(
    "${album.pages}P".takeIf { album.pages > 0 },
    album.comments?.let { "$it 评论" },
    album.favs?.let { "$it 收藏" },
    album.time.takeIf { it.isNotBlank() },
).takeIf { it.isNotEmpty() }?.joinToString(" · ")
