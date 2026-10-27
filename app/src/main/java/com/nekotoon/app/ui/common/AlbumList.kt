package com.nekotoon.app.ui.common

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import com.nekotoon.app.data.api.coverUrl
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing


/**
 * 元信息片段之间的分隔符。整行是一条 `Text`（见 [MetaLine]），所以它只是一个
 * 字符串常量 —— 分组靠 ` · ` 本身表达，不再靠「几个空格」那套。
 */
private const val META_SEPARATOR = " · "

/**
 * 列表视图的加载更多阈值：距末尾还剩这么多条时触发。
 *
 * 和 [AlbumGrid] 的 `columns * 2` 不是一回事 —— 列表没有列数，硬套会算出 6 条。
 */
private const val LOAD_MORE_THRESHOLD = 5

/**
 * 作品列表行。
 *
 * ```
 * ┌────────┬────────────────────────────────────┐
 * │        │ 标题（14sp SemiBold，固定两行）        │
 * │▒ 封面 ▒ │ 24P · 收藏：2734 · 上传：2024-09-17  │
 * │▒[同人誌]│ [ 收藏 ]   [ 下载 ]                  │
 * └────────┴▓▓▓▓▓▓▓▓▓░░░░░░░░░░░░░░░░░░░░░░░░░░░┘ ← 有进度才画，从封面右缘铺到底
 * ```
 *
 * ## 缩略图出血贴死卡片左上角
 *
 * 行内**没有**左 / 上 / 下内边距，缩略图左上的圆角由卡片自己的 `clip` 提供
 * （所以它不再自己 `clip(AppShapes.Cover)`，否则右上 / 右下会各自再圆一圈）。
 *
 * ⚠️ **代价是缩略图同时也是卡片的最小高度**：右栏的内容必须塞进它的 133dp
 * （= [Sizes.ThumbRowHeight]）。右栏宽 239dp、内容高 120dp，两者都是算出来的：
 *
 * ```
 * 右栏宽 = 卡片 363 − 缩略图 100 − 间隔 12 − 行右边距 12
 * 内容高 = 上下内边距 8×2 + 标题 40 + 元信息 16 + 按钮 32 + 元素间隙 8×2
 * ```
 *
 * 余下那 13dp 是**给系统字号放大的余量**，不是可以随便花掉的空间：字放大到约
 * 1.15 倍以上时卡片就会被文字撑高、缩略图下方露出一条卡片底色，是**已知边界**。
 *
 * ## 进度条不在内容流里
 *
 * 它挂在**卡片这一层**（Surface 内容外面那个 `Box`），`align(BottomStart)` +
 * `fillMaxWidth()` 横铺底边、右端由卡片的 `clip` 收口，**不占一行**。
 * 早先它是一条独立的内容带 —— 「标题 / 元信息 / 进度 / 按钮」四条带各隔 4dp
 * 堆在 133dp 里，挤得不透气；而且分类 / 排行 / 搜索页每一行都在为一条永远不会
 * 画的进度条占着 12dp 的空带。
 *
 * ⚠️ **起点是封面的右缘（`start = ThumbRowTall`），不是卡片的左缘**：
 * 卡片底边的左 100dp 是封面，铺过去就是压在图片上，而它用的是主题色
 * （不是封面叠加物那套固定黑白），浅色封面上读不出来。
 *
 * 搬出来之后省下的 8dp 全部还给元素间隙（`xs` → `sm`），总高仍是 120dp ——
 * 观感松了，字号放大的边界一点没动。网格卡片那边**不动**：那张卡的文字区只有
 * 标题 + 一条进度线，本来就不挤，见 `AlbumCard`。
 *
 * ## 和网格卡片共用一套语言
 *
 * 缩略图上的胶囊和网格卡片是**同一套版面**：页码左上、类别右上、状态角标右下
 * （见 `AlbumCover`）。这一条不是装饰：网格那边是「图上压字」，列表行如果反过来做成
 * 「白卡 + 深色小字」，同一个 App 切一下视图就成了两套设计。
 *
 * 两处差别都是有原因的：
 * - **不传页码**：缩略图只有 100dp 宽，页数在右栏的元信息行里已经有了，重复。
 * - **不传分组**：这个位置**已经让给了多选标记**（两者都是 16dp 的小圆，并排挤在
 *   100dp 缩略图的左下角谁也认不出谁），2026-09-21 去掉；原来那里挂的是一个文件夹图标。
 *   网格卡片那边**不受影响**：那张卡宽一倍，多选标记旁边还放得下分组名。
 *
 * 标题在两种形态下是**同一档**（`bodyMedium` SemiBold），都固定两行。
 *
 * ## 为什么左侧没有排名数字
 *
 * 榜单接口会返回 `rank`，这里**曾经**在封面左边渲染过。去掉了，两个理由：
 *
 * 1. **和列表位置重复。** 榜单本来就是按名次排的，第 3 行就是第 3 名 ——
 *    左边再写一个「3」，是在同一屏上把同一件事说两遍。
 * 2. **它是横向空间最紧的那一行唯一能省的开销。**
 *
 * ⚠️ `AlbumBrief.rank` **字段本身还在**（接口仍会返回），只是不再有渲染出口。
 *
 * 标题强制走 [maskedTitle]、封面走 [AlbumCover] —— 和 [AlbumCard] 一样，
 * 两者都绕不过去，工作场合模式靠它们生效。
 *
 * @param meta 底部那行元信息，段之间由 [MetaLine] 用 ` · ` 拼起来。
 *   **返回 `null` 或空列表都表示「我不提供」** —— 两种都回落到 [defaultAlbumMeta]；
 *   回落之后仍为空则整行不渲染。
 * @param progress 阅读进度 `0f..1f`。非 `null` 就横铺一条在**卡片底边**上（不占内容流）。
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
    meta: List<String>? = null,
    progress: Float? = null,
    /** 已收藏 / 已缓存角标是否显示收藏那一个。见 [AlbumList] 的同名参数。 */
    showFavoriteBadge: Boolean = true,
    /**
     * 多选态。**`null` = 不在多选态**（平时那个样子）；
     * `true` / `false` = 在多选态，且这一项选中 / 未选中。
     *
     * 用可空布尔而不是「`selecting` + `selected` 两个参数」：两件事本质是一件事
     * （「这一项现在有没有选中标记」和「选上了没有」），拆开会出现
     * `selecting = false, selected = true` 这种没有意义的组合。
     *
     * 标记本身画在 `AlbumCover` 里的**封面左上角**，不在这行另开一列 ——
     * 单独占一列会把封面和标题整体右推，而列表 / 网格两种形态下的选中标记
     * 本来就该长在同一个位置（收藏 / 缓存那两个角标也是这么办的）。
     */
    selected: Boolean? = null,
    onLongClick: (() -> Unit)? = null,
    /**
     * 「加入下载队列」。`null` = 不渲染这个按钮。
     *
     * ⚠️ 这是**单向**的：已经加过就变成置灰的状态提示 ——
     * 已下完显示「已下载」（⬇✓），还在队列里显示「已加入」（⬇），
     * **不在列表行上给删除入口**。行列里误触一下就会删掉几百 MB 的缓存，
     * 而删除的二次确认框在浏览列表里弹出来也很突兀。要删去下载页 / 详情页。
     *
     * 超过 [BIG_ALBUM_PAGES] 页时先弹体积确认（复用详情页那一个）。
     */
    onAddDownload: (() -> Unit)? = null,
    /**
     * 收藏开关。**传的是目标状态**（点「取消收藏」就传 `false`），
     * 因为当前状态由本组件从 [LocalLibraryIds] 读，调用方拿它去落库就行。
     *
     * `null` = 不渲染。和 [onManageGroups] 互斥，后者优先。
     */
    onAddFavorite: (() -> Unit)? = null,
    /**
     * 「分组管理」= 打开分组选择弹层。传了它就用它**替掉**收藏按钮 ——
     * 书架「收藏」那一列每一本都已经收藏过，再挂一个「加入收藏」是纯噪声。
     */
    onManageGroups: (() -> Unit)? = null,
    /**
     * 取消收藏。和 [onAddFavorite] 配对 —— **两个都传才是双向开关**
     * （点「已收藏」就取消，标签回到「收藏」）。只传一个的话另一个方向不显示。
     */
    onRemoveFavorite: (() -> Unit)? = null,
    /**
     * 点击时缩略图**要不要飞**。默认 `true`（点了进详情页，缩略图飞到那张封面上）。
     *
     * ⚠️ **书架的点击是进阅读器**，那边没有封面接着 —— 起飞的那条腿等不到落点，
     * 停在原地卡在形变栈里，封面还会浮在阅读器上面。那几处传 `false`。
     * 长按（语义固定是「进详情页」）不受它管，一律飞。
     */
    clickMorph: Boolean = true,
) {
    val metaItems = meta?.takeIf { it.isNotEmpty() } ?: defaultAlbumMeta(album)

    val shape = AppShapes.Card
    val ids = LocalLibraryIds.current

    // 封面形变用：缩略图在屏幕上的位置，点击那一刻交给 `MorphFlight`
    var coverRect by remember { mutableStateOf<Rect?>(null) }
    val flight = LocalMorphFlight.current

    var confirmBigDownload by remember { mutableStateOf(false) }
    // 取消收藏要先确认 —— 它会连带丢掉分组归属，而那一条在这一行上看不见。
    // 见 `RemoveFavoriteDialog`。开关那一路（`FavoriteToggle`）在它自己内部挡。
    var confirmRemoveFavorite by remember { mutableStateOf(false) }

    // 行尾动作。**至多两项** —— 文字列只有约 239dp，三个按钮每个只剩 70dp，
    // 连两个字都放不下。
    val favorite = album.id in ids.favorites
    val rowActions = listOfNotNull(
        // 左：分组管理（收藏列）优先，其次是收藏开关。
        when {
            onManageGroups != null ->
                RowAction("分组", onClick = onManageGroups)

            // 收藏是**双向开关**：两个方向都可点 —— 点「已收藏」就取消收藏，标签回到「收藏」。
            // ⚠️ 右边的下载**不是**：它只能加不能减，见参数说明。
            favorite && onRemoveFavorite != null ->
                RowAction("已收藏", onClick = { confirmRemoveFavorite = true })

            !favorite && onAddFavorite != null ->
                RowAction(label = "收藏", onClick = onAddFavorite)

            else -> null
        },
        // 右：下载。已经加过就**置灰报状态**，不给删除入口 —— 理由见参数说明。
        //
        // ⚠️ **已下载 与 已加入 是两档，不能合并成一个标签。**
        // 数据层的划分是现成的、而且互斥互补（见 `DownloadDao.observeDoneIds` /
        // `observeQueuedIds`）：`cached` = `status = 'DONE'`（文件在本机，能断网读），
        // `queued` = `status != 'DONE'`（含排队 / 下载中 / 暂停 / 失败，本机没有完整文件）。
        // 合并成「已加入」的话，用户分不出「这本我现在就能离线看」和「这本还在下」。
        // 合集不能整本入队（下的是各话），要去详情页的章节目录里挑
        onAddDownload?.takeUnless { album.is_series }?.let {
            when {
                album.id in ids.cached ->
                    RowAction("已下载", enabled = false)

                album.id in ids.queued ->
                    RowAction("已加入", enabled = false)

                else -> RowAction(
                    label = "下载",
                    onClick = {
                        if (album.pages > BIG_ALBUM_PAGES) confirmBigDownload = true else it()
                    },
                )
            }
        },
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .combinedClickable(
                onClick = {
                    // 先交出「缩略图从哪儿起飞」**再**导航（顺序不能反，见 `takeCoverOff`）
                    if (clickMorph) {
                        flight.takeCoverOff(coverRect, coverUrl(album.cover, imgDomains), album.id)
                    }
                    onClick()
                },
                onLongClickLabel = onLongClick?.let { LONG_CLICK_LABEL },
                // ⚠️ **长按也要接形变**：`onAlbumLongClick` 的语义就是「进详情页」
                // （理由同 `AlbumGrid` 那处）。
                onLongClick = onLongClick?.let { cb ->
                    {
                        flight.takeCoverOff(coverRect, coverUrl(album.cover, imgDomains), album.id)
                        cb()
                    }
                },
            ),
        shape = shape,
        // 多选态下选中项换个底 —— 只靠左边那个勾选框，滚起来很容易看漏
        // （同 `DownloadRow`）
        color = if (selected == true) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
    ) {
        // 进度条挂在**卡片这一层**，不在右栏里 —— 它要横跨整张卡片的底边，
        // 从卡片的左圆角一直铺到右圆角（两端由卡片自己的 `clip` 收口）。
        Box {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                // 默认 Top 对齐：缩略图出血贴死在左上角，文字列从卡片上边缘往下排。
                verticalAlignment = Alignment.Top,
            ) {
                AlbumCover(
                    coverUrl = coverUrl(album.cover, imgDomains),
                    albumId = album.id,
                    // 缩略图不大，占位图标要跟着缩，否则会顶满整格
                    iconSize = Sizes.IconRow,
                    favorite = showFavoriteBadge && album.id in ids.favorites,
                    cached = album.id in ids.cached,
                    queued = album.id in ids.queued,
                    // `Sizes.BadgeList` 的 16dp 下两个并排 16 + 4 + 16 = 36dp，
                    // 正好是缩略图宽度的一半以内。选中标记也用这个尺寸（`AlbumCover` 里同一个 `badgeSize`）
                    badgeSize = Sizes.BadgeList,
                    selected = selected,
                    // 类别压在缩略图**右上角** —— **和网格卡片是同一套语言**（页码左上 / 类别右上 /
                    // 分组左下 / 状态角标右下）。它替代了原来右栏里那行类别文字：那条既和这里的
                    // 胶囊重复，又让列表看起来像另一个 App。
                    topEnd = album.category.ifBlank { "未分类" },
                    // ⚠️ 不自己 `clip(AppShapes.Cover)`：圆角唯一的来源是卡片那层 `clip(shape)`，
                    // 否则缩略图右上 / 右下会各自再圆一圈，中间那道直角反而露出来。
                    // 出血贴死左上角，行内没有左 / 上 / 下内边距 —— 高度预算见 KDoc。
                    modifier = Modifier
                        .width(Sizes.ThumbRowTall)
                        .aspectRatio(Sizes.CoverAspect)
                        .onGloballyPositioned { coverRect = it.boundsInWindow() },
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        // 上下 8dp 而不是 12dp：右栏要压进缩略图的 133dp 里，
                        // 这是核算出来的余量，不是审美偏好（见 KDoc 的高度预算）。
                        .padding(top = Spacing.sm, bottom = Spacing.sm, end = Spacing.md),
                    // 8dp：进度条搬出内容流之后，三个元素之间放得下 `sm` 了 ——
                    // 这正是「这一列太挤」的解药，**别退回 `xs`**。
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Text(
                        text = maskedTitle(album.title, album.id, LocalWorkMode.current),
                        // 和网格卡片的标题**同一档**：同一个 App 里「作品标题」不该因为
                        // 形态不同而大一号小一号。
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        // ⚠️ `minLines = 2`：标题占满两行，**行高才会恒定**。
                        // 只给 `maxLines` 的话，一行标题的行会比两行的矮一截。
                        minLines = 2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    // 一段都没有时**整行不渲染** —— 渲染一条空的 `Text` 仍会吃掉
                    // 一行高度。书架的作品来自本地库，这几个字段一个都没有，一定会走到这一支。
                    if (metaItems.isNotEmpty()) {
                        MetaLine(metaItems)
                    }

                    // 行尾的动作按钮。**多选态下一律不渲染** ——
                    // 选中行的底色也是 `secondaryContainer`，按钮会融进底色；
                    // 而且多选态下「点行 = 勾选」，整屏只该有一套操作。
                    if (selected == null) {
                        RowActionBar(rowActions)
                    }
                }
            }

            // 阅读进度。**不占内容流**：横铺在卡片底边上，省掉原来那一整条
            // 「槽 + 两条缝」（12dp），而且没进度的行连这条线都不存在
            // （分类 / 排行 / 搜索页每一行都不传进度，那边本来占的是一条空带）。
            //
            // ⚠️ **起点贴封面的右缘，不是卡片的左缘。**
            // 铺满整张卡就会横穿封面 —— 那 100dp 上它压在图片上，用的是主题色
            // （不是封面叠加物那套固定黑白），压在浅色封面上读不出来；而且它正好
            // 从封面左下角的体积 / 分组胶囊底下穿过去。
            // 右端则**不加内边距**，让它一直铺到卡片右缘、由圆角收口。
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(start = Sizes.ThumbRowTall)
                        .height(Sizes.ProgressSlot),
                    // 中性色。默认的 primary 一屏十几条会把强调色摊薄。
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    // ⚠️ 默认轨道色是 `surfaceVariant`，而本主题把它**映射成了卡片色**
                    // （浅色下就是白），轨道在卡面上等于隐形。换成 `outlineVariant`。
                    trackColor = MaterialTheme.colorScheme.outlineVariant,
                )
            }
        }
    }

    // 超过阈值的作品加入队列前先报体积。对话框放在这一层（而不是 `RowActionBar` 里），
    // 因为它属于**一次动作**，不是按钮的常态。
    if (confirmRemoveFavorite) {
        RemoveFavoriteDialog(
            onDismiss = { confirmRemoveFavorite = false },
            onConfirm = {
                confirmRemoveFavorite = false
                onRemoveFavorite?.invoke()
            },
        )
    }

    if (confirmBigDownload) {
        ConfirmAddDownload(
            pageCount = album.pages,
            onConfirm = {
                confirmBigDownload = false
                onAddDownload?.invoke()
            },
            onDismiss = { confirmBigDownload = false },
        )
    }
}

/**
 * 元信息行：一行弱色小字，超出省略。
 *
 * 原来这里是「图标 + 值」若干个片段用 `AnnotatedString` 的 `inlineContent` 拼起来的
 * （那套 `Placeholder` / 零宽空格机制全部是为图标服务的）。图标去掉之后整行就是
 * **一条普通的 `Text`** —— 段的语义改由文字标签自己承担（`上传：2024-09-17`），
 * 那套机制连同它对宽度均分的顾虑一起消失了。
 *
 * `internal` 而不是 `private`：书架「已缓存」那一行也用它，见 `CachedTab.kt`。
 */
@Composable
internal fun MetaLine(items: List<String>) {
    if (items.isEmpty()) return
    Text(
        text = items.joinToString(META_SEPARATOR),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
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
     * 「到底了」布尔量之外，让加载触发**重新评估一次**的信号。
     *
     * ⚠️ 那个触发是**边沿触发**：到底 → 加载一页 → 用户还停在底部、布尔量仍是 true，
     * 于是不再发 —— 卡在那一页。筛选后一页只补进几条命中时必现（分页列表通用）。
     * 传「已加载到第几页」这类每次请求都会变的 key，追加完成后再评估一次即可。
     * 默认 `null` 不影响书架。
     */
    loadMoreKey: Any? = null,
    /**
     * 每行元信息的取法。
     *
     * **契约：返回 `null` 或空列表都表示「我不提供」**，由 [AlbumRow] 回落到
     * [defaultAlbumMeta]。调用方不用自己判空 —— 但**也别用空列表表示别的意思**，
     * 它和 `null` 是同一个语义。
     */
    metaOf: (AlbumBrief) -> List<String>? = { null },
    /** 每行的阅读进度 `0f..1f`。默认 null → 不画进度条。只有书架会传。 */
    progressOf: (AlbumBrief) -> Float? = { null },
    /**
     * 是否显示封面右上角那个 ♥ 角标（⬇ 角标不受它管，恒定显示）。
     *
     * 书架「收藏」tab 传 `false` —— 那一列每一本都是收藏过的，再给每张封面挂一个 ♥
     * 是纯噪声。其余调用点保持默认。
     */
    showFavoriteBadge: Boolean = true,
    /**
     * 多选态。**`null` = 不在多选态**；否则这一项前面会出现一个勾选框。
     * 见 [AlbumRow] 的同名参数。
     */
    selectedOf: (AlbumBrief) -> Boolean? = { null },
    /**
     * 长按某一行。**语义是「进详情页」** —— 只有书架「收藏 / 历史」列用，
     * 其余调用点不传即无长按。
     *
     * ⚠️ 正因为语义单一，长按也会走封面形变（见 `AlbumRow` 那处）。
     * 以后要加「长按进多选」这类**不导航**的长按，得先把形变摘出去。
     */
    onAlbumLongClick: ((AlbumBrief) -> Unit)? = null,
    /** 透传给 [AlbumRow] 的三个行内动作，见那边的说明。三个都为 `null` 时不渲染按钮行。 */
    onAddDownload: ((AlbumBrief) -> Unit)? = null,
    onAddFavorite: ((AlbumBrief) -> Unit)? = null,
    onRemoveFavorite: ((AlbumBrief) -> Unit)? = null,
    onManageGroups: ((AlbumBrief) -> Unit)? = null,
    /**
     * 入场批次。值一变就是「整批换新」，这一批按行错峰浮入一次 ——
     * 见 [AlbumsPageState.entryBatch]。
     *
     * 默认 `0` 只服务书架：那一列的数据在 Room Flow 上、没有「换条件」这回事，
     * 于是首次进页整批铺开一次，之后新增的条目各自浮入。
     */
    entryBatch: Int = 0,
    /** 点击时缩略图要不要飞。**书架那几列要传 `false`** —— 见 `AlbumRow` 的同名参数。 */
    clickMorph: Boolean = true,
) {
    val batch = rememberEntryBatch(entryBatch, albums)
    // 只在播的这段时间里挂图层，播完就摘掉 —— 常态下每行少一层。
    val entering by remember(batch.timeline) { derivedStateOf { batch.timeline.value < 1f } }
    val liftPx = with(LocalDensity.current) { Motion.EntryStagger.Lift.toPx() }

    if (onLoadMore != null) {
        val shouldLoadMore by remember {
            derivedStateOf {
                val last = state.layoutInfo.visibleItemsInfo.lastOrNull()?.index
                    ?: return@derivedStateOf false
                last >= state.layoutInfo.totalItemsCount - LOAD_MORE_THRESHOLD
            }
        }
        LaunchedEffect(state, loadMoreKey) {
            snapshotFlow { shouldLoadMore }.collect { if (it) onLoadMore() }
        }
    }

    // 一列铺满内容区时缩略图只占 100dp、右边剩 600dp+ 的文字区，一行读起来是
    // 「左边一张小图 + 一大片空白」。所以按**可用宽度**分列（见 [listColumns]）——
    // 手机上自然是一列，平板竖持 / 横屏是两列。
    BoxWithConstraints(modifier.fillMaxSize()) {
    val columns = listColumns(maxWidth)
    LazyColumn(
        state = state,
        modifier = Modifier.fillMaxSize(),
        // 上边 8 而不是 16：工具条那一排自己下面已经留了 8dp，合起来才是
        // chip 与第一张卡片之间那 16dp（见 `ListToolbar` 的「上下留白是两边分着给的」）。
        // 底部再加一层底栏浮层压住的高度（二级页里是 0）。
        contentPadding = PaddingValues(
            start = Spacing.lg,
            top = Spacing.sm,
            end = Spacing.lg,
            bottom = Spacing.lg + LocalBottomBarOverlap.current,
        ),
        // 每行是一张**独立**的 12dp 圆角卡，行间 8dp。
        // 原来是「整列一张大卡 + 2dp 缝」（外角 12 / 内角 4），一屏排下来像一堵墙。
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        if (header != null) {
            item { header() }
        }
        // 每 [columns] 条一行（见函数开头的说明）。`key` 取该行**第一条**的 id ——
        // 与网格一样按作品 id 记账，换条件整批换掉时 Compose 才知道谁是谁。
        items(
            count = (albums.size + columns - 1) / columns,
            key = { row -> albums[row * columns].id },
        ) { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                for (column in 0 until columns) {
                    val index = row * columns + column
                    if (index >= albums.size) {
                        // 末行只剩一条时补个空位，剩下那条才不会被拉成整行宽
                        Spacer(Modifier.weight(1f))
                        continue
                    }
                    val album = albums[index]
                    // ⚠️ `key` 不能省：循环次数会随档位变（单列 ↔ 两列），没有它 Compose
                    //    按位置复用，`remember` 的槽位会串到别的作品上。
                    key(album.id) {
                        // ⚠️ 必须包 `remember`，理由同 `AlbumGrid`：`isFresh` 是有副作用的记账。
                        //    key 里也必须带 `batch`（= 这一批），否则老项会被一起重新浮一遍。
                        val fresh = remember(album.id, batch) { batch.isFresh(album.id) }
                        AlbumRow(
                            album = album,
                            imgDomains = imgDomains,
                            onClick = { onAlbumClick(album) },
                            meta = metaOf(album),
                            progress = progressOf(album),
                            showFavoriteBadge = showFavoriteBadge,
                            selected = selectedOf(album),
                            // ⚠️ 显式绑 `cb`，理由同 `AlbumGrid`：嵌套的隐式 `it` 会静默指错对象。
                            onLongClick = onAlbumLongClick?.let { cb -> { cb(album) } },
                            onAddDownload = onAddDownload?.let { cb -> { cb(album) } },
                            onAddFavorite = onAddFavorite?.let { cb -> { cb(album) } },
                            onRemoveFavorite = onRemoveFavorite?.let { cb -> { cb(album) } },
                            onManageGroups = onManageGroups?.let { cb -> { cb(album) } },
                            clickMorph = clickMorph,
                            // 两列时平分列宽；单列时就是整行。
                            modifier = Modifier.weight(1f).then(
                                if (fresh && entering) {
                                    // 错峰按**行号**：两列时同一行的两条一起浮入。
                                    val r = if (batch.whole) row else 0
                                    Modifier.entryFloat(batch.timeline, r, liftPx)
                                } else {
                                    Modifier
                                },
                            ),
                        )
                    }
                }
            }
        }
        if (footer != null) {
            item {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { footer() }
            }
        }
    }
    }
}

/**
 * 列表行的默认元信息：`24P · 收藏：2734 · 上传：2024-09-17`。
 *
 * 缺项直接不出现 —— 和 `DetailScreen.detailMeta` 同一条规则。
 * 硬凑成固定几段的话，非排行页每一行都会挂一串「0」这种噪声。
 *
 * ## 什么时候写标签
 *
 * **值自带单位的（`24P`）不写，裸值（日期）必须写。** `24P` 是本 App 既有的写法
 * （封面的页数胶囊就是 `67P`），而一个光秃秃的 `2024-09-17` 分不出是上传时间还是
 * 书架里的收藏时间 —— 图标去掉之后，标签是它唯一的语义来源。
 *
 * ## 宽度
 *
 * 文字列约 239dp（卡片 363 − 缩略图 100 − 间隔 12 − 行右边距 12）。三段都在时
 * 约 213dp，放得下；再加一段就会从末尾开始省略，所以**别再往这里加东西**。
 *
 * ⚠️ **「0」和「没有」是两回事**：`favs` 为 `null` 时**不显示**。分类 / 搜索页拿到的
 * 就是 `null`（服务端不返回这个字段），写成 `?: 0` 会在每一行上陈述一个我们并不掌握
 * 的数字；排行榜的 `favs` 是真实值。
 *
 * ⚠️ `AlbumBrief.comments` / `rank` 仍然没有渲染出口（字段本身保留），
 * 哪天要加回来从 `AlbumRow` 的参数接，别顺手塞回这里。
 */
private fun defaultAlbumMeta(album: AlbumBrief): List<String> = listOfNotNull(
    pagesLabel(album.pages, album.is_series),
    album.favs?.let { "收藏：$it" },
    album.time.takeIf { it.isNotBlank() }?.let { "上传：$it" },
)
