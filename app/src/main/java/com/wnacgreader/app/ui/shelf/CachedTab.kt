package com.wnacgreader.app.ui.shelf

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wnacgreader.app.data.api.coverUrl
import com.wnacgreader.app.data.db.DoneRow
import com.wnacgreader.app.data.db.DownloadEntity
import com.wnacgreader.app.data.prefs.AlbumViewMode
import com.wnacgreader.app.ui.common.AlbumCover
import com.wnacgreader.app.ui.common.AlbumMeta
import com.wnacgreader.app.ui.common.COVER_ASPECT
import com.wnacgreader.app.ui.common.DEFAULT_COLUMNS
import com.wnacgreader.app.ui.common.EmptyBox
import com.wnacgreader.app.ui.common.LONG_CLICK_LABEL
import com.wnacgreader.app.ui.common.LocalWorkMode
import com.wnacgreader.app.ui.common.MetaInline
import com.wnacgreader.app.ui.common.PrimaryButton
import com.wnacgreader.app.ui.common.SecondaryButton
import com.wnacgreader.app.ui.common.THUMB_WIDTH_TALL
import com.wnacgreader.app.ui.common.formatBytes
import com.wnacgreader.app.ui.common.formatDate
import com.wnacgreader.app.ui.common.maskedTitle
import com.wnacgreader.app.ui.theme.AppShapes
import com.wnacgreader.app.ui.theme.Spacing

/** 行内按钮上那个图标的边长。和下载页同一档，见 `DownloadsScreen.BUTTON_ICON_SIZE`。 */
private val BUTTON_ICON_SIZE = 16.dp

/** 网格卡片上信息的图标边长。和 `AlbumRow` 的元信息图标同一档。 */
private val CARD_ICON_SIZE = 14.dp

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
 * 卡片只有约 115.7dp 宽，扣掉内边距剩 99.7dp。M3 按钮自带的左右内边距就有 48dp，
 * 一个「阅读」按钮连图标要 96dp —— 两个并排就是 200dp，**三列网格里物理上放不下**。
 *
 * 所以网格卡片只放信息，删除走**长按菜单**。列表视图有位置，仍然是两个按钮。
 */
@Composable
fun CachedTab(
    /** **已经过滤好的**（搜索在 `ShelfScreen` 做）。这里只负责画。 */
    items: List<DoneRow>,
    imgDomains: List<String>,
    viewMode: AlbumViewMode,
    /** 一条都没有时给谁看。搜索命中 0 和「一本都没下」不是同一句话。 */
    emptyText: String,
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
        EmptyBox(emptyText, modifier)
        return
    }

    if (viewMode == AlbumViewMode.LIST) {
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(items, key = { it.download.aid }) { row ->
                CachedRow(
                    item = row.download,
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
            contentPadding = PaddingValues(Spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            items(items, key = { it.download.aid }) { row ->
                CachedCard(
                    item = row.download,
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
    /** 阅读进度 `0f..1f`。没读过就是 `null`，那时候不画进度条。 */
    progress: Float?,
    imgDomains: List<String>,
    /** 多选态。**`null` = 不在多选态**。 */
    selected: Boolean?,
    onOpen: () -> Unit,
    onOpenDetail: () -> Unit,
    onDelete: () -> Unit,
) {
    val shape = MaterialTheme.shapes.medium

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
        Row(
            modifier = Modifier.fillMaxWidth().padding(Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            // Top 而不是 Center，同 `DownloadRow`：这一列的高度由文字和按钮决定，
            // 封面和标题的**上沿**对齐比「封面在行里居中」更重要。
            verticalAlignment = Alignment.Top,
        ) {
            AlbumCover(
                coverUrl = coverUrl(item.cover, imgDomains),
                albumId = item.aid,
                iconSize = 20.dp,
                // 选中标记画在封面左上角，不另开一列（和列表行 / 网格卡片一致）
                selected = selected,
                // 和 AlbumCard 一样用竖版封面比例，避免不同条目高度参差
                modifier = Modifier
                    .width(THUMB_WIDTH_TALL)
                    .aspectRatio(COVER_ASPECT)
                    .clip(AppShapes.Cover),
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Text(
                    text = maskedTitle(item.title, item.aid, LocalWorkMode.current),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                MetaInline(
                    icon = Icons.AutoMirrored.Outlined.MenuBook,
                    text = "${item.pageCount} 页 · ${formatBytes(item.bytes)} · " +
                        formatDate(item.updatedAt),
                )

                // 阅读进度。和书架的另外两列、以及下载页那条是同一条
                // `LinearProgressIndicator` —— 「读到哪里了」和「下到哪里了」
                // 是同一类信息，不该长成三个样子。
                // 没读过的行**不画**（`progress` 为 null），理由见 `DoneRow.progress`。
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // 和下载页同一对按钮的分工：左边是这一行的主动作（填充主色），
                // 右边是破坏性动作（描边中性色）。下载页左边是「暂停 / 开始」，
                // 这里没有任务可管，所以是「阅读」。
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    PrimaryButton(onClick = onOpen, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(BUTTON_ICON_SIZE),
                        )
                        Spacer(Modifier.width(Spacing.xs))
                        Text("阅读")
                    }
                    SecondaryButton(onClick = onDelete, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(BUTTON_ICON_SIZE),
                        )
                        Spacer(Modifier.width(Spacing.xs))
                        Text("删除")
                    }
                }
            }
        }
    }
}

/**
 * 网格卡片。**不放按钮**，理由见 [CachedTab] —— 三列网格里放不下两个按钮，
 * 删除改走长按菜单。
 *
 * 形状照抄 `AlbumCard`（出血封面 + 文字区 + 卡片底），信息一项一行 ——
 * 卡片只有 100dp 宽的文字区，几项并排一定会被省略号截。
 */
@Composable
private fun CachedCard(
    item: DownloadEntity,
    /** 阅读进度 `0f..1f`。没读过就是 `null`，那时候不画进度条。 */
    progress: Float?,
    imgDomains: List<String>,
    /** 多选态。**`null` = 不在多选态**。 */
    selected: Boolean?,
    onOpen: () -> Unit,
    onOpenDetail: () -> Unit,
    onDelete: () -> Unit,
) {
    val shape = MaterialTheme.shapes.medium
    var menuOpen by remember { mutableStateOf(false) }

    // 菜单要有锚点才挂在卡片旁边而不是屏幕角落
    Box {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .combinedClickable(
                    onClick = onOpen,
                    onLongClickLabel = LONG_CLICK_LABEL,
                    onLongClick = { menuOpen = true },
                ),
            shape = shape,
            color = if (selected == true) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ) {
            Column {
                AlbumCover(
                    coverUrl = coverUrl(item.cover, imgDomains),
                    albumId = item.aid,
                    // 选中标记画在封面左上角 —— 同 `AlbumCard`，
                    // 具体形状在 `AlbumCover.CoverCheckMark`
                    selected = selected,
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
                        text = maskedTitle(item.title, item.aid, LocalWorkMode.current),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    cardMeta(item).forEach { meta ->
                        MetaInline(icon = meta.icon, text = meta.text)
                    }
                    if (progress != null) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text("阅读") },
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
                text = { Text("删除") },
                onClick = {
                    menuOpen = false
                    onDelete()
                },
            )
        }
    }
}

/**
 * 卡片上的信息，一项一行。
 *
 * 列表行那种「页数 · 大小 · 日期」拼成一条在这里不行：卡片文字区只有约 100dp，
 * 那一条要 190dp 出头，日期必定被省略号吃掉。
 */
private fun cardMeta(item: DownloadEntity): List<AlbumMeta> = listOf(
    AlbumMeta("${item.pageCount} 页", Icons.AutoMirrored.Outlined.MenuBook),
    AlbumMeta(formatBytes(item.bytes), Icons.Outlined.Storage),
    // `updatedAt` 对 DONE 就是下完那一刻（`DownloadRepo.markDone` 写的），
    // 所以它就是下载日期
    AlbumMeta(formatDate(item.updatedAt), Icons.Outlined.DownloadDone),
)
