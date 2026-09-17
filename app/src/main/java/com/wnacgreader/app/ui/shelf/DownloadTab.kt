package com.wnacgreader.app.ui.shelf

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.wnacgreader.app.data.api.coverUrl
import com.wnacgreader.app.data.db.DownloadEntity
import com.wnacgreader.app.data.db.DownloadStatus
import com.wnacgreader.app.ui.common.EmptyBox
import com.wnacgreader.app.ui.common.LocalWorkMode
import com.wnacgreader.app.ui.common.imagesSuppressed
import com.wnacgreader.app.ui.common.maskedTitle
import com.wnacgreader.app.ui.common.workSafeImageModel

/**
 * 书架「缓存下载」tab。
 *
 * 不用 `AlbumGrid` —— 这里要进度条和一排操作按钮，网格卡片塞不下。
 * 封面仍然走 `workSafeImageModel` + `maskedTitle`，和别处保持同一套工作场合策略。
 */
@Composable
fun DownloadTab(
    items: List<DownloadEntity>,
    imgDomains: List<String>,
    onOpen: (Long) -> Unit,
    onPause: (Long) -> Unit,
    onResume: (DownloadEntity) -> Unit,
    onCancel: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) {
        EmptyBox(
            "还没有下载内容。\n\n在作品详情页点「下载」，下完就能断网看。",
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
            DownloadRow(
                item = item,
                imgDomains = imgDomains,
                onOpen = { onOpen(item.aid) },
                onPause = { onPause(item.aid) },
                onResume = { onResume(item) },
                onCancel = { onCancel(item.aid) },
                onDelete = { pendingDelete = item },
            )
        }
    }

    // 删除不可逆 —— 这可能是用户唯一留存的一份内容
    pendingDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除下载？") },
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
private fun DownloadRow(
    item: DownloadEntity,
    imgDomains: List<String>,
    onOpen: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        // 下载完成的点进去直接离线阅读；其它状态点了没意义，所以只给终态挂点击
        onClick = { if (item.status == DownloadStatus.DONE) onOpen() },
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    // 和 AlbumCard 一样用竖版封面比例，避免不同条目高度参差
                    modifier = Modifier
                        .width(56.dp)
                        .aspectRatio(0.72f)
                        .clip(MaterialTheme.shapes.small),
                    color = MaterialTheme.colorScheme.outlineVariant,
                ) {
                    if (imagesSuppressed(LocalWorkMode.current)) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("#${item.aid}", style = MaterialTheme.typography.labelSmall)
                        }
                    } else {
                        AsyncImage(
                            model = workSafeImageModel(coverUrl(item.cover, imgDomains)),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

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

            if (item.status == DownloadStatus.RUNNING || item.status == DownloadStatus.PAUSED) {
                LinearProgressIndicator(
                    progress = { item.progress },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                when (item.status) {
                    DownloadStatus.RUNNING, DownloadStatus.QUEUED ->
                        ActionButton("暂停", onPause)

                    DownloadStatus.PAUSED, DownloadStatus.FAILED, DownloadStatus.CANCELLED ->
                        ActionButton("继续", onResume)

                    DownloadStatus.DONE -> Unit
                }
                if (item.status.isActive) {
                    ActionButton("取消", onCancel)
                }
                ActionButton("删除", onDelete)
            }
        }
    }
}

@Composable
private fun ActionButton(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(label) }
}

private fun DownloadEntity.statusText(): String = when (status) {
    DownloadStatus.QUEUED -> "排队中"
    DownloadStatus.RUNNING ->
        "下载中 ${doneCount} / $pageCount${if (bytes > 0) "（${formatBytes(bytes)}）" else ""}"
    DownloadStatus.PAUSED -> "已暂停 ${doneCount} / $pageCount"
    DownloadStatus.DONE -> "已完成 · $pageCount 页 · ${formatBytes(bytes)} · 点按离线阅读"
    DownloadStatus.FAILED -> "失败：${error ?: "未知原因"}"
    DownloadStatus.CANCELLED -> "已取消 ${doneCount} / $pageCount"
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.2f GB".format(bytes.toDouble() / (1L shl 30))
    bytes >= 1L shl 20 -> "%.1f MB".format(bytes.toDouble() / (1L shl 20))
    bytes >= 1L shl 10 -> "%.0f KB".format(bytes.toDouble() / (1L shl 10))
    else -> "$bytes B"
}
