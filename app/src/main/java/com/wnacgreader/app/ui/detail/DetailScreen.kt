package com.wnacgreader.app.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.wnacgreader.app.data.api.coverUrl
import com.wnacgreader.app.data.api.dto.AlbumDetail
import com.wnacgreader.app.data.db.DownloadEntity
import com.wnacgreader.app.data.db.DownloadStatus
import com.wnacgreader.app.ui.common.ErrorBox
import com.wnacgreader.app.ui.common.LoadingBox
import com.wnacgreader.app.ui.common.LocalWorkMode
import com.wnacgreader.app.ui.common.maskedTitle
import com.wnacgreader.app.ui.common.workSafeImageModel

/** 超过这个页数就先弹体积确认。495 页的样本实测约 280MB。 */
private const val BIG_ALBUM_PAGES = 200

@Composable
fun DetailScreen(
    viewModel: DetailViewModel,
    imgDomains: List<String>,
    onRead: (AlbumDetail) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    when {
        state.error != null -> ErrorBox(state.error!!, onRetry = viewModel::load, modifier = modifier)
        state.detail == null -> LoadingBox(modifier)
        else -> DetailContent(
            detail = state.detail!!,
            imgDomains = imgDomains,
            favorite = state.favorite,
            resumePage = state.resumePage,
            download = state.download,
            onToggleFavorite = viewModel::toggleFavorite,
            onStartDownload = viewModel::startDownload,
            onPauseDownload = viewModel::pauseDownload,
            onCancelDownload = viewModel::cancelDownload,
            onRead = onRead,
            modifier = modifier,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailContent(
    detail: AlbumDetail,
    imgDomains: List<String>,
    favorite: Boolean,
    resumePage: Int?,
    download: DownloadEntity?,
    onToggleFavorite: () -> Unit,
    onStartDownload: () -> Unit,
    onPauseDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onRead: (AlbumDetail) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 大本子先问一句：495 页 ≈ 280MB，写进内部存储前该让用户知道
    var confirmBig by remember { mutableStateOf(false) }

    if (confirmBig) {
        AlertDialog(
            onDismissRequest = { confirmBig = false },
            title = { Text("下载整本？") },
            text = {
                Text(
                    "这本有 ${detail.pages} 页，按每页平均 0.5 MB 估算约 " +
                        "${detail.pages / 2} MB，会存进应用私有目录。",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmBig = false
                    onStartDownload()
                }) { Text("下载") }
            },
            dismissButton = {
                TextButton(onClick = { confirmBig = false }) { Text("取消") }
            },
        )
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 信息卡片：白底圆角，靠页面灰底形成层次
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Surface(
                        modifier = Modifier
                            .width(126.dp)
                            .aspectRatio(0.72f)
                            .clip(MaterialTheme.shapes.small),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    ) {
                        AsyncImage(
                            // cover 原始域名 *.wnacg.download 是 NXDOMAIN，先换域名，
                            // 再按工作场合模式决定原图 / 马赛克 / 不发请求
                            model = workSafeImageModel(coverUrl(detail.cover, imgDomains)),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            maskedTitle(detail.title, detail.id, LocalWorkMode.current),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            "${detail.category.ifBlank { "未分类" }} · ${detail.pages}P · ${detail.time}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (detail.author.isNotBlank()) {
                            Text(
                                "作者：${detail.author}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        // 收藏是**纯本地**的：匿名访问拿不到服务端的 fav_add/fav_del，
                        // 所以别去读 detail.faved（恒为 0）
                        IconButton(onClick = onToggleFavorite) {
                            Icon(
                                imageVector = if (favorite) {
                                    Icons.Filled.Favorite
                                } else {
                                    Icons.Filled.FavoriteBorder
                                },
                                contentDescription = if (favorite) "取消收藏" else "收藏",
                                tint = if (favorite) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                }

                // 一本作品 = 一个平铺的图片列表，API 没有章节概念（用 495 页样本核实过）
                Button(
                    onClick = { onRead(detail) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        if (resumePage != null) {
                            "继续阅读（第 ${resumePage + 1} / ${detail.pages} 页）"
                        } else {
                            "开始阅读（${detail.pages} 页）"
                        },
                    )
                }

                DownloadButton(
                    detail = detail,
                    download = download,
                    onClick = {
                        if (detail.pages > BIG_ALBUM_PAGES) confirmBig = true else onStartDownload()
                    },
                    onPause = onPauseDownload,
                    onCancel = onCancelDownload,
                )
            }
        }

        // tags 可能为空数组，也可能有值 —— 两种都要能正常显示
        if (detail.tags.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                FlowRow(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    detail.tags.forEach { tag -> AssistChip(onClick = {}, label = { Text(tag) }) }
                }
            }
        }

        if (detail.desc.isNotBlank()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Text(
                    text = detail.desc,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(14.dp),
                )
            }
        }
    }
}

/**
 * 下载按钮。按下载状态换文案与动作：
 * 没下过 → 下载 / 排队中 → 取消 / 下载中 → 暂停 / 已暂停或失败 → 继续 / 已完成 → 提示去书架看。
 *
 * 大本子的体积确认在调用方做（[DetailContent] 里的 `confirmBig`）。
 */
@Composable
private fun DownloadButton(
    detail: AlbumDetail,
    download: DownloadEntity?,
    onClick: () -> Unit,
    onPause: () -> Unit,
    onCancel: () -> Unit,
) {
    val status = download?.status

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(
            onClick = {
                when (status) {
                    DownloadStatus.RUNNING, DownloadStatus.QUEUED -> onPause()
                    else -> onClick()
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                when (status) {
                    null -> "下载整本"
                    DownloadStatus.QUEUED -> "排队中…（点按暂停）"
                    DownloadStatus.RUNNING ->
                        "下载中 ${download.doneCount} / ${download.pageCount}（点按暂停）"
                    DownloadStatus.PAUSED -> "继续下载（${download.doneCount} / ${download.pageCount}）"
                    DownloadStatus.DONE -> "已下载 ${download.pageCount} 页 · 去书架看"
                    DownloadStatus.FAILED -> "重试下载"
                    DownloadStatus.CANCELLED -> "继续下载"
                },
            )
        }

        if (status == DownloadStatus.RUNNING || status == DownloadStatus.PAUSED) {
            LinearProgressIndicator(
                progress = { download?.progress ?: 0f },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (download?.status?.isActive == true) {
            TextButton(onClick = onCancel) { Text("取消下载") }
        }

        if (download?.status == DownloadStatus.FAILED) {
            Text(
                text = download.error ?: "下载失败",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        if (detail.pages > 0) {
            Text(
                text = "存到应用私有目录，约 ${detail.pages / 2} MB（估算）",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
