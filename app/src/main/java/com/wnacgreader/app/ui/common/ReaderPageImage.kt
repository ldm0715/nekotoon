package com.wnacgreader.app.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import coil3.compose.AsyncImage
import com.wnacgreader.app.data.net.RetryBackoff
import com.wnacgreader.app.data.repo.ReaderPage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 页图本体 + **域名降级链** + **等待提示**。只管画图，失败到什么程度由调用方决定。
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
 * ## 等待提示（官方 Fn #14085）
 *
 * 官方阅读器在页面迟迟不出来时按**已等待秒数**给反馈：不到 8 秒显示
 * 「圖片較大請稍候」，等满 8 秒换成「已等待 {s} 秒,較大圖片需要更久」。
 *
 * 这个提示在本项目里**不是可选的装饰**：加上逐页退避之后，6 个候选域名全失败
 * 最长要 `2+4+8+16+30 = 60` 秒才轮到 [onExhausted]，没有提示的话这 60 秒
 * 用户只能盯着一块空白页。
 *
 * @param highSpeed 优先用低画质版（`lq`）。阅读器的高画质设置直接传它；
 *   详情页的预览缩略图只有一百多 dp，也传 `true` —— 实测 `lq` 版约 136KB，
 *   原图约 572KB，八张预览能省下三兆多流量。
 * @param onExhausted 所有域名都失败后画什么。两个参数：页号（从 1 起），
 *   以及**把降级链拨回第一个候选**的重试动作 —— 调用方通常要提供「重试」按钮，
 *   而这个状态在函数内部，只能这样传出去。
 * @param waitHint 是否显示等待提示。**阅读器开，九宫格缩略图关** ——
 *   一百多 dp 的小格子里塞不下，而且那里失败就画页码，本来就不需要进度。
 */
@Composable
fun ReaderPageImage(
    page: ReaderPage,
    highSpeed: Boolean,
    onExhausted: @Composable (pageNumber: Int, onRetry: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    waitHint: Boolean = false,
) {
    val domains = LocalImgDomains.current

    // 换了页或换了画质就从头试。调用方重新拉页列表时通常会整块离开组合，
    // 所以这里不需要额外的 generation 计数。
    var attempt by remember(page.index, highSpeed) { mutableIntStateOf(0) }

    // 退避等待期间不再排程。`AsyncImage` 对同一次失败可能连报多次 `onError`，
    // 不挡一下会叠出一串并行的等待协程。
    var backingOff by remember(page.index, highSpeed) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // 已等待秒数。**按页累计，不随 attempt 归零** —— 官方那句「已等待 {s} 秒」
    // 说的是这一页总共等了多久，不是某一次重试等了多久。
    var loaded by remember(page.index, highSpeed) { mutableStateOf(false) }
    var waitedSeconds by remember(page.index, highSpeed) { mutableIntStateOf(0) }

    LaunchedEffect(page.index, highSpeed, loaded, waitHint) {
        if (!waitHint || loaded) return@LaunchedEffect
        waitedSeconds = 0
        while (true) {
            delay(1_000L)
            waitedSeconds += 1
        }
    }

    val chain = remember(page.index, highSpeed, page.url, domains) {
        // 本地文件优先，且只有它一个候选 —— 离线时换域名毫无意义
        page.localFile?.let { listOf<Any>(it) }
            ?: (listOf(page.urlFor(highSpeed)) + page.alternates(highSpeed, domains))
    }

    if (attempt >= chain.size) {
        onExhausted(page.displayNumber) { attempt = 0 }
        return
    }

    Box(modifier = modifier) {
        AsyncImage(
            model = workSafeImageModel(chain[attempt]),
            contentDescription = null,
            contentScale = contentScale,
            onSuccess = { loaded = true },
            // 换下一个候选域名之前先退避 —— 官方 `doPage` 的逐页 `{attempt, until}`，
            // 2/4/8/16/30s。以前这里是立即 `attempt += 1`，6 个候选域名背靠背打完，
            // 一个失败页就是一次 6 连发。
            onError = {
                if (!backingOff) {
                    backingOff = true
                    scope.launch {
                        delay(RetryBackoff.delayMillis(attempt + 1))
                        attempt += 1
                        backingOff = false
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (waitHint && !loaded && waitedSeconds >= WAIT_HINT_GRACE_SECONDS) {
            Text(
                text = waitHintText(waitedSeconds),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}

/**
 * 官方 Fn #14085 的 8 秒分界。
 *
 * ```js
 * r1 = 8;
 * if (!(!(r23 >= r1))) { … }        // r23 = 已等待秒数
 * case 1687: '圖片較大請稍候'          // < 8s
 * case 1698: '已等待 {s} 秒,較大圖片需要更久'  // >= 8s
 * ```
 */
private const val WAIT_HINT_SLOW_SECONDS = 8

/**
 * 低于这个秒数不显示提示。
 *
 * 官方是从 0 秒就显示的，但本项目没有占位图，页面加载时那块区域本来就是空的 ——
 * 照搬会让每一张正常加载的图都闪一下「图片较大」，快速翻页时尤其乱。
 * 所以加一个宽限期，只让**真的卡住了**的页出现提示。
 */
private const val WAIT_HINT_GRACE_SECONDS = 2

private fun waitHintText(seconds: Int): String =
    if (seconds >= WAIT_HINT_SLOW_SECONDS) {
        "已等待 $seconds 秒，较大图片需要更久"
    } else {
        "图片较大，请稍候"
    }
