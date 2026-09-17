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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.wnacgreader.app.data.api.coverUrl
import com.wnacgreader.app.data.api.dto.AlbumDetail
import com.wnacgreader.app.ui.common.ErrorBox
import com.wnacgreader.app.ui.common.LoadingBox
import com.wnacgreader.app.ui.common.LocalWorkMode
import com.wnacgreader.app.ui.common.maskedTitle
import com.wnacgreader.app.ui.common.workSafeImageModel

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
        else -> DetailContent(state.detail!!, imgDomains, onRead, modifier)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailContent(
    detail: AlbumDetail,
    imgDomains: List<String>,
    onRead: (AlbumDetail) -> Unit,
    modifier: Modifier = Modifier,
) {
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
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                    }
                }

                // 一本作品 = 一个平铺的图片列表，API 没有章节概念（用 495 页样本核实过）
                Button(
                    onClick = { onRead(detail) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("开始阅读（${detail.pages} 页）")
                }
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
