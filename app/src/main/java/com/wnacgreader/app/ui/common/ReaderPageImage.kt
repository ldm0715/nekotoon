package com.wnacgreader.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.wnacgreader.app.data.net.RetryBackoff
import com.wnacgreader.app.data.repo.ReaderPage
import com.wnacgreader.app.ui.theme.Spacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 页图本体 + **同一条 URL 的失败重试** + **等待提示**。只管画图，失败到什么程度由调用方决定。
 *
 * 抽出来是因为页图现在有两个展示位：阅读器的整页图（大、要报错和重试入口）
 * 和详情页的内容预览九宫格（小、失败就画个页码）。
 *
 * ## ⚠️ 这里**不换图片域名**
 *
 * 2026-09-18 删掉了「失败就换下一个图片域名重试」的降级链。**全 App 只有一个
 * 全局图片域名**（设置页选的那个），由 `ReaderRepo.pages()` 在拉页图列表时
 * 一次性定死。选哪个域名是用户的决定，程序自作主张只会让用户固定的域名形同虚设 ——
 * 和之前删掉「自动换线路」是同一条原则。
 *
 * 失败时的做法回到官方那一条：**同一条 URL 按 [RetryBackoff] 重试**
 * （官方 `doPage` 的逐页 `{attempt, until}`，2/4/8/16/30s）。签名过期时原地重试
 * 永远不会成功，所以有次数上限，到顶就交给 [onExhausted]，由调用方给出
 * 「重试 / 重新加载整本」出口。
 *
 * ## ⚠️ 调用方必须自己处理「不出图」档
 *
 * [workSafeImageModel] 在 `NO_IMAGES` 下返回 `null`，`AsyncImage` 拿到 null
 * 什么都不画 —— 不会触发 `onError`，所以重试不会推进，也就**永远不会**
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
 * @param highSpeed 优先用低画质版（`lq`）。阅读器的高画质设置直接传它；
 *   详情页的预览缩略图只有一百多 dp，也传 `true` —— 实测 `lq` 版约 136KB，
 *   原图约 572KB，八张预览能省下三兆多流量。
 * @param onExhausted 重试到顶之后画什么。两个参数：页号（从 1 起），
 *   以及**把重试计数清零**的动作 ——「重试」按钮就是这个。
 * @param waitHint 是否显示等待提示。**阅读器开，九宫格缩略图关** ——
 *   一百多 dp 的小格子里塞不下，而且那里失败就画页码，本来就不需要进度。
 * @param colorFilter 阅读器的画面调节滤镜（灰度/饱和度/亮度/对比度）。默认 null = 不处理。
 *   ⚠️ 调用方要 `remember` 住这个值，见 `ImageAdjust.toColorFilter`。
 */
@Composable
fun ReaderPageImage(
    page: ReaderPage,
    highSpeed: Boolean,
    onExhausted: @Composable (pageNumber: Int, onRetry: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    waitHint: Boolean = false,
    colorFilter: ColorFilter? = null,
) {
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

    /**
     * 请求**已经发出去**了。
     *
     * 和 [loaded] 一起用来分三档占位文案：两者都 false 是「还没轮到这一页」，
     * `started && !loaded` 是「正在加载」。字面上差一帧的事，但对用户是
     * 「这里有东西，只是还没轮到」和「它在转」两种完全不同的读法。
     */
    var started by remember(page.index, highSpeed) { mutableStateOf(false) }
    var waitedSeconds by remember(page.index, highSpeed) { mutableIntStateOf(0) }

    LaunchedEffect(page.index, highSpeed, loaded, waitHint) {
        if (!waitHint || loaded) return@LaunchedEffect
        waitedSeconds = 0
        while (true) {
            delay(1_000L)
            waitedSeconds += 1
        }
    }

    // 本地文件只有一次机会：文件不在就是不在，重试没有意义
    val maxAttempts = if (page.localFile != null) 1 else MAX_ATTEMPTS

    if (attempt >= maxAttempts) {
        onExhausted(page.displayNumber) { attempt = 0 }
        return
    }

    Box(modifier = modifier) {
        // ⚠️ `key(workMode)`：换显示级别时**重建**图片节点，理由同 `AlbumCover`
        // 里那段 —— 不能指望 Coil 每次都自己认出"请求变了、要重画"。
        key(LocalWorkMode.current) {
            AsyncImage(
                model = workSafeImageModel(page.dataFor(highSpeed)),
                contentDescription = null,
                contentScale = contentScale,
                colorFilter = colorFilter,
                onLoading = { started = true },
                onSuccess = { loaded = true },
            onError = {
                if (!backingOff) {
                    val next = attempt + 1
                    if (next >= maxAttempts) {
                        // 没有下一次了，不用白白退避
                        attempt = next
                    } else {
                        backingOff = true
                        scope.launch {
                            // 官方 `doPage` 的逐页 `{attempt, until}`：换下一次尝试之前
                            // 先等 2/4/8/16/30s。以前这里是立即换下一个域名，
                            // 6 个候选域名背靠背打完 —— 一个失败页就是一次 6 连发。
                            delay(RetryBackoff.delayMillis(next))
                            attempt = next
                            backingOff = false
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
            )
        }

        // 还没出图时这块区域写什么。**三级递进**，见 [pendingHint]。
        //
        // 「还没轮到这一页」那档**不给转圈** —— 转圈的含义是"正在等"，而那一档是
        // "还没开始等"。给了转圈会让整屏都是转圈，反而分不出哪一页真的在等。
        if (waitHint && !loaded) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                if (started) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        strokeWidth = 2.dp,
                    )
                }
                Text(
                    text = pendingHint(page.displayNumber, started, waitedSeconds),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/**
 * 同一条 URL 最多试几次。
 *
 * 官方**没有上限** —— 退到 30 秒之后就一直是 30 秒，直到成功或被取消。
 * 本项目留一个上限，是为了让「加载失败 / 重新加载整本」那个出口可达：
 * `verify` 签名过期（实测 6 小时 UTC 网格轮换）时原地重试**永远不会成功**，
 * 必须让用户能重拉 `act=pages`。
 *
 * **取 4 是从官方时刻表反推的**，不是随手定的：官方的等待序列是 2/4/8/16/30，
 * 前三次退避累计 `2+4+8 = 14` 秒，跨过 [WAIT_HINT_SLOW_SECONDS] 的 8 秒分界，
 * 「已等待 {s} 秒」那段文案才真的会出现。取 3 的话累计只有 6 秒，
 * 官方那套两段式提示等于白做。
 */
private const val MAX_ATTEMPTS = 4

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
 * 低于这个秒数不显示「图片较大」。
 *
 * 官方是从 0 秒就显示那一句的，但本项目没有占位图 —— 照搬会让每一张正常加载的图都
 * 闪一下「图片较大」，快速翻页时尤其乱。
 *
 * ⚠️ 注意这一档**不再意味着"什么都不显示"**：低于它的这段是「正在加载，请稍候」+
 * 转圈（见 [pendingHint]）。「图片较大」只是第二档文案，不是"开始提示"的开关。
 */
private const val WAIT_HINT_GRACE_SECONDS = 2

/**
 * 还没出图时，那块区域写什么。**三级**：
 *
 * | 阶段 | 文案 | 有转圈吗 |
 * |---|---|---|
 * | 请求还没发出去（`!started`） | `第 N 页` | 否 |
 * | 已经在加载，未满 [WAIT_HINT_GRACE_SECONDS] 秒 | `正在加载，请稍候` | 是 |
 * | 超过 [WAIT_HINT_GRACE_SECONDS] 秒 | `图片较大，请稍候` | 是 |
 * | 超过 [WAIT_HINT_SLOW_SECONDS] 秒 | `已等待 {s} 秒，较大图片需要更久` | 是 |
 *
 * 第一档写页码而不是留白：那块区域本来就是黑的，给个序号至少让人知道
 * 「这里是第几页、只是还没轮到」，而不是「这里什么都没有」。
 */
private fun pendingHint(pageNumber: Int, started: Boolean, waitedSeconds: Int): String = when {
    !started -> "第 $pageNumber 页"
    waitedSeconds >= WAIT_HINT_SLOW_SECONDS -> "已等待 $waitedSeconds 秒，较大图片需要更久"
    waitedSeconds >= WAIT_HINT_GRACE_SECONDS -> "图片较大，请稍候"
    else -> "正在加载，请稍候"
}
