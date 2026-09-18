package com.wnacgreader.app.ui.downloads

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.data.api.coverUrl
import com.wnacgreader.app.data.db.DownloadEntity
import com.wnacgreader.app.data.db.DownloadStatus
import com.wnacgreader.app.ui.common.AlbumCover
import com.wnacgreader.app.ui.common.COVER_ASPECT
import com.wnacgreader.app.ui.common.ChipButton
import com.wnacgreader.app.ui.common.EmptyBox
import com.wnacgreader.app.ui.common.LocalWorkMode
import com.wnacgreader.app.ui.common.PrimaryButton
import com.wnacgreader.app.ui.common.SecondaryButton
import com.wnacgreader.app.ui.common.THUMB_WIDTH
import com.wnacgreader.app.ui.common.TOOLBAR_HEIGHT
import com.wnacgreader.app.ui.common.maskedTitle
import com.wnacgreader.app.ui.common.statusText
import com.wnacgreader.app.ui.theme.AppShapes
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 下载页。底部导航的第三个 tab。
 *
 * ## 这一页只有队列
 *
 * 列表 = **所有还没下完的**（`observeQueue()`）。下完的会自己从这里消失，
 * 去书架「已缓存」那一栏（`observeDone()`）—— 队列会排空。
 * 所以这里没有「已下载 / 未下载」的分栏：**能出现在这一页的本来就是未下载的**，
 * 分栏等于给自己出一个永远空一半的选择题。
 *
 * ## 加入队列 ≠ 开始下载
 *
 * 详情页那个开关只把书写进队列（状态 `PAUSED`），要在这里点「开始」才真跑。
 * 头部那行说明就是在讲这件事 —— 不写的话用户会以为点了下载没反应。
 */
@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel,
    imgDomains: List<String>,
    /** 队列里点一下就是去看这本的详情 —— 下完的已经不在这一页了。 */
    onOpenDetail: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // null = 没有待确认的删除；非空 = 要删的那几个（单条删除就是只有一个元素的列表）
    var pendingDelete by remember { mutableStateOf<List<Long>?>(null) }

    Column(modifier.fillMaxSize()) {
        DownloadsHeader()

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        DownloadsToolbar(
            selecting = state.selecting,
            selectedCount = state.selectedCount,
            allSelected = state.allSelected,
            onStartAll = viewModel::startAll,
            onPauseAll = viewModel::pauseAll,
            onToggleSelecting = { viewModel.setSelecting(!state.selecting) },
            onToggleSelectAll = viewModel::toggleSelectAll,
        )

        Box(Modifier.weight(1f)) {
            if (state.queue.isEmpty()) {
                EmptyBox(
                    "队列是空的。\n\n在作品详情页右上角点「下载」把书加进队列，" +
                        "下完的会出现在书架的「已缓存」里。",
                    Modifier.fillMaxSize(),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(state.queue, key = { it.aid }) { item ->
                        DownloadRow(
                            item = item,
                            imgDomains = imgDomains,
                            selecting = state.selecting,
                            selected = item.aid in state.selected,
                            onClick = {
                                // 队列里点一下就是看这本 —— 下完了才可能进阅读器，
                                // 但下完的已经不在这一页了，所以这里统一去详情页
                                if (state.selecting) {
                                    viewModel.toggleSelection(item.aid)
                                } else {
                                    onOpenDetail(item.aid)
                                }
                            },
                            onStart = { viewModel.start(item.aid) },
                            onPause = { viewModel.pause(item.aid) },
                            onDelete = { pendingDelete = listOf(item.aid) },
                        )
                    }
                }
            }
        }

        if (state.selecting) {
            SelectionActions(
                selectedCount = state.selectedCount,
                startableCount = state.startableCount,
                onStart = viewModel::startSelected,
                onDelete = { pendingDelete = state.selected.toList() },
            )
        }
    }

    pendingDelete?.let { aids ->
        DeleteDialog(
            aids = aids,
            items = state.queue,
            onConfirm = {
                viewModel.removeMany(aids)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
    }
}

@Composable
private fun DownloadsHeader() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = Spacing.lg, vertical = Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Text("下载", style = MaterialTheme.typography.titleLarge)
        Text(
            text = "在详情页加进队列只是排队，这里点「开始」才会真下。下完的会去书架的「已缓存」。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 全局操作 + 多选键。
 *
 * 「全部开始 / 全部暂停」占的就是**原来那两个筛选按钮的位置** —— 筛选没了之后
 * 左半边空出来，正好是两个全页操作该待的地方：它们管的是整条队列，
 * 和列表项的层级不一样，塞进头部块会和标题抢。
 *
 * 多选态下整行换成「已选 N 项 + 全选 + 退出」—— 这时全局按钮先让位，
 * 用户正在做的是一次具体的选择，不是整页操作。
 */
@Composable
private fun DownloadsToolbar(
    selecting: Boolean,
    selectedCount: Int,
    allSelected: Boolean,
    onStartAll: () -> Unit,
    onPauseAll: () -> Unit,
    onToggleSelecting: () -> Unit,
    onToggleSelectAll: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(TOOLBAR_HEIGHT)
            .padding(horizontal = Spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) {
            Text(
                text = "已选 $selectedCount 项",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onToggleSelectAll) {
                Text(if (allSelected) "取消全选" else "全选")
            }
        } else {
            // 和别处的 chip 同款：这里借的是形状和触达高度，不是「选中态」语义，
            // 所以 selected 恒为 false（动作按钮没有开/关）
            ChipButton(label = "全部开始", selected = false, onClick = onStartAll)
            ChipButton(label = "全部暂停", selected = false, onClick = onPauseAll)
            Spacer(Modifier.weight(1f))
        }

        IconButton(onClick = onToggleSelecting) {
            Icon(
                // 图标显示的是**点下去会变成什么**，见 ListToolbar 里的同一约定
                imageVector = if (selecting) Icons.Filled.Close else Icons.Filled.Checklist,
                contentDescription = if (selecting) "退出多选" else "多选",
            )
        }
    }
}

@Composable
private fun SelectionActions(
    selectedCount: Int,
    startableCount: Int,
    onStart: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            // 选中的都是已经在排队 / 正在下的时它没东西可做 —— 禁用比点了没反应诚实
            PrimaryButton(
                onClick = onStart,
                modifier = Modifier.weight(1f),
                enabled = startableCount > 0,
            ) { Text("开始下载") }

            SecondaryButton(
                onClick = onDelete,
                modifier = Modifier.weight(1f),
                enabled = selectedCount > 0,
            ) { Text("删除") }
        }
    }
}

@Composable
private fun DownloadRow(
    item: DownloadEntity,
    imgDomains: List<String>,
    selecting: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        // 多选态给选中项换个底 —— 只靠左边那个勾选框，滚起来很容易看漏
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selecting) {
                    Checkbox(
                        checked = selected,
                        // 整行已经是点击目标了，勾选框自己不接事件 ——
                        // 否则「点框」和「点行」是两条会打架的路径
                        onCheckedChange = null,
                    )
                }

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

                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = maskedTitle(item.title, item.aid, LocalWorkMode.current),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = item.statusText(),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (item.status == DownloadStatus.FAILED) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }

            // 「等待下载」不画进度条 —— 它没在动，画一条停住的条会让人以为卡住了。
            // 但已经下了一部分的（暂停时）画出来是有意义的：知道进度到哪了。
            if (item.status == DownloadStatus.RUNNING ||
                (item.status == DownloadStatus.PAUSED && item.doneCount > 0)
            ) {
                LinearProgressIndicator(
                    progress = { item.progress },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // 多选态下整屏只该有一套操作 —— 每行再挂一排按钮会打乱「点行 = 勾选」
            if (!selecting) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    // 下载页里不会出现 DONE（它已经从列表里消失），但枚举要写全
                    when (item.status) {
                        DownloadStatus.RUNNING, DownloadStatus.QUEUED ->
                            TextButton(onClick = onPause) { Text("暂停") }

                        DownloadStatus.PAUSED, DownloadStatus.FAILED,
                        DownloadStatus.CANCELLED, DownloadStatus.DONE,
                        -> TextButton(onClick = onStart) { Text("开始") }
                    }
                    TextButton(onClick = onDelete) { Text("删除") }
                }
            }
        }
    }
}

@Composable
private fun DeleteDialog(
    aids: List<Long>,
    items: List<DownloadEntity>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    // ⚠️ 不可逆 —— 这可能是用户唯一留存的一份内容
    val titles = aids.mapNotNull { aid -> items.firstOrNull { it.aid == aid }?.title }
    val mode = LocalWorkMode.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (aids.size == 1) "删除这条下载？" else "删除这 ${aids.size} 条？") },
        text = {
            Text(
                when {
                    aids.size == 1 && titles.size == 1 ->
                        "会把《${maskedTitle(titles.first(), aids.first(), mode)}》移出队列，" +
                            "已下好的页图一起删掉，删了要重新下。"

                    else -> "会把选中的移出队列，已下好的页图一起删掉，删了要重新下。"
                },
            )
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("删除") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
