package com.nekotoon.app.ui.shelf

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.nekotoon.app.data.api.coverUrl
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.db.DoneRow
import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.data.prefs.AlbumViewMode
import com.nekotoon.app.ui.common.AlbumCard
import com.nekotoon.app.ui.common.AlbumCover
import com.nekotoon.app.ui.common.DEFAULT_COLUMNS
import com.nekotoon.app.ui.common.LONG_CLICK_LABEL
import com.nekotoon.app.ui.common.LocalBottomBarOverlap
import com.nekotoon.app.ui.common.LocalLibraryIds
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.lightButtonBorder
import com.nekotoon.app.ui.common.MetaLine
import com.nekotoon.app.ui.common.SecondaryButton
import com.nekotoon.app.ui.common.PrimaryButton
import com.nekotoon.app.ui.common.formatBytes
import com.nekotoon.app.ui.common.formatDate
import com.nekotoon.app.ui.common.maskedTitle
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing


/**
 * 书架「已缓存」tab。
 *
 * ## 为什么只有完成态
 *
 * 下载的**任务管理**（排队、开始、暂停、删任务）全在底部那个「下载」tab 里，
 * 这里只回答一个问题：**我本机上有哪些能断网读的书**。
 *
 * 以前这一栏是「缓存下载」，把任务控制（暂停 / 继续 / 取消）和内容浏览混在一个
 * 列表里，同一屏上既有「下到 37% 的」又有「下完的」，点一下的行为还不一样。
 * 拆开之后这里只有一个动作：点开读，或者删掉。
 *
 * ## 和下载页长成一个样子
 *
 * 列表行的形状**照抄 `DownloadsScreen.DownloadRow`**：缩略图在左，右边一列
 * 从上到下是「标题 → 信息 → 操作按钮」。同一件事（一本本机的书 + 它占多大 +
 * 能对它做什么）在两个页面表现成两样，用户就该怀疑它们是不是同一件事了。
 *
 * 差别只有两处，都是有理由的：
 * - **信息行**：下载页说进度（排队中 / 下载中 37/495），这里说**结果**
 *   （多少页 / 多大 / 什么时候下完的）。
 * - **主按钮是「阅读」而不是「暂停 / 开始」**：这一列里没有任务可管。
 *
 * ## 网格为什么不放按钮
 *
 * 网格卡片是「封面 + 卡片底面文字区」（见 `AlbumCard`），文字区只有 165~178dp 宽。
 * M3 按钮自带的左右内边距就有 48dp，一个「阅读」按钮连图标要 96dp —— 两个并排
 * 就是 200dp，放进网格里会挤成一团。
 *
 * 所以网格卡片只放信息，删除走**长按菜单**。列表视图有位置，仍然是两个按钮。
 */
@Composable
fun CachedTab(
    /** **已经过滤好的**（搜索在 `ShelfScreen` 做）。这里只负责画。 */
    items: List<DoneRow>,
    imgDomains: List<String>,
    viewMode: AlbumViewMode,
    /** 一条都没有时给谁看。搜索命中 0 和「一本都没下」不是同一句话，所以整块由调用方给。 */
    empty: @Composable () -> Unit,
    onClick: (Long) -> Unit,
    /** 多选态。**`null` = 不在多选态**；见 `AlbumRow` 的同名参数。 */
    selectedOf: (DoneRow) -> Boolean?,
    /**
     * 请求删除（单条或批量都走这里）。
     *
     * **确认对话框在 `ShelfScreen`**，不在这里 —— 批量删除的入口（底部操作条）
     * 在那边，单条删除的入口（行内按钮 / 网格长按菜单）在这边。
     * 两个入口共用一个对话框，比各开一个少一半重复、也不会出现两套措辞。
     */
    onRequestDelete: (List<Long>) -> Unit,
    /** 列表视图里长按 = 看作品详情（网格视图里长按是操作菜单）。 */
    onOpenDetail: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) {
        empty()
        return
    }

    if (viewMode == AlbumViewMode.LIST) {
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            // 和 `AlbumList` 一致：每行是一张**独立**的 12dp 圆角卡，行间 8dp。
            // 上边 8 而不是 16：工具条那一排自己下面已留了 8dp，合起来才是 16dp。
            // 底部再加一层底栏浮层压住的高度（二级页里是 0）。
            contentPadding = PaddingValues(
                start = Spacing.lg,
                top = Spacing.sm,
                end = Spacing.lg,
                bottom = Spacing.lg + LocalBottomBarOverlap.current,
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            items(items, key = { it.download.aid }) { row ->
                CachedRow(
                    item = row.download,
                    category = row.category,
                    progress = row.progress,
                    imgDomains = imgDomains,
                    selected = selectedOf(row),
                    onOpen = { onClick(row.download.aid) },
                    onOpenDetail = { onOpenDetail(row.download.aid) },
                    onDelete = { onRequestDelete(listOf(row.download.aid)) },
                )
            }
        }
    } else {
        LazyVerticalGrid(
            columns = GridCells.Fixed(DEFAULT_COLUMNS),
            modifier = modifier.fillMaxSize(),
            // 和 `AlbumGrid` 用同一套边距，否则书架这一列会比别的网格胖一圈
            // 底部再加一层底栏浮层压住的高度（二级页里是 0）。
            contentPadding = PaddingValues(
                start = Spacing.lg,
                top = Spacing.sm,
                end = Spacing.lg,
                bottom = Spacing.lg + LocalBottomBarOverlap.current,
            ),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            items(items, key = { it.download.aid }) { row ->
                CachedCard(
                    item = row.download,
                    category = row.category,
                    progress = row.progress,
                    imgDomains = imgDomains,
                    selected = selectedOf(row),
                    onOpen = { onClick(row.download.aid) },
                    onOpenDetail = { onOpenDetail(row.download.aid) },
                    onDelete = { onRequestDelete(listOf(row.download.aid)) },
                )
            }
        }
    }
}

/**
 * 列表行。形状和 `DownloadRow` 一致，见 `CachedTab` 的说明。
 *
 * ⚠️ 用**没有 `onClick` 的 `Surface`** 自己挂 `combinedClickable` ——
 * 在可点击的 `Surface` 外面再套一层，内层 `clickable` 会先把事件吃掉。
 * `clip` 必须在 `combinedClickable` **之前**，否则方形水波纹会盖在圆角外面。
 */
@Composable
private fun CachedRow(
    item: DownloadEntity,
    /** 作品类别，见 `DoneRow.category`。`null` = 库里没有，整块不显示。 */
    category: String?,
    /** 阅读进度 `0f..1f`。没读过就是 `null`，那时候不画进度条。 */
    progress: Float?,
    imgDomains: List<String>,
    /** 多选态。**`null` = 不在多选态**。 */
    selected: Boolean?,
    onOpen: () -> Unit,
    onOpenDetail: () -> Unit,
    onDelete: () -> Unit,
) {
    val shape = AppShapes.Card
    // 收藏角标。**下载 ≠ 收藏**，所以这个 ♥ 说的是这一页别处看不到的事
    // （这本在我的收藏里），不是冗余 —— 别拿「收藏」列那条「整列都是收藏过的」来类推。
    val favorites = LocalLibraryIds.current.favorites

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .combinedClickable(
                onClick = onOpen,
                onLongClickLabel = LONG_CLICK_LABEL,
                onLongClick = onOpenDetail,
            ),
        shape = shape,
        // 多选态下选中项换个底（同 `DownloadRow` / `AlbumRow`）
        color = if (selected == true) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
    ) {
        // 进度条挂在**卡片这一层**（不在右栏里）—— 它要横跨整张卡片的底边，
        // 两端由卡片自己的 `clip` 收口。见 `AlbumRow` 的说明。
        Box {
            // 缩略图出血贴死卡片左上角，行内没有左 / 上 / 下内边距 ——
            // 高度预算见 `AlbumRow` 的 KDoc，三处列表行是同一个形状。
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                verticalAlignment = Alignment.Top,
            ) {
                AlbumCover(
                    coverUrl = coverUrl(item.cover, imgDomains),
                    albumId = item.aid,
                    iconSize = Sizes.IconRow,
                    // 选中标记画在封面左上角，不另开一列（和列表行 / 网格卡片一致）
                    selected = selected,
                    // 收藏角标（右下角）。**不带 `cached`** —— 这一列每本都是下完的，
                    // 给每张封面挂一个 ⬇✓ 才是纯噪声（同网格卡片的 `showDownloadBadge = false`）。
                    favorite = item.aid in favorites,
                    // 类别压在缩略图底部 —— 和网格卡片、别的列表行是同一套语言。
                    // `null`（库里没有这一列的值）时**整块不显示**，不是「未分类」。
                    topEnd = category?.takeIf { it.isNotBlank() },
                    // 体积压在缩略图**左下角**。原来它挤在右栏那行元信息里
                    // （「N 页 · 12.3 MB · 下载：日期」），把最后那个日期顶出去了 ——
                    // 元信息行是一条 `bodySmall` 单行省略，三段里最长的那段先被吃掉。
                    // 放到封面上之后右栏只剩两段，日期回到了它该在的位置。
                    //
                    // ⚠️ 左下角同时是**多选标记**的位置，两个是并排的（标记在最左，
                    // 胶囊跟在它右边）—— 见 `AlbumCover` 里那条 `Row`。
                    bottomStartText = formatBytes(item.bytes),
                    // ⚠️ 不自己 `clip`：圆角唯一来源是卡片的 `clip(shape)`。
                    modifier = Modifier
                        .width(Sizes.ThumbRowTall)
                        .aspectRatio(Sizes.CoverAspect),
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = Spacing.sm, bottom = Spacing.sm, end = Spacing.md),
                    // 8dp：进度条搬出内容流之后放得下的间隙，见 `AlbumRow` 的高度预算。
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    // 标题排版**与列表行 `AlbumRow` 同一档**（`bodyMedium` + SemiBold + 两行固定）：
                    // 同一个 App 里「作品标题」不该因为页面不同而大一号小一号。
                    // ⚠️ `minLines = 2` 让行高恒定，否则一行标题的行会比两行标题的矮一截。
                    Text(
                        text = maskedTitle(item.title, item.aid, LocalWorkMode.current),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        minLines = 2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    MetaLine(
                        listOf(
                            "${item.pageCount} 页",
                            // 体积不在这里了 —— 它压在封面左下角（见上面 `bottomStartText`），
                            // 就是这一行三段里最长的那段，摆在这儿会把「下载：日期」顶掉。
                            "下载：${formatDate(item.updatedAt)}",
                        ),
                    )

                    // 左边是这一行的**主动作**（主色实心，一屏里主色只出现在这里），
                    // 右边是破坏性动作 —— 降权成浅描边，不再和主动作抢视觉重量。
                    // 两个按钮平分列宽、各占一半、高度压在 [Sizes.ButtonRow]（同 `RowActionBar`）。
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        PrimaryButton(
                            onClick = onOpen,
                            modifier = Modifier.weight(1f).height(Sizes.ButtonRow),
                            contentPadding = PaddingValues(horizontal = Spacing.md),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(Sizes.IconInline),
                            )
                            Spacer(Modifier.width(Spacing.xs))
                            Text("阅读", maxLines = 1)
                        }
                        SecondaryButton(
                            onClick = onDelete,
                            modifier = Modifier.weight(1f).height(Sizes.ButtonRow),
                            contentPadding = PaddingValues(horizontal = Spacing.sm),
                            border = lightButtonBorder(),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(Sizes.IconInline),
                            )
                            Spacer(Modifier.width(Spacing.xs))
                            Text("删除", maxLines = 1)
                        }
                    }
                }
            }

            // 阅读进度。**不占内容流**：横铺在卡片底边上，起点贴封面的右缘
            // （不是卡片左缘），右端铺到卡片右缘由圆角收口 —— 两端理由见 `AlbumRow`。
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(start = Sizes.ThumbRowTall)
                        .height(Sizes.ProgressSlot),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    trackColor = MaterialTheme.colorScheme.outlineVariant,
                )
            }
        }
    }
}

/**
 * 网格卡片。**不放按钮**（网格里放不下两个按钮），删除改走长按菜单。
 *
 * ## 直接用 `AlbumCard`，不自己画
 *
 * 早先这是第三份卡片实现，高度跟着内容走 —— 同一个网格里高矮不一，
 * 正是 [AlbumCard] 早就消掉的那个问题。现在换成共用的 [AlbumCard]：
 * 封面 + 卡片底面固定两行的标题区，**高度恒定**。
 *
 * 两处刻意的入参：
 * - `topEnd` 取库里 JOIN 出来的类别；**取不到就不显示**（不是「未分类」）。
 *   页数仍然走 `topStart`（`67P`），和别处一致。
 * - `showDownloadBadge = false` —— 这一列每一本都下完了，⬇✓ 是纯噪声。
 *
 * ⚠️ 网格卡**没有元信息行**了：大小和日期只剩列表视图里有（见 `CachedRow`）。
 */
@Composable
private fun CachedCard(
    item: DownloadEntity,
    /** 作品类别，见 `DoneRow.category`。`null` = 库里没有，整块不显示。 */
    category: String?,
    /** 阅读进度 `0f..1f`。没读过就是 `null`，那时候不画进度条。 */
    progress: Float?,
    imgDomains: List<String>,
    /** 多选态。**`null` = 不在多选态**。 */
    selected: Boolean?,
    onOpen: () -> Unit,
    onOpenDetail: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }

    // 菜单要有锚点才挂在卡片旁边而不是屏幕角落
    Box {
        AlbumCard(
            album = item.toCardAlbum(),
            imgDomains = imgDomains,
            onClick = onOpen,
            onLongClick = { menuOpen = true },
            selected = selected,
            progress = progress,
            // 类别：库里取得到就显示，取不到**整块不显示**（不是「未分类」）——
            // 那张表由详情页 / 阅读器写，理论上仍可能没有。
            category = category?.takeIf { it.isNotBlank() },
            showDownloadBadge = false,
        )

        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text("阅读", maxLines = 1) },
                onClick = {
                    menuOpen = false
                    onOpen()
                },
            )
            DropdownMenuItem(
                text = { Text("查看详情") },
                onClick = {
                    menuOpen = false
                    onOpenDetail()
                },
            )
            DropdownMenuItem(
                text = { Text("删除", maxLines = 1) },
                onClick = {
                    menuOpen = false
                    onDelete()
                },
            )
        }
    }
}

/**
 * `DownloadEntity` → [AlbumBrief]，只为喂给 [AlbumCard]。
 *
 * `category` 留空（本地库没这一列），调用方传 `topEnd = null` 把它整块关掉。
 * `pages` 用 `pageCount` —— 封面右下角那个 `67P` 胶囊要它。
 */
private fun DownloadEntity.toCardAlbum() = AlbumBrief(
    id = aid,
    title = title,
    cover = cover,
    pages = pageCount,
)
