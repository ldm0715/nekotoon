package com.wnacgreader.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.wnacgreader.app.data.repo.ReaderPage

/**
 * 页图本体 + **域名降级链**。只管画图，失败到什么程度由调用方决定。
 *
 * 抽出来是因为页图现在有两个展示位：阅读器的整页图（大、要报错和重试入口）
 * 和详情页的内容预览九宫格（小、失败就画个页码）。两者的取数逻辑
 * ——换域名逐个重试、从 [ReaderPage.rawUrl] 派生候选——完全一样。
 *
 * ## ⚠️ 调用方必须自己处理「不出图」档
 *
 * [workSafeImageModel] 在 `NO_IMAGES` 下返回 `null`，`AsyncImage` 拿到 null
 * 什么都不画 —— 不会触发 `onError`，所以降级链不会前进，也就**永远不会**
 * 调到 [onExhausted]。结果是一个空白格子，不会泄露任何东西（失败是安全的），
 * 但也不好看。
 *
 * 所以常规做法是调用方先判 `imagesSuppressed(LocalWorkMode.current)`，
 * 自己渲染页码占位（`ZoomablePage` 和详情页预览都是这么做的）。
 *
 * @param highSpeed 优先用低画质版（`lq`）。阅读器的高画质设置直接传它；
 *   详情页的预览缩略图只有一百多 dp，也传 `true` —— 实测 `lq` 版约 136KB，
 *   原图约 572KB，八张预览能省下三兆多流量。
 * @param onExhausted 所有域名都失败后画什么。两个参数：页号（从 1 起），
 *   以及**把降级链拨回第一个候选**的重试动作 —— 调用方通常要提供「重试」按钮，
 *   而这个状态在函数内部，只能这样传出去。
 */
@Composable
fun ReaderPageImage(
    page: ReaderPage,
    highSpeed: Boolean,
    onExhausted: @Composable (pageNumber: Int, onRetry: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
) {
    val domains = LocalImgDomains.current

    // 换了页或换了画质就从头试。调用方重新拉页列表时通常会整块离开组合，
    // 所以这里不需要额外的 generation 计数。
    var attempt by remember(page.index, highSpeed) { mutableIntStateOf(0) }

    val chain = remember(page.index, highSpeed, page.url, domains) {
        // 本地文件优先，且只有它一个候选 —— 离线时换域名毫无意义
        page.localFile?.let { listOf<Any>(it) }
            ?: (listOf(page.urlFor(highSpeed)) + page.alternates(highSpeed, domains))
    }

    if (attempt >= chain.size) {
        onExhausted(page.displayNumber) { attempt = 0 }
        return
    }

    AsyncImage(
        model = workSafeImageModel(chain[attempt]),
        contentDescription = null,
        contentScale = contentScale,
        onError = { attempt += 1 },
        modifier = modifier,
    )
}
