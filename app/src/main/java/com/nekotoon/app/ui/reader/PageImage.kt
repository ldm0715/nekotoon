package com.nekotoon.app.ui.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import com.nekotoon.app.data.repo.ReaderPage
import com.nekotoon.app.ui.common.AppTextButton
import com.nekotoon.app.ui.common.ReaderPageImage
import com.nekotoon.app.ui.common.SecondaryButton

/**
 * 阅读器的一整页图，**带同一条 URL 的失败重试**。
 *
 * 之前的实现是裸 `AsyncImage` —— 加载失败后什么都不做，用户看到一块永久黑屏，
 * 而且没有任何重试入口。现在会按官方 `doPage` 的退避（2/4/8/16/30s）原地重试几次，
 * 到顶才报错（重试逻辑本身在 [ReaderPageImage] 里，和详情页的预览缩略图共用）。
 *
 * ⚠️ **不换图片域名。** 域名是全局的那一个（设置页选），由 `ReaderRepo.pages()`
 * 一次性定死。加载失败只是失败 —— 要换域名请去设置页，程序不替你换。
 *
 * 全失败最常见的原因是 `verify` 签名过期（**实测按 6 小时 UTC 网格轮换**，
 * 单个 URL 有效期只有 0～6 小时），所以主要出口是「重新加载」（重拉 `act=pages`），
 * 而不是原地死重试。
 *
 * ⚠️ **「不出图」档由 [ZoomablePage] 在外层拦掉**，不会走到这里 ——
 * 走到这里时模型会是 `null`，[ReaderPageImage] 什么都画不出来。
 */
@Composable
fun PageImage(
    page: ReaderPage,
    highSpeed: Boolean,
    /** 重拉 `act=pages`。签名过期时这是唯一有效的动作。 */
    onReload: () -> Unit,
    modifier: Modifier = Modifier,
    /** 画面调节滤镜。调用方要 `remember` 住，见 `ImageAdjust.toColorFilter`。 */
    colorFilter: ColorFilter? = null,
) {
    ReaderPageImage(
        page = page,
        highSpeed = highSpeed,
        contentScale = ContentScale.Fit,
        colorFilter = colorFilter,
        // 开占位与等待提示：图没到之前这一格显示页码（格子尺寸已由 ZoomablePage
        // 预分配好），等超过 2 秒才额外叠转圈 + 文案。加了逐页退避之后，重试到顶
        // 最长要 14 秒才轮到下面的 onExhausted，中途不给反馈用户只能盯着空白页。
        // 见 ReaderPageImage 的说明。
        waitHint = true,
        onExhausted = { pageNumber, retry ->
            PageLoadFailed(
                pageNumber = pageNumber,
                // 本地副本不重试，所以「有本地副本」等价于「离线」
                offline = page.isLocal,
                onRetry = retry,
                onReload = onReload,
            )
        },
        modifier = modifier.fillMaxSize(),
    )
}

@Composable
private fun PageLoadFailed(
    pageNumber: Int,
    offline: Boolean,
    /** 把重试计数清零，原地再试一遍。 */
    onRetry: () -> Unit,
    /** 重拉 `act=pages`。签名过期时这才是有效的动作。 */
    onReload: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = if (offline) {
                // 「本地副本」而不是「本地文件」：下载位置可以由用户改成 SAF 文件夹，
                // 那时磁盘上躺着的是一个 content:// 文档，说「文件」对用户已经不准确了。
                "第 $pageNumber 页的本地副本读不出来了"
            } else {
                "第 $pageNumber 页加载失败"
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
        )
        // 主次分工同全 App 的错误态（`StateViews.ErrorBox`）：主要的那个走描边按钮，
        // 次要的走文字按钮 —— 别在这里另起一套裸 `TextButton`。
        SecondaryButton(onClick = onRetry) { Text("重试") }
        // 离线模式不重试：本地副本不在就是不在，重拉页列表也没意义
        if (!offline) {
            AppTextButton(onClick = onReload) { Text("重新加载整本") }
        }
    }
}
