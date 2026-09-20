package com.wnacgreader.app.ui.common

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wnacgreader.app.data.api.coverUrl
import com.wnacgreader.app.data.api.dto.AlbumBrief
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 封面比例。列表页封面基本都是竖版。
 *
 * **四处**封面（网格卡片 / 列表行缩略图 / 详情页 / 书架下载行）都用它，
 * 所以不再是 `private` —— 各写一个字面量迟早会漂。
 * `ZoomablePage` 在拿不到图片尺寸时也回落到同一个值。
 */
internal const val COVER_ASPECT = 0.72f

/**
 * **横向行**里缩略图的宽度：文字列只有「标题 + 一两行小字」时用这一档。
 *
 * 曾经是 56dp —— 比它右边承载的三行文字还矮，看着像装饰而不是封面。
 * 72dp 配 [COVER_ASPECT] 得到 100dp 高：比三行文字（约 88dp）略高，
 * 封面是这一行的主体，同时一屏还能看到 4~5 条。
 *
 * 目前只有 `AlbumRow`（列表视图）在用 —— 它右边是「标题 / 类别 / 元信息」三行小字。
 *
 * ⚠️ 文字列里**多了按钮行**的话用 [THUMB_WIDTH_TALL]，别用这个。
 *
 * 这条常量该怎么定：**封面高度跟着右边那一列的内容走**，目标是两者大致等高 ——
 * 不是「所有缩略图统一一个数」。
 */
internal val THUMB_WIDTH = 72.dp

/**
 * 文字列里**多一行操作按钮**时用的缩略图宽度。
 *
 * 比 [THUMB_WIDTH] 大一档是有意的：右边那一列多了一对 40dp 的按钮，
 * 加起来约 124dp，72dp 的封面只有 100dp 高 —— 封面反而比右边矮一截，
 * 一眼看过去「信息比图重」，封面像贴上去的小图标。
 *
 * 88dp 配 [COVER_ASPECT] 得到 122dp，两边基本等高。
 *
 * ⚠️ 定这个值的依据是「右边那一列多高」，不是「哪个页面专用」——
 * 下载页的 `DownloadRow` 和书架的 `CachedTab` 列表行现在是同一个形状，所以共用。
 * 哪天某一列的内容变了（多一样东西、少一样东西），这个值要跟着重新算，别照抄。
 */
internal val THUMB_WIDTH_TALL = 88.dp

/**
 * 默认列数。
 *
 * 三列是实测下来最平衡的。以本机屏宽约 395dp 算：
 * 扣掉页面边距 16dp ×2 和列间距 8dp ×2 → 每张卡 115.7dp。
 * **封面是出血的**（铺满卡片整个宽度，不再留内边距），所以封面宽 = 115.7dp，
 * 比收紧圆角之前的 106dp 还大一些。
 * 四列会掉到约 85dp，明显糊。
 *
 * ⚠️ 首页「推荐」tab 的网格是手搭的（不能嵌 `LazyVerticalGrid`），
 * 它直接引用这个常量，**不要再在那边写一遍 3** —— 两处各写一个字面量，
 * 改一处漏一处，首页的作品卡就会比分类页大一圈或小一圈。
 */
internal const val DEFAULT_COLUMNS = 3

/**
 * 相册卡片：卡片底 + **出血封面** + 文字区，配合页面底色形成分组层次。
 *
 * 封面出血（而不是像以前那样四周留 6dp）有两个好处：出血后封面反而更大
 * （115.7dp vs 106dp），文字区也跟封面左右对齐，卡片看起来是一块整体
 * 而不是"一张带相框的图"。
 *
 * ## 类别和页数在封面上，不在文字区
 *
 * 底部两枚文字胶囊：类别靠左（`未分类` 兜底）、页数靠右（`67P`，`pages > 0` 才出现）。
 * 放封面比放下面那行显眼得多 —— 文字区只有 100dp 宽，类别那行是 11sp 弱色小字，
 * 和标题挤在一起，扫列表时基本不参与判断。搬走之后文字区默认只剩标题，卡片矮一行，
 * 一屏能多看到内容。
 *
 * ⚠️ **别把类别加回文字区**（原来 `defaultCardMeta` 就在干这件事，已删）——
 * 同一张卡上把同一件事说两遍，而且换来的还是那行没存在感的小字。
 *
 * 标题强制走 [maskedTitle]，封面走 [AlbumCover] —— 两者都不能绕过，
 * 工作场合模式靠它们生效。
 *
 * [onLongClick] 是**按 tab 变意思**的次要动作：书架「收藏」里是"选分组"，
 * 「浏览记录」里是"看详情"（那里点按是直接接着读）。所以无障碍标签取通用的
 * [LONG_CLICK_LABEL] 而不是写死某一个 —— 写死了在另外两个 tab 上就是错的。
 * **不能**在可点击的 `Surface`
 * 外面再套 `combinedClickable` —— 内层 `clickable` 会先吃掉事件。所以这里用的是
 * **没有 `onClick` 的 `Surface`** 自己挂手势，`clip` 必须在 `combinedClickable` 之前
 * （否则方形水波纹会盖在圆角外面，同 `SearchHistoryBlock.HistoryChip`）。
 */
internal const val LONG_CLICK_LABEL = "更多操作"

@Composable
fun AlbumCard(
    album: AlbumBrief,
    imgDomains: List<String>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * 卡片底部的小字，**一项一行**。
     *
     * 默认空 —— 类别和页数搬到了封面的胶囊里（见 `AlbumCover` 的 `captionStart` /
     * `captionEnd`），这里不再重复。目前只有书架传它，多给一行「读到 12/67」和一行时间。
     */
    meta: List<AlbumMeta>? = null,
    /** 阅读进度 0f..1f。非 null 就在副标题下面补一条进度条，null 则整块不出现。 */
    progress: Float? = null,
    /** 已收藏 / 已缓存角标是否显示收藏那一个。见 [AlbumGrid] 的同名参数。 */
    showFavoriteBadge: Boolean = true,
    /**
     * 多选态。**`null` = 不在多选态**；否则封面左上角出现一个选中标记
     * （标记本身画在 `AlbumCover` 里，见那边的说明）。
     */
    selected: Boolean? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val shape = MaterialTheme.shapes.medium
    val ids = LocalLibraryIds.current
    val metaItems = meta.orEmpty()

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
        // 多选态下选中项换个底（同 `DownloadRow` / `AlbumRow`）
        color = if (selected == true) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
    ) {
        Column {
            AlbumCover(
                coverUrl = coverUrl(album.cover, imgDomains),
                albumId = album.id,
                favorite = showFavoriteBadge && album.id in ids.favorites,
                cached = album.id in ids.cached,
                queued = album.id in ids.queued,
                selected = selected,
                // 类别 / 页数搬到封面底部（见 `AlbumCover.CoverCaption`）。放这里而不是
                // 封面下面那行，是因为那一行只有 100dp 宽、11sp 弱色，扫列表时基本不参与判断。
                captionStart = album.category.ifBlank { "未分类" },
                // 取法和 `AlbumList.defaultAlbumMeta` 一致：`pages` 为 0 时整块不出现，
                // 不写「0P」。0 表示「不知道」（见 `AlbumBrief` 的说明），不是「零页」。
                captionEnd = "${album.pages}P".takeIf { album.pages > 0 },
                modifier = Modifier.fillMaxWidth().aspectRatio(COVER_ASPECT),
            )
            Column(
                modifier = Modifier.padding(
                    horizontal = Spacing.sm,
                    vertical = Spacing.sm,
                ),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Text(
                    text = maskedTitle(album.title, album.id, LocalWorkMode.current),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                // 默认**空**（类别 / 页数在封面胶囊里），现在只有书架传两项进来。
                // 传进来的一项渲染成一行。**和 `AlbumRow` 不同** —— 那边几项并排在同一行，
                // 这里塞不下：卡片只有约 116dp 宽，扣掉内边距剩 100dp，
                // 「读到 12/67 · 2024-09-17」这种组合一定会被省略号截掉后半段。
                // 网格的卡片高度本来就是参差的，多一行不会更乱。
                metaItems.forEach { item ->
                    MetaInline(icon = item.icon, text = item.text)
                }
                // 阅读进度。和下载行同一条 LinearProgressIndicator ——
                // 「读到哪里了」和「下到哪里了」是同一类信息，不该长成两个样子。
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/**
 * 相册网格。[onLoadMore] 在接近底部时触发一次，由调用方保证幂等。
 *
 * 列数见 [DEFAULT_COLUMNS]。页面边距用 [Spacing.lg]，列间距 [Spacing.sm] ——
 * 这两个值跟首页「推荐」tab 手搭的网格**必须一致**，否则首页的作品卡
 * 会比分类页小一圈。
 *
 * [state] 默认内部自己 remember。**由调用方传入的唯一场景是网格/列表视图切换** ——
 * state 挂在父组件上才不会被子组件换掉时销毁，滚动位置才保得住（见 `AlbumListPane`）。
 */
@Composable
fun AlbumGrid(
    albums: List<AlbumBrief>,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    modifier: Modifier = Modifier,
    columns: Int = DEFAULT_COLUMNS,
    state: LazyGridState = rememberLazyGridState(),
    header: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    onLoadMore: (() -> Unit)? = null,
    /**
     * 每张卡片底部小字的取法。**默认 null → 没有小字行** —— 类别和页数在封面上，
     * 这里只给书架用（「读到 12/67」+ 收藏 / 观看时间）。
     *
     * ⚠️ **返回的每一项渲染成一行**（[AlbumCard] 里），不是并排在同一行 ——
     * 卡片宽度塞不下并排。这和 [AlbumList.metaOf] 的语义不一样，别混。
     */
    metaOf: (AlbumBrief) -> List<AlbumMeta>? = { null },
    /** 每张卡片的阅读进度 0f..1f。默认 null → 不画进度条。只有书架会传。 */
    progressOf: (AlbumBrief) -> Float? = { null },
    /**
     * 是否显示封面右上角那个 ♥ 角标（⬇ 角标不受它管，恒定显示）。
     *
     * 书架「收藏」tab 传 `false` —— 那一列每一本都是收藏过的，再给每张封面挂一个 ♥
     * 是纯噪声。其余调用点保持默认。
     */
    showFavoriteBadge: Boolean = true,
    /** 多选态。**`null` = 不在多选态**；否则每张卡片封面左上角出现一个勾选框。 */
    selectedOf: (AlbumBrief) -> Boolean? = { null },
    /** 长按卡片。只有书架「收藏」tab 用，其余调用点不传即无长按。 */
    onAlbumLongClick: ((AlbumBrief) -> Unit)? = null,
) {
    val gridState = state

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
        contentPadding = PaddingValues(Spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        if (header != null) {
            item(span = { GridItemSpan(maxLineSpan) }) { header() }
        }
        items(albums, key = { it.id }) { album ->
            AlbumCard(
                album = album,
                imgDomains = imgDomains,
                onClick = { onAlbumClick(album) },
                meta = metaOf(album),                progress = progressOf(album),
                showFavoriteBadge = showFavoriteBadge,
                selected = selectedOf(album),
                // ⚠️ 显式绑 `cb`。写成 `onAlbumLongClick?.let { { it(album) } }` 会让
                // 内层 `it` 覆盖外层的，编译通过但调的是别的对象。
                onLongClick = onAlbumLongClick?.let { cb -> { cb(album) } },
            )
        }
        if (footer != null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { footer() }
            }
        }
    }
}
