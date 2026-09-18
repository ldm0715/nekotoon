package com.wnacgreader.app.ui.shelf

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.wnacgreader.app.data.db.DownloadEntity
import com.wnacgreader.app.ui.common.AlbumCover
import com.wnacgreader.app.ui.common.COVER_ASPECT
import com.wnacgreader.app.ui.common.EmptyBox
import com.wnacgreader.app.ui.common.LONG_CLICK_LABEL
import com.wnacgreader.app.ui.common.LocalWorkMode
import com.wnacgreader.app.ui.common.THUMB_WIDTH
import com.wnacgreader.app.ui.common.formatBytes
import com.wnacgreader.app.ui.common.maskedTitle
import com.wnacgreader.app.ui.theme.AppShapes
import com.wnacgreader.app.ui.theme.Spacing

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
 * 不用 `AlbumGrid` —— 网格卡片塞不下「N 页 · X MB」这行信息。
 * 封面仍然走 `AlbumCover` + `maskedTitle`，和别处保持同一套工作场合策略。
 */
@Composable
fun CachedTab(
    items: List<DownloadEntity>,
    imgDomains: List<String>,
    onOpen: (Long) -> Unit,
    /** 长按 = 看作品详情。点按是离线接着读，两者语义不同，见 [cachedSubtitle]。 */
    onOpenDetail: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) {
        EmptyBox(
            "还没有下载完成的内容。\n\n在「下载」页把书下完，这里就能断网读。",
            modifier,
        )
        return
    }

    var pendingDelete by remember { mutableStateOf<DownloadEntity?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(items, key = { it.aid }) { item ->
            CachedRow(
                item = item,
                imgDomains = imgDomains,
                onOpen = { onOpen(item.aid) },
                onOpenDetail = { onOpenDetail(item.aid) },
                onDelete = { pendingDelete = item },
            )
        }
    }

    // 删除不可逆 —— 这可能是用户唯一留存的一份内容
    pendingDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除缓存？") },
            text = {
                Text(
                    "会删掉《${maskedTitle(item.title, item.aid, LocalWorkMode.current)}》" +
                        "本机上的全部页图，删了要重新下。",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(item.aid)
                    pendingDelete = null
                }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun CachedRow(
    item: DownloadEntity,
    imgDomains: List<String>,
    onOpen: () -> Unit,
    onOpenDetail: () -> Unit,
    onDelete: () -> Unit,
) {
    // 同 `AlbumCard`：用**没有 `onClick` 的 `Surface`** 自己挂 `combinedClickable` ——
    // 在可点击的 `Surface` 外面再套一层，内层 `clickable` 会先把事件吃掉。
    // `clip` 必须在 `combinedClickable` **之前**，否则方形水波纹会盖在圆角外面。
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
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AlbumCover(
                coverUrl = coverUrl(item.cover, imgDomains),
                albumId = item.aid,
                iconSize = 20.dp,
                // 和 AlbumCard 一样用竖版封面比例，避免不同条目高度参差
                modifier = Modifier
                    .width(THUMB_WIDTH)
                    .aspectRatio(COVER_ASPECT)
                    .clip(AppShapes.Cover),
            )

            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(
                    text = maskedTitle(item.title, item.aid, LocalWorkMode.current),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = cachedSubtitle(item),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // 删除在**行尾**而不是封面下面独占一行。
            // 之前那个位置有两个毛病：把行高撑出一截，而且这个破坏性操作
            // 在视觉上是整行最显眼的元素 —— 打开这一页的人是想读书，不是想删书。
            //
            // `IconButton` 自己会吃掉点击，不会和外面 `combinedClickable` 的
            // 「点按阅读 / 长按详情」打架。
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "删除缓存",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * 行内的副标题：`12 页 · 3.4 MB`。
 *
 * ⚠️ 曾经末尾还有一句「· 点按离线阅读」。去掉有两个理由：
 * 72dp 封面 + 行尾那个 48dp 图标按钮之后，文字列只剩 200dp 出头，这句话
 * 必定换行；而且同一行右边已经有一个明确的操作按钮，再挂一句操作提示是冗余的。
 */
private fun cachedSubtitle(item: DownloadEntity): String {
    val size = if (item.bytes > 0) " · ${formatBytes(item.bytes)}" else ""
    return "${item.pageCount} 页$size"
}
