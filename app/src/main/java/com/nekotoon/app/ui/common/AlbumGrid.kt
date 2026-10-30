package com.nekotoon.app.ui.common

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekotoon.app.data.api.coverUrl
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

/**
 * 相册卡片：**出血封面** + 卡片底面的文字区。
 *
 * 标题在**封面下方**，不在封面上。压在图上就得配一层黑渐变才读得出来，
 * 而那一层会把封面底部压暗、把整张卡读成一块暗区。搬下来之后封面就是一张封面，
 * 标题也回到正常的字色。
 *
 * ## 类别和页数在封面上，不在文字区
 *
 * 底部两枚文字胶囊：类别靠左（`未分类` 兜底）、页数靠右（`67P`，`pages > 0` 才出现）。
 * ⚠️ **别把类别加回文字区** —— 同一张卡上把同一件事说两遍。
 *
 * ## 高度恒定
 *
 * 网格项按内容定高，所以「一行标题的卡」不能比「两行标题的卡」矮：标题锁
 * `minLines = 2`，进度条那格**无条件占位**（[Sizes.ProgressSlot]）。
 * 两条缺任何一个，同一行两张卡的底边就会差一截。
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
     * 阅读进度 0f..1f。`null` = 不画这一条，但**那一格照样占位** ——
     * 同屏里有的卡有进度、有的没有，不占位就会高矮不一。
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
    /**
     * 点击时封面**要不要飞**。默认 `true`（点了进详情页，封面飞到那张上）。
     *
     * ⚠️ **书架的点击是进阅读器**，那边没有封面接着 —— 起飞的那条腿等不到落点，
     * 会停在原地卡在形变栈里，而且封面会浮在阅读器上面。那几处传 `false`。
     */
    clickMorph: Boolean = true,
    /**
     * 长按时封面**要不要飞**。默认 `true`（长按语义固定是「进详情页」）。
     *
     * ⚠️ 缓存页网格的长按是**操作菜单**，不是导航 —— 那里传 `false`，否则封面会起飞
     * 却永远等不到落点，停在新页面上迟迟不消失。
     */
    longClickMorph: Boolean = true,
    /**
     * 封面在窗口里的矩形，每次定位后回调。
     *
     * 给「点击不飞、但菜单里某一项要飞」的调用方用（缓存网格的「查看详情」）。
     */
    onCoverRect: (Rect) -> Unit = {},
    /**
     * 封面**右上角**胶囊的文字：作品类别。默认取 `album.category`（空串 → 「未分类」）。
     *
     * 传 `null` = **整块不出现**。缓存页的数据源（`DownloadEntity`）**根本没有类别这一列**，
     * 给它显示「未分类」是在陈述一个我们并不掌握的字段。
     */
    category: String? = album.category.ifBlank { "未分类" },
    /**
     * 封面**左下角**胶囊的文字：**收藏分组名**。`null` = 不画。
     *
     * 只有书架「收藏」列能填 —— 分组信息挂在收藏上，别的列表没有。
     * 列表视图里这个胶囊退化成只显示一个图标（缩略图放不下文字），见 `AlbumRow.hasGroup`。
     */
    groupLabel: String? = null,
    /**
     * 是否显示封面右上角那个 ⬇✓ 角标。默认 `true`。
     *
     * 书架「已缓存」的网格传 `false` —— 那一列每一本都下完了，
     * 给每张封面挂一个 ⬇✓ 是纯噪声（同 [showFavoriteBadge] 的理由）。
     */
    showDownloadBadge: Boolean = true,
    /** 封面左上角胶囊的文字。默认是页数 / 话数；缓存页的合集卡传「已缓存 3/5 话」。 */
    topStart: String? = pagesLabel(album.pages, album.is_series),
) {
    val shape = AppShapes.Card
    val ids = LocalLibraryIds.current

    // 封面形变用：这一格在屏幕上的位置，点击那一刻交给 `MorphFlight`
    var coverRect by remember { mutableStateOf<Rect?>(null) }
    val flight = LocalMorphFlight.current

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .combinedClickable(
                onClick = {
                    // 先交出「封面从哪儿起飞」**再**导航（顺序不能反，见 `takeCoverOff`）
                    if (clickMorph) {
                        flight.takeCoverOff(coverRect, coverUrl(album.cover, imgDomains), album.id)
                    }
                    onClick()
                },
                onLongClickLabel = onLongClick?.let { LONG_CLICK_LABEL },
                // ⚠️ **长按也要接形变。** `onAlbumLongClick` 的语义就是「进详情页」
                // （见 `AlbumGrid` 的同名参数：只有书架「收藏 / 历史」列用，
                // 其余调用点不传即无长按），所以这条路上封面也该飞
                // —— 早先只接了 `onClick`，书架长按进详情时封面不飞。
                onLongClick = onLongClick?.let { cb ->
                    {
                        if (longClickMorph) {
                            flight.takeCoverOff(coverRect, coverUrl(album.cover, imgDomains), album.id)
                        }
                        cb()
                    }
                },
            ),
        shape = shape,
        // 多选态下选中项换个底（同 `DownloadRow` / `AlbumRow`）。
        // 以前封面铺满整张卡，这个颜色只从四角漏出来；标题移到卡片底面之后才是第一次真正可见。
        color = if (selected == true) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(Sizes.CoverAspect)
                    .onGloballyPositioned {
                        val rect = it.boundsInWindow()
                        coverRect = rect
                        onCoverRect(rect)
                    },
            ) {
                AlbumCover(
                    coverUrl = coverUrl(album.cover, imgDomains),
                    albumId = album.id,
                    favorite = showFavoriteBadge && album.id in ids.favorites,
                    cached = showDownloadBadge && album.id in ids.cached,
                    queued = showDownloadBadge && album.id in ids.queued,
                    selected = selected,
                    // 页码左上、类别右上、分组名左下、状态角标右下 —— 照官方卡片的版面。
                    topStart = topStart,
                    topStartIcon = seriesIconOf(album.is_series),
                    topEnd = category,
                    bottomStartText = groupLabel,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    // 左右 8dp 与封面胶囊的 `padding(Spacing.sm)` 同值 —— 标题左缘和胶囊左缘
                    // 对齐。用 `md` 会错开 4dp，看着像没对齐。
                    .padding(horizontal = Spacing.sm, vertical = Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Text(
                    // 标题在这里脱敏 —— `WorkSafeGuardTest` 要求「渲染 xxx.title 的文件
                    // 必须调 maskedTitle」。
                    text = maskedTitle(album.title, album.id, LocalWorkMode.current),
                    // 与列表行的标题同档（`bodyMedium` SemiBold）：同一个 App 里
                    // 「作品标题」不该因为页面不同而大一号小一号。
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    // 固定两行，卡片才能等高 —— 见函数的 KDoc。
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                // 进度槽无条件占位，所以「有没有进度」不影响卡片高度。
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(Sizes.ProgressSlot),
                ) {
                    if (progress != null) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth().height(Sizes.ProgressSlot),
                            // 中性色。默认的 primary 一屏几十条会把强调色摊薄。
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            // ⚠️ 默认轨道色是 `surfaceVariant`，而本主题把它**映射成了卡片色**
                            // （浅色下就是白），轨道在卡面上等于隐形。换成 `outlineVariant`。
                            trackColor = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 相册网格。[onLoadMore] 在接近底部时触发一次，由调用方保证幂等。
 *
 * 列数按**可用宽度**自适应（`GridCells.Adaptive(Sizes.GridCardMin)`），不按窗口分档 ——
 * 平板竖持走的是手机端导航，但它的网格仍该多排几列。页面边距用 [Spacing.lg]，列间距 [Spacing.sm] ——
 * 这两个值跟首页推荐流的横向卡片行**必须一致**，否则同一张封面在两个 tab 上
 * 会一边胖一边瘦。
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
    state: LazyGridState = rememberLazyGridState(),
    header: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    onLoadMore: (() -> Unit)? = null,
    /**
     * 「到底了」布尔量之外，让加载触发**重新评估一次**的信号。
     *
     * ⚠️ 那个触发是**边沿触发**：到底 → 加载一页 → 用户还停在底部、布尔量仍是 true，
     * 于是不再发 —— 卡在那一页。筛选后一页只补进几条命中时必现（分页列表通用）。
     * 传「已加载到第几页」这类每次请求都会变的 key，追加完成后再评估一次即可。
     * 默认 `null` 不影响书架。
     */
    loadMoreKey: Any? = null,
    /**
     * 每张卡片的阅读进度 0f..1f。默认 null → 不画条（槽位照样占）。
     *
     * 只有书架传它 —— 「读到哪儿了」是书架才有的信息。
     */
    progressOf: (AlbumBrief) -> Float? = { null },
    /**
     * 每张卡片左下角的**收藏分组名**。默认 null → 不画。
     *
     * 只有书架「收藏」列会传 —— 分组信息挂在收藏上，别的列表没有。
     */
    groupOf: (AlbumBrief) -> String? = { null },
    /**
     * 是否显示封面右上角那个 ♥ 角标（⬇ 角标不受它管，恒定显示）。
     *
     * 书架「收藏」tab 传 `false` —— 那一列每一本都是收藏过的，再给每张封面挂一个 ♥
     * 是纯噪声。其余调用点保持默认。
     */
    showFavoriteBadge: Boolean = true,
    /** 多选态。**`null` = 不在多选态**；否则每张卡片封面左上角出现一个勾选框。 */
    selectedOf: (AlbumBrief) -> Boolean? = { null },
    /**
     * 长按卡片。**语义是「进详情页」** —— 只有书架「收藏 / 历史」列用，
     * 其余调用点不传即无长按。
     *
     * ⚠️ 正因为语义单一，长按也会走封面形变（见 `AlbumCard` 那处）。
     * 以后要加「长按进多选」这类**不导航**的长按，得先把形变摘出去。
     */
    onAlbumLongClick: ((AlbumBrief) -> Unit)? = null,
    /**
     * 入场批次。值一变就是「整批换新」，这一批按行错峰浮入一次 ——
     * 见 [AlbumsPageState.entryBatch]。
     *
     * 默认 `0` 只服务书架：那一列的数据在 Room Flow 上、没有「换条件」这回事，
     * 于是首次进页整批铺开一次，之后新增的条目各自浮入。
     */
    entryBatch: Int = 0,
    /** 点击时封面要不要飞。**书架那几列要传 `false`** —— 见 `AlbumCard` 的同名参数。 */
    clickMorph: Boolean = true,
) {
    val gridState = state

    val batch = rememberEntryBatch(entryBatch, albums)
    // 只在播的这段时间里挂图层，播完就摘掉 —— 常态下每张卡少一层。
    val entering by remember(batch.timeline) { derivedStateOf { batch.timeline.value < 1f } }
    val liftPx = with(LocalDensity.current) { Motion.EntryStagger.Lift.toPx() }

    if (onLoadMore != null) {
        val shouldLoadMore by remember {
            derivedStateOf {
                val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: return@derivedStateOf false
                // 提前两屏左右开始取下一页。列数是自适应的（运行时才知道），
                // 这里用固定条数 —— 它只影响「提前多久取」，取早取晚都不出错。
                last >= gridState.layoutInfo.totalItemsCount - 6
            }
        }
        LaunchedEffect(gridState, loadMoreKey) {
            snapshotFlow { shouldLoadMore }.collect { if (it) onLoadMore() }
        }
    }

    LazyVerticalGrid(
        // 按**可用宽度**排，不跟导航分档 —— 见 [Sizes.GridCardMin]。
        columns = GridCells.Adaptive(Sizes.GridCardMin),
        state = gridState,
        modifier = modifier.fillMaxSize(),
        // 上边 8 而不是 16：工具条那一排自己下面已经留了 8dp，合起来才是
        // chip 与第一张卡片之间那 16dp（见 `ListToolbar` 的「上下留白是两边分着给的」）。
        // 底部再加一层底栏浮层压住的高度（二级页里是 0）。
        contentPadding = PaddingValues(
            start = Spacing.lg,
            top = Spacing.sm,
            end = Spacing.lg,
            bottom = Spacing.lg + LocalBottomBarOverlap.current,
        ),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        // 竖缝是横缝的两倍 —— 官方列表页实测就是这个比例（页边距 : 横缝 : 竖缝
        // = 1 : 0.51 : 1.02）。两列之间贴得近、行与行之间拉开，扫读时才分得清「一张卡」
        // 和「下一行」。
        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        if (header != null) {
            item(span = { GridItemSpan(maxLineSpan) }) { header() }
        }
        itemsIndexed(albums, key = { _, album -> album.id }) { index, album ->
            // ⚠️ 必须包 `remember`：`isFresh` 会往记账里加一笔，每次重组都调等于
            // 把「新来的」判成「见过的」，谁都不播。项滚出屏幕再被组合回来时这里重跑，
            // 读到的正是「已经播过」—— 于是不重播。
            //
            // ⚠️ key 里必须带 `batch`（= 这一批）。只按 id 记的话，整批换新时视口内
            // 那些项会被记成「新的」，而加载更多时 Compose 按 key 复用它们、
            // `remember` 不重跑 —— 屏幕上的老项会跟着新一页一起再浮一遍。
            val fresh = remember(album.id, batch) { batch.isFresh(album.id) }
            AlbumCard(
                album = album,
                imgDomains = imgDomains,
                onClick = { onAlbumClick(album) },
                progress = progressOf(album),
                groupLabel = groupOf(album),
                showFavoriteBadge = showFavoriteBadge,
                selected = selectedOf(album),
                // ⚠️ 显式绑 `cb`。写成 `onAlbumLongClick?.let { { it(album) } }` 会让
                // 内层 `it` 覆盖外层的，编译通过但调的是别的对象。
                onLongClick = onAlbumLongClick?.let { cb -> { cb(album) } },
                clickMorph = clickMorph,
                // 条件性地**加修饰符**，不是条件性地生效 —— 不播的时候整层都不挂。
                // 追加的那几项拿到行号 0（不错峰，一起浮入）。
                modifier = if (fresh && entering) {
                    // 列数是运行时才知道的，这里按两列近似 —— 错峰只是浮入的顺序，
                    // 不精确不影响任何功能。
                    val row = if (batch.whole) index / 2 else 0
                    Modifier.entryFloat(batch.timeline, row, liftPx)
                } else {
                    Modifier
                },
            )
        }
        if (footer != null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { footer() }
            }
        }
    }
}
