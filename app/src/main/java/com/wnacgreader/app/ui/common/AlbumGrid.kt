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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wnacgreader.app.data.api.coverUrl
import com.wnacgreader.app.data.api.dto.AlbumBrief
import com.wnacgreader.app.ui.theme.AppShapes
import com.wnacgreader.app.ui.theme.Sizes
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 封面比例。列表页封面基本都是竖版。
 *
 * **四处**封面（网格卡片 / 列表行缩略图 / 详情页 / 书架下载行）都用它，
 * 所以不再是 `private` —— 各写一个字面量迟早会漂。
 * `ZoomablePage` 在拿不到图片尺寸时也回落到同一个值。
 *
 * 值以 [Sizes.CoverAspect] 为准，这里只是别名 —— `ui/common` 内的调用点已经
 * 改用 token，这个名字留给 `ui/common` 之外的调用点（详情页 / 下载页 / 书架缓存行）。
 */
internal const val COVER_ASPECT = Sizes.CoverAspect

/**
 * 列表行缩略图的宽度。别名，值以 [Sizes.ThumbRowTall] 为准 ——
 * `ui/common` 内的调用点已经改用 token，这个名字留给 `ui/common` 之外的调用点
 * （下载页 / 书架缓存行）。
 *
 * ⚠️ 原来是两个值（普通列表行 72dp / 下载行 88dp），现在统一成 88dp ——
 * 依据与缘由见 [Sizes.ThumbRowTall] 的说明。
 */
internal val THUMB_WIDTH_TALL = 88.dp

/**
 * 网格列数。
 *
 * ## 为什么是 2 而不是 3
 *
 * 卡片改成「封面铺满 + 标题压在底部渐变上」之后，底部那块叠加物会吃掉卡片的
 * 一截高度，**比例是固定的**（标题两行 + 胶囊 + 渐变留白 ≈ 84dp）。
 * 卡片越窄，这一截占的比例越大，真正露出来的画面越少：
 *
 * | 列数 | 卡片宽 | 卡片高 | 露出的画面 |
 * |---|---|---|---|
 * | 3 | 104dp | 145dp | **≈61dp**（42%） |
 * | 2 | 160dp | 222dp | **≈138dp**（62%） |
 *
 * （按 361dp 宽的屏幕算：扣掉两侧 16dp 页面边距，3 列时减两条 8dp 列间距、
 * 2 列时减一条。**356dp 及以下的窄屏只有 2 列放得下像样的封面。**）
 *
 * ⚠️ **不要靠改小 [Sizes.CoverAspect] 来把卡片拉高**。`ContentScale.Crop` 下
 * 盒子的宽高比必须等于原图比例才不裁切，而漫画封面原图约 0.72 —— 现在的盒子
 * 正是这个值，所以**一点没裁**。把盒子拉高到 0.62 之后，为了铺满会改成按高度
 * 缩放，**左右两边被裁掉**，而书名的字常常就在封面左右边缘。
 * 要更大的画面就只有一条路：**把卡片整体做大**（减列数），不是改比例。
 *
 * ⚠️ 首页「推荐」tab 的网格是手搭的（不能嵌 `LazyVerticalGrid`），
 * 它直接引用这个常量，**不要再在那边写一遍字面量** —— 两处各写一个，
 * 改一处漏一处，首页的作品卡就会比分类页大一圈或小一圈。
 */
internal const val DEFAULT_COLUMNS = 2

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
    /**
     * 阅读进度 0f..1f。非 null 就在封面底部的渐变里补一条进度条，null 则整块不出现。
     *
     * 和 [meta] 一样画在渐变里（不是卡片下方）—— 卡片下方已经没有文字区了。
     */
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
    val shape = AppShapes.Card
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
        // 封面铺满整张卡，标题压在底部渐变上 —— 见 `AlbumCover` 的 `title` 参数。
        //
        // ⚠️ 外层这个 `Box` 的 `aspectRatio` 就是**卡片的尺寸**，标题一行还是两行
        // 都不改变它。原来标题在封面下方用 `Text(maxLines = 2)`，网格项按内容定高，
        // 于是「一行标题的卡片」比「两行标题的卡片」矮 —— 那正是「有的卡片大有的
        // 卡片小」的来源。改成压在封面内之后所有卡片天然等高。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(Sizes.CoverAspect),
        ) {
            AlbumCover(
                coverUrl = coverUrl(album.cover, imgDomains),
                albumId = album.id,
                favorite = showFavoriteBadge && album.id in ids.favorites,
                cached = album.id in ids.cached,
                queued = album.id in ids.queued,
                selected = selected,
                // 标题在这里脱敏 —— `WorkSafeGuardTest` 要求「渲染 xxx.title 的文件
                // 必须调 maskedTitle」，而 AlbumCover 只负责画，脱敏留在调用方。
                title = maskedTitle(album.title, album.id, LocalWorkMode.current),
                captionStart = album.category.ifBlank { "未分类" },
                // 取法和 `AlbumList.defaultAlbumMeta` 一致：`pages` 为 0 时整块不出现，
                // 不写「0P」。0 表示「不知道」（见 `AlbumBrief` 的说明），不是「零页」。
                captionEnd = "${album.pages}P".takeIf { album.pages > 0 },
                // 默认**空**（类别 / 页数在封面胶囊里），现在只有书架传它。
                overlay = if (metaItems.isEmpty() && progress == null) {
                    null
                } else {
                    {
                        metaItems.forEach { item ->
                            MetaInline(icon = item.icon, text = item.text, color = CoverOverlayFg)
                        }
                        // 阅读进度。和下载行同一条 LinearProgressIndicator ——
                        // 「读到哪里了」和「下到哪里了」是同一类信息，不该长成两个样子。
                        // 颜色要显式给：默认取主题的 primary，压在这条黑渐变上对比度不够。
                        if (progress != null) {
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth(),
                                color = CoverOverlayFg,
                                trackColor = Color.White.copy(alpha = 0.28f),
                            )
                        }
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * 压在封面渐变上的文字 / 图形色。
 *
 * 固定的白而不是主题色 —— 它压的是**图片**，浅色主题和深色主题下看到的是同一张图，
 * 叠上去的东西就该是同一个样子（同 `AlbumCover` 里角标与胶囊的理由）。
 * 不是纯白是为了压住一点亮度，让标题和纯白的角标拉出层次。
 */
private val CoverOverlayFg = Color.White.copy(alpha = 0.92f)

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
