package com.wnacgreader.app.ui.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import coil3.compose.AsyncImage
import com.wnacgreader.app.data.repo.ReaderPage
import com.wnacgreader.app.ui.common.LocalImgDomains
import com.wnacgreader.app.ui.common.workSafeImageModel

/**
 * 一页图，**带域名降级链**。
 *
 * 之前的实现是裸 `AsyncImage` —— 加载失败后什么都不做，用户看到一块永久黑屏，
 * 而且没有任何重试入口。这里按顺序换图片域名重试，全失败才报错。
 *
 * 全失败最常见的原因是 `verify` 签名过期（**实测按 6 小时 UTC 网格轮换**，
 * 单个 URL 有效期只有 0～6 小时），所以主要出口是「重新加载」（重拉 `act=pages`），
 * 而不是原地死重试。
 *
 * ⚠️ **本地文件不走降级链**：离线时换域名毫无意义。
 */
@Composable
fun PageImage(
    page: ReaderPage,
    highSpeed: Boolean,
    /** 重拉 `act=pages`。签名过期时这是唯一有效的动作。 */
    onReload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val domains = LocalImgDomains.current

    // ReaderContent 在 load() 期间会整个离开组合（门禁是 state.ready），
    // 所以重新加载后这里天然是干净的，不需要额外的 generation 计数。
    var attempt by remember(page.index, highSpeed) { mutableIntStateOf(0) }

    val chain = remember(page.index, highSpeed, page.url, domains) {
        // 本地文件优先，且只有它一个候选
        page.localFile?.let { listOf<Any>(it) }
            ?: (listOf(page.urlFor(highSpeed)) + page.alternates(highSpeed, domains))
    }

    if (attempt >= chain.size) {
        PageLoadFailed(
            pageNumber = page.displayNumber,
            offline = page.localFile != null,
            onRetry = { attempt = 0 },
            onReload = onReload,
            modifier = modifier,
        )
        return
    }

    AsyncImage(
        model = workSafeImageModel(chain[attempt]),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        onError = { attempt += 1 },
        modifier = modifier.fillMaxSize(),
    )
}

@Composable
private fun PageLoadFailed(
    pageNumber: Int,
    offline: Boolean,
    onRetry: () -> Unit,
    onReload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = if (offline) {
                "第 $pageNumber 页的本地文件读不出来了"
            } else {
                "第 $pageNumber 页加载失败\n（各图片域名都试过了）"
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
        )
        TextButton(onClick = onRetry) { Text("重试") }
        // 离线模式下换域名 / 重拉页列表都没有意义，只留重试
        if (!offline) {
            TextButton(onClick = onReload) { Text("重新加载整本") }
        }
    }
}
