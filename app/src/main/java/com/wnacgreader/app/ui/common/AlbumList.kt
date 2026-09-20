package com.wnacgreader.app.ui.common

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wnacgreader.app.data.api.coverUrl
import com.wnacgreader.app.data.api.dto.AlbumBrief
import com.wnacgreader.app.ui.theme.AppShapes
import com.wnacgreader.app.ui.theme.Sizes
import com.wnacgreader.app.ui.theme.Spacing


/**
 * 元信息行里图标的尺寸。
 *
 * 14sp 是这一行唯一能容下的尺寸：四个片段一共四个图标，每个再大 2sp
 * 就会把「只留数值」省下来的横向空间又吃回去。行内文字的 `labelSmall` 是 11sp。
 *
 * ⚠️ **必须是 `sp` 不是 `dp`**：这个值要喂给 `Placeholder`，而 `Placeholder`
 * 只认 `TextUnit`（它要跟着字号缩放，否则大字体下图标会比文字小一圈）。
 * 图标本身用 `Density.toDp()` 换算成 dp 再 `size()`，两边才是同一个物理尺寸。
 */
private val META_ICON_SIZE = 14.sp

/**
 * 元信息片段之间的间隔 + 图标与它自己的值之间的间隔。
 *
 * ⚠️ **两个都要有，而且后者要明显小于前者**：条目的分组靠这个差看出来 ——
 * 图标紧跟着自己的值（1 个空格），下一个片段才拉开（2 个空格）。
 * 曾经只有片段间隔、图标后面一个空格都没有，画出来是 `24P💬3♡2734`，
 * 和类别那行 `⌸ 同人誌／漢化`（有 `Spacing.xs`）也不是一套。
 *
 * 用空格串而不是 `Spacer`，是因为整行是一条 [AnnotatedString]（见 [MetaLine]）。
 * 11sp 下一个空格约 2.7dp，所以「1 + 2」两个级别的实得宽度约 2.7dp / 5.5dp。
 * **总数刻意和改之前（片段间 3 个空格）持平** —— 这一行的宽度已经很紧，
 * 补图标后的间隔不能顺手把整行撑宽。
 */
private const val META_GAP = "  "

/** 图标与它自己的值之间的间隔。理由见 [META_GAP]。 */
private const val META_ICON_GAP = " "

/**
 * 列表视图的加载更多阈值：距末尾还剩这么多条时触发。
 *
 * 和 [AlbumGrid] 的 `columns * 2` 不是一回事 —— 列表没有列数，硬套会算出 6 条。
 */
private const val LOAD_MORE_THRESHOLD = 5

/**
 * 列表行底部的一个元信息片段。
 *
 * 拆成片段而不是拼一个字符串，是因为**每一段前面要挂一个图标**：
 * 以前那行 `24P · 3 评论 · 收藏 2734 · 2024-09-17` 是一串等权重的小字，
 * 扫读时分不出哪段是什么。改成「图标 + 值」之后，图标承担了原来那两个字的信息，
 * 省下来的横向空间正好抵消封面从 56dp 一路涨到 88dp 的代价。
 *
 * [icon] 为 `null` 时只渲染文字 —— 调用方给的是自己的文案（书架那行「读到 12 / 67」）
 * 时用得上。
 */
data class AlbumMeta(val text: String, val icon: ImageVector? = null)

/**
 * 作品列表行 —— 网格卡片的信息量出口。
 *
 * 网格卡片塞不下 `pages` / `comments` / `time`，排行接口多给的 `favs`
 * 更是从来没露过面。这一行把它们都摊开：
 *
 * ```
 * ┌────────┬──────────────────────────────────────┐
 * │        │ 标题（16sp SemiBold，固定两行）        │
 * │▒ 封面 ▒ │ ≡ 24P  💬 3  ♡ 2734  📅 2024-09-17   │
 * │▒[同人誌]│ ▓▓▓▓▓░░░░░  读到 12/67（有进度才画）    │
 * └────────┴──────────────────────────────────────┘
 * ```
 *
 * ## 和网格卡片共用一套语言
 *
 * 类别**压在封面底部的胶囊里**（`AlbumCover.captionStart`），
 * 和网格卡片是同一个元素 —— 连着那条底部渐变一起。这一条不是装饰：
 * 网格卡片是「封面铺满 + 图上压字」，列表行如果还是「白卡 + 缩略图 + 深色小字」，
 * 同一个 App 切一下视图就成了两套设计。
 * 标题也相应从 14sp 常规提到 **16sp SemiBold** —— 网格那边是 14sp **Bold 白字**，
 * 字重层级要对得上。列表里没有图可压，就靠字号补回来。
 *
 * ⚠️ 列表行**不传 `title`**（88dp 的缩略图压不下标题），也不传 `captionEnd`
 * （页数在右栏的元信息行里已经有了）。
 *
 * ## 为什么左侧没有排名数字
 *
 * 榜单接口会返回 `rank`，这里**曾经**在封面左边渲染过。去掉了，两个理由：
 *
 * 1. **和列表位置重复。** 榜单本来就是按名次排的，第 3 行就是第 3 名 ——
 *    左边再写一个「3」，是在同一屏上把同一件事说两遍。
 * 2. **它是横向空间最紧的那一行唯一能省的开销。** 一个排名数字连间隔要吃掉
 *    36dp（这是 360dp 屏上元信息行唯一会溢出的场景）。去掉之后，
 *    这一行的宽度约束和分类页完全一致，不用再为它单独考虑排版。
 *
 * ⚠️ `AlbumBrief.rank` **字段本身还在**（接口仍会返回），只是不再有渲染出口。
 * 哪天要加回去，从 [AlbumRow] 的参数开始接，不要顺手塞进元信息行 ——
 * 那一行已经没有余量了。
 *
 * 标题强制走 [maskedTitle]、封面走 [AlbumCover] —— 和 [AlbumCard] 一样，
 * 两者都绕不过去，工作场合模式靠它们生效。
 *
 * @param meta 底部那行元信息。**返回 `null` 或空列表都表示「我不提供」**——
 *   两种都回落到 [defaultAlbumMeta]；回落之后仍为空则整行不渲染。
 * @param progress 阅读进度 `0f..1f`。非 `null` 就在元信息行下面补一条进度条。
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
    meta: List<AlbumMeta>? = null,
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
     * 这一行在整列里的位置。由 [AlbumList] 按 [settingsCardPosition] 算好传入。
     *
     * 列表的每一行是**同一张卡的一个分段** —— 首行圆上角、末行圆下角、中间行近直角，
     * 行与行之间靠 [Spacing.hairline]（2dp）的缝隙分隔。单独用 [AlbumRow] 时
     * 保持默认的 [SettingsCardPosition.SINGLE]（四角都圆）。
     */
    position: SettingsCardPosition = SettingsCardPosition.SINGLE,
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
) {
    val metaItems = meta?.takeIf { it.isNotEmpty() } ?: defaultAlbumMeta(album)

    val shape = groupedCardShape(position, ListCardCorner, ListCardInnerCorner)
    val ids = LocalLibraryIds.current

    var confirmBigDownload by remember { mutableStateOf(false) }

    // 行尾动作。**至多两项** —— 文字列只有约 195dp，三个按钮每个只剩 60dp，
    // 连两个字都放不下。
    val favorite = album.id in ids.favorites
    val rowActions = listOfNotNull(
        // 左：分组管理（收藏列）优先，其次是收藏开关。
        when {
            onManageGroups != null ->
                RowAction("分组", Icons.Outlined.Folder, onClick = onManageGroups)

            // 收藏是**双向开关**：两个方向都可点 —— 点「已收藏」就取消收藏，标签回到「收藏」。
            // ⚠️ 右边的下载**不是**：它只能加不能减，见参数说明。
            favorite && onRemoveFavorite != null ->
                RowAction("已收藏", Icons.Filled.Favorite, onClick = onRemoveFavorite)

            !favorite && onAddFavorite != null ->
                RowAction(
                    label = "收藏",
                    icon = Icons.Filled.FavoriteBorder,
                    onClick = onAddFavorite,
                )

            else -> null
        },
        // 右：下载。已经加过就**置灰报状态**，不给删除入口 —— 理由见参数说明。
        //
        // ⚠️ **已下载 与 已加入 是两档，不能合并成一个标签。**
        // 数据层的划分是现成的、而且互斥互补（见 `DownloadDao.observeDoneIds` /
        // `observeQueuedIds`）：`cached` = `status = 'DONE'`（文件在本机，能断网读），
        // `queued` = `status != 'DONE'`（含排队 / 下载中 / 暂停 / 失败，本机没有完整文件）。
        // 合并成「已加入」的话，用户分不出「这本我现在就能离线看」和「这本还在下」。
        onAddDownload?.let {
            when {
                album.id in ids.cached ->
                    RowAction("已下载", Icons.Filled.DownloadDone, enabled = false)

                album.id in ids.queued ->
                    RowAction("已加入", Icons.Filled.Download, enabled = false)

                else -> RowAction(
                    label = "下载",
                    icon = Icons.Outlined.Download,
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
                onClick = onClick,
                onLongClickLabel = onLongClick?.let { LONG_CLICK_LABEL },
                onLongClick = onLongClick,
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
        Row(
            modifier = Modifier.fillMaxWidth().padding(Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            // 默认 Top 对齐：文字可能比缩略图高，封面不能被拉长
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
                // 类别压在缩略图底部 —— **和网格卡片是同一套语言**（半透明黑胶囊 + 底部渐变）。
                // 它替代了原来右栏里那行 `MetaInline(Category, …)`：那条既和这里的胶囊重复，
                // 又让列表看起来像另一个 App（网格是"图上压字"，列表是"白卡配深色小字"）。
                // 传了它 `AlbumCover` 就会同时画上渐变，两边观感才接得上。
                captionStart = album.category.ifBlank { "未分类" },
                modifier = Modifier
                    .width(Sizes.ThumbRowTall)
                    .aspectRatio(Sizes.CoverAspect)
                    .clip(AppShapes.Cover),
            )

            Column(
                modifier = Modifier.weight(1f),
                // ⚠️ **8dp，不是 4dp**。缩略图 56→72dp 之后这一行的高度由封面
                // （100dp）决定，三行文字却只有 68~88dp —— 4dp 间距下它们会缩成
                // 一小坨挤在行顶，底下空出一大块，看着像没排版。
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Text(
                    text = maskedTitle(album.title, album.id, LocalWorkMode.current),
                    // 和网格卡片的标题同属一级：那边是 14sp Bold 白字压在图上，
                    // 这边没有图可压，就用更大一号 + 半粗把它拉到同一层级。
                    // 原来的 `bodyMedium`(14sp) 常规字重在列表里太轻，标题和元信息分不出主次。
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    // ⚠️ `minLines = 2`：标题占满两行，**行高才会恒定**。
                    // 只给 `maxLines` 的话，一行标题的行会比两行的矮一截 ——
                    // 那正是「有的卡片大有的卡片小」在列表形态下的版本。
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                // 一段都没有时**整行不渲染** —— 渲染一条空的 `Text` 仍会吃掉
                // 一行高度和内边距。书架的作品来自本地库，这几个字段一个都没有，
                // 一定会走到这一支。
                if (metaItems.isNotEmpty()) {
                    MetaLine(metaItems)
                }

                // 阅读进度。和下载页那条 `LinearProgressIndicator` 同款 ——
                // 「读到哪里了」和「下到哪里了」是同一类信息，不该长成两个样子。
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // 行尾的动作按钮。**多选态下一律不渲染** ——
                // 选中行的底色也是 `secondaryContainer`，按钮会融进底色；
                // 而且多选态下「点行 = 勾选」，整屏只该有一套操作。
                if (selected == null) {
                    RowActionBar(rowActions)
                }
            }
        }
    }

    // 超过阈值的作品加入队列前先报体积。对话框放在这一层（而不是 `RowActionBar` 里），
    // 因为它属于**一次动作**，不是按钮的常态。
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
 * 图标 + 文字的单行组合，样式固定为 `labelSmall`。图标为 `null` 时只渲染文字。
 *
 * `internal` 而不是 `private`：网格卡片的 `AlbumCard` 也用它，见 `AlbumGrid.kt`。
 */
@Composable
internal fun MetaInline(
    icon: ImageVector?,
    text: String,
    /**
     * 图标与文字的颜色。默认是次要文字色（列表行走这个）。
     *
     * ⚠️ 网格卡片要传**白色** —— 它的元信息压在封面底部的黑色渐变上，
     * 用主题的次要色会在深色封面上直接消失（同 `AlbumCover` 里角标用固定白的理由）。
     */
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val iconSize = with(LocalDensity.current) { META_ICON_SIZE.toDp() }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.padding(end = Spacing.xs).size(iconSize),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 元信息行：**一条 [Text]**，图标用 `inlineContent` 嵌进去，不是若干个 `Row` 拼的。
 *
 * ⚠️ **不能用 `Row` + 每段一个 `Spacer` + `Icon`**，两种写法都会坏：
 *
 * - 不给权重：整行宽度按内容自然展开。四个片段在 11sp 下约 208dp，而一台 360dp
 *   的屏上文字列只有 220dp（扣掉页边距 32、卡片内边距 24、封面 72、间距 12）——
 *   **稍有字号缩放就溢出**，而且 `Row` 溢出不省略，是被父容器直接裁掉半截。
 * - 给每段 `weight(1f, fill = false)`：权重是**均分**的，不考虑各段实际需要多少。
 *   日期那段的自然宽度约 80dp，只分到 1/4（约 64dp）时会被截成 `2024-09…`，
 *   **即使整行还有富余**。
 *
 * 放进 `AnnotatedString` 之后，占位符在排版里算一个字符，`Text` 的
 * `maxLines` / `overflow` 覆盖整行 —— 只有真的放不下时，才从末尾开始省略。
 *
 * `internal` 而不是 `private`：书架「已缓存」那一行也用它，见 `CachedTab.kt`。
 */
@Composable
internal fun MetaLine(items: List<AlbumMeta>) {
    val iconColor = MaterialTheme.colorScheme.onSurfaceVariant
    val iconSize = with(LocalDensity.current) { META_ICON_SIZE.toDp() }

    val inlineContent = remember(items, iconColor, iconSize) {
        items.mapIndexedNotNull { index, item ->
            item.icon?.let { icon ->
                metaKey(index) to InlineTextContent(
                    Placeholder(
                        width = META_ICON_SIZE,
                        height = META_ICON_SIZE,
                        // 居中对齐到文字中线。用 Top/Bottom 会和汉字错位得很难看
                        placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
                    ),
                    // `contentDescription = null`：这是装饰性图标，
                    // 它表达的意思紧跟着的文字已经说了一遍，读屏再念一遍是噪声
                ) { Icon(icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(iconSize)) }
            }
        }.toMap()
    }

    val text = remember(items) {
        buildAnnotatedString {
            items.forEachIndexed { index, item ->
                if (index > 0) append(META_GAP)
                if (item.icon != null) {
                    appendInlineContent(metaKey(index), META_ICON_ALTERNATE)
                    append(META_ICON_GAP)
                }
                append(item.text)
            }
        }
    }

    Text(
        text = text,
        inlineContent = inlineContent,
        style = MaterialTheme.typography.labelSmall,
        color = iconColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** `inlineContent` 的占位符 id。**按下标取**而不是按文案 —— 两段文案可能相同。 */
private fun metaKey(index: Int) = "albumMeta$index"

/**
 * 占位符的替代文本（`appendInlineContent` 的第二个参数）。
 *
 * 排版时这个区间会被整个换成图标，替代文本**不会画出来**；它只在读屏和
 * 「把 AnnotatedString 当普通字符串用」的场合出现。取零宽空格是为了让读屏
 * **什么都不念** —— 图标是装饰性的，它表达的意思紧跟其后的数字已经说了一遍，
 * 用 `"24P"` 当替代文本会让 TalkBack 念成「24P 24P」。
 */
private const val META_ICON_ALTERNATE = "​"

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
     * 每行元信息的取法。
     *
     * **契约：返回 `null` 或空列表都表示「我不提供」**，由 [AlbumRow] 回落到
     * [defaultAlbumMeta]。调用方不用自己判空 —— 但**也别用空列表表示别的意思**，
     * 它和 `null` 是同一个语义。
     */
    metaOf: (AlbumBrief) -> List<AlbumMeta>? = { null },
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
    /** 长按某一行。只有书架「收藏」tab 用，其余调用点不传即无长按。 */
    onAlbumLongClick: ((AlbumBrief) -> Unit)? = null,
    /**
     * 后面还有内容（分页未到底）。
     *
     * 为 `true` 时**最后一行不画下圆角**（当成 `MIDDLE`）—— 否则加载下一页的那一刻，
     * 行尾会先显示圆角、新条目到达后又变回方角，在列表底部闪一下。
     * 不分页的列（书架）保持默认 `false` 即可。
     */
    hasMore: Boolean = false,
    /** 透传给 [AlbumRow] 的三个行内动作，见那边的说明。三个都为 `null` 时不渲染按钮行。 */
    onAddDownload: ((AlbumBrief) -> Unit)? = null,
    onAddFavorite: ((AlbumBrief) -> Unit)? = null,
    onRemoveFavorite: ((AlbumBrief) -> Unit)? = null,
    onManageGroups: ((AlbumBrief) -> Unit)? = null,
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
        // 2dp：整列的每一行是**同一张卡的一个分段**，缝隙要窄到读得出「这是一张卡」。
        // 原来是 8dp —— 那是「一行一张独立卡片」的间距，换成分组之后会把卡拆散。
        verticalArrangement = Arrangement.spacedBy(Spacing.hairline),
    ) {
        if (header != null) {
            item { header() }
        }
        // 分段的圆角按位置算，所以要下标；`hasMore` 时最后一行当成中间段（不封底）。
        val segmentCount = if (hasMore) albums.size + 1 else albums.size
        itemsIndexed(albums, key = { _, album -> album.id }) { index, album ->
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
                position = settingsCardPosition(index, segmentCount),
                onAddDownload = onAddDownload?.let { cb -> { cb(album) } },
                onAddFavorite = onAddFavorite?.let { cb -> { cb(album) } },
                onRemoveFavorite = onRemoveFavorite?.let { cb -> { cb(album) } },
                onManageGroups = onManageGroups?.let { cb -> { cb(album) } },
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
 * 列表行的默认元信息：`24P` · `2734` · `2024-09-17`，每段带一个图标。
 *
 * 缺项直接不出现 —— 和 `DetailScreen.detailMeta` 同一条规则。
 * 硬凑成固定几段的话，非排行页每一行都会挂一串「0」这种噪声。
 *
 * ## 为什么不再写「3 评论」「收藏 2734」
 *
 * 图标已经把「这是什么」说完了，后面那两个字是重复的。省下来的横向空间
 * 正好抵消封面从 56dp 一路涨到 88dp 的代价 —— 两件事必须一起做，
 * 只放大封面不改文案的话，这一行会常年被省略号截断。
 *
 * ## 评论数已删（2026-09-20）
 *
 * 四段里它是信息量最低的一段：`0 评论` 很常见，而分类 / 搜索页服务端
 * 根本不返回这个字段。去掉之后一行剩下三段，明显宽松了。
 *
 * ⚠️ `AlbumBrief.comments` **字段本身保留**（它是接口文档的一部分），
 * 只是不再有渲染出口 —— 和 `AlbumBrief.rank` 的处理方式一致。
 * 哪天要加回来，从 `AlbumRow` 的参数接，别顺手塞回这里。
 *
 * ⚠️ **「0」和「没有」是两回事**，这里靠可空类型区分，具体见 `AlbumBrief` 的说明：
 *
 * - `favs` 为 `null` 时**不显示**。分类 / 搜索页拿到的就是 `null`（服务端不返回这个字段），
 *   写成 `?: 0` 会在每一行上陈述一个我们并不掌握的数字。排行页的 `favs` 是真实值，
 *   且榜单作品最低也几百，所以那样兜底**只会在分类页制造一整屏假的「0 收藏」**。
 *
 * 字段全空时返回空列表，由 [AlbumRow] 整行略过。
 */
private fun defaultAlbumMeta(album: AlbumBrief): List<AlbumMeta> = listOfNotNull(
    AlbumMeta("${album.pages}P", Icons.Outlined.Description).takeIf { album.pages > 0 },
    album.favs?.let { AlbumMeta("$it", Icons.Filled.FavoriteBorder) },
    album.time.takeIf { it.isNotBlank() }?.let { AlbumMeta(it, Icons.Outlined.CalendarToday) },
)
