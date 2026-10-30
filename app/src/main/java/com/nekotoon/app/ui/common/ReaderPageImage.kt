package com.nekotoon.app.ui.common

import android.graphics.drawable.Animatable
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
import androidx.compose.runtime.compositionLocalOf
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
import coil3.asDrawable
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import com.nekotoon.app.data.net.RetryBackoff
import com.nekotoon.app.data.repo.ReaderPage
import com.nekotoon.app.ui.theme.Spacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 允许播放的页号集合；`null` = 不限，交给组合生命周期。
 *
 * 动图的播放由 Coil 内部那层 Accompanist `DrawablePainter` 驱动 —— 它是
 * `RememberObserver`，进组合 `start()`、离开组合 `stop()`。所以**「离屏停」大部分是白拿的**：
 * 纵向阅读器是 `LazyColumn`，滚出视口的 item 会被回收，那条路径**不需要**提供这个 local。
 *
 * 要补的只有 `HorizontalPager` 的模式：它的 `beyondViewportPageCount = 1` 会在左右各留
 * 一页「已组合但不可见」。动图专辑里每页都是动图，那两页会一直动，等于常驻两个动图在烧
 * CPU（原生动画 + 每帧 draw invalidation）。这两个模式用它显式把播放限制在当前页 / spread。
 * `beyondViewportPageCount` 不跟着调小 —— 它同时承担「划过去就有图」的手感。
 */
val LocalPlayingPages = compositionLocalOf<Set<Int>?> { null }

/**
 * 页图本体 + **同一条 URL 的失败重试** + **等待提示**。只管画图，失败到什么程度由调用方决定。
 *
 * 抽出来是因为页图现在有两个展示位：阅读器的整页图（大、要报错和重试入口）
 * 和详情页的内容预览九宫格（小、失败就画个页码）。
 *
 * ## 动图
 *
 * 页图有可能是 GIF / 动态 WebP。解码器在 `AppContainer` 的 `components {}` 里注册，
 * 不在这里判断格式 —— Coil 靠文件头嗅探，静态图走不带动图的那条路，这里拿不到
 * `Animatable`，也就什么都不做。
 *
 * 播放范围由 [LocalPlayingPages] 决定：进屏播、离屏停。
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
 * ## 占位与等待提示
 *
 * 图没到之前这块区域**始终显示页码**（格子的尺寸早就由调用方预分配好了）。
 * 在那之上，等页超过 [WAIT_HINT_GRACE_SECONDS] 秒才**额外**叠一个转圈 + 官方
 * Fn #14085 的两段式文案（不到 8 秒「圖片較大請稍候」，满 8 秒换「已等待 {s} 秒」）。
 *
 * ⚠️ 「延后到 2 秒」不是观感偏好，是**性能要求** —— 转圈是无限动画、秒数每秒
 * 重组一次子树，详见渲染段那里的说明。
 *
 * @param highSpeed 优先用低画质版（`lq`）。阅读器的高画质设置直接传它；
 *   详情页的预览缩略图只有一百多 dp，也传 `true` —— 实测 `lq` 版约 136KB，
 *   原图约 572KB，八张预览能省下三兆多流量。
 * @param onExhausted 重试到顶之后画什么。两个参数：页号（从 1 起），
 *   以及**把重试计数清零**的动作 ——「重试」按钮就是这个。
 * @param waitHint 是否显示**页码占位 + 等待提示**。**阅读器开，九宫格缩略图关** ——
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

    // 已经拿到图了。拿到之前那块区域显示页码占位（见下面的渲染段）。
    var loaded by remember(page.index, highSpeed) { mutableStateOf(false) }

    /**
     * 请求**已经发出去**了。
     *
     * 只用来决定「要不要开始计时」—— 页码占位是**无条件**显示的，不看这个。
     */
    var started by remember(page.index, highSpeed) { mutableStateOf(false) }

    /**
     * 已等待秒数。**按页累计，不随 attempt 归零** —— 官方那句「已等待 {s} 秒」
     * 说的是这一页总共等了多久，不是某一次重试等了多久。
     */
    var waitedSeconds by remember(page.index, highSpeed) { mutableIntStateOf(0) }

    // 动图才拿得到的 `Animatable`（静态图是 null）。非 null 时由下面那段接管播放/暂停。
    val context = LocalPlatformContext.current
    var animated by remember(page.index, highSpeed, LocalWorkMode.current) {
        mutableStateOf<Animatable?>(null)
    }

    // 当前这一页该不该动。见 [LocalPlayingPages] 的说明。
    val playing = LocalPlayingPages.current?.let { page.index in it } ?: true

    // ⚠️ 只切 `start()` / `stop()`，**绝不重建 drawable** —— 重建等于重新解一遍。
    // 静态图 `animated` 是 null，直接返回，不付任何代价。
    //
    // 恢复位置两边不一样，别写成一句「接着播」：28+ 的 `AnimatedImageDrawable` 从当前帧继续；
    // 26/27 的 `MovieDrawable.start()` 会把 `startTimeMillis` 重置，是从头播。
    LaunchedEffect(animated, playing) {
        val animatable = animated ?: return@LaunchedEffect
        if (playing) animatable.start() else animatable.stop()
    }

    // ⚠️ **`started` 必须在 key 里，且 `!started` 时必须直接返回。**
    //
    // 这个 `while (true)` 每秒写一次 `waitedSeconds`，而 `waitedSeconds` 是在本
    // composable 的**函数体内**读的 —— 等于每秒把整棵（含 `AsyncImage` 的）子树
    // 重组一次。请求还没发出去的那一档只写页码、根本不读它，让它空转就是纯亏：
    // 快速滚动时每个刚组合出来的格子都会挂上一个这样的常驻协程。
    LaunchedEffect(page.index, highSpeed, waitHint, started, loaded) {
        if (!waitHint || !started || loaded) return@LaunchedEffect
        waitedSeconds = 0
        while (true) {
            delay(1_000L)
            waitedSeconds += 1
        }
    }

    // 本地副本只有一次机会：不在就是不在，重试没有意义
    val maxAttempts = if (page.isLocal) 1 else MAX_ATTEMPTS

    if (attempt >= maxAttempts) {
        onExhausted(page.displayNumber) { attempt = 0 }
        return
    }

    Box(modifier = modifier) {
        // ⚠️ `key(workMode)`：换显示级别时**重建**图片节点，理由同 `AlbumCover`
        // 里那段 —— 不能指望 Coil 每次都自己认出"请求变了、要重画"。
        //
        // ⚠️⚠️ **`attempt` 必须在 key 里，否则退避重试是空的。** 重试只改了 `attempt`，
        //    `ImageRequest` 的数据没变，`AsyncImagePainter` 认为「输入没变」不会重启 ——
        //    一次失败之后这一页就再也不会重发，退避计数停在 1，连「重新加载整本」都出不来。
        //    换 key = 重建节点 = 新 painter = 真的重发。
        key(LocalWorkMode.current, attempt) {
            AsyncImage(
                model = workSafeImageModel(page.dataFor(highSpeed)),
                contentDescription = null,
                contentScale = contentScale,
                colorFilter = colorFilter,
                onLoading = { started = true },
                onSuccess = {
                    loaded = true
                    // 动图（GIF / 动态 WebP）能转成 `Animatable`，静态图转不出来。
                    // 同一个 drawable 实例就是 Coil 那个 painter 正在画的那一个，所以从这
                    // 里 start/stop 是有效的。
                    animated = it.result.image.asDrawable(context.resources) as? Animatable
                },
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

        // 图没到之前这块区域写什么。**页码是常驻占位，等待提示是叠在它上面的第二层。**
        //
        // ## 页码那一层
        //
        // 格子本身已经按正确尺寸预分配好了（上下滚动是 `ZoomablePage` 的
        // `aspectRatio(w/h)`，单页 / 双页是整屏），所以图没到的时候那是一块
        // **尺寸正确的纯黑**，位置不会因为图到了而跳。给它一个页号，用户就知道
        // 「这里是第几页、只是还没出图」，而不是「这里什么都没有」。
        // **三种阅读方式共用这一段**，行为一致。
        //
        // ⚠️ 这一层是**静态 `Text`**：不挂动画、不读 `waitedSeconds`、不看 `started`。
        // 组合一次画一次，快速滚动时每个格子的占位成本就是一个 `Text`。
        //
        // ## 等待提示那一层
        //
        // ⚠️ **必须等过 [WAIT_HINT_GRACE_SECONDS] 才出现。**
        // `CircularProgressIndicator` 是 M3 的不确定态 = **无限动画**，在场就每帧
        // 重绘；`waitedSeconds` 又每秒重组一次整棵子树。一上来就挂的话，正常速度
        // 翻过去的页（尤其是内存缓存命中、只差一帧就出图的那些）全都要白白创建
        // 再销毁一遍这两样东西 —— 这正是 2026-09-19 那轮「加了等待提示之后反而更卡」
        // 的来源。延后到 2 秒之后，**只有真的等久了的页**才付这个成本。
        if (waitHint && !loaded) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                Text(
                    text = "第 ${page.displayNumber} 页",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (started && waitedSeconds >= WAIT_HINT_GRACE_SECONDS) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        strokeWidth = 2.dp,
                    )
                    Text(
                        text = slowHint(waitedSeconds),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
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
 * 等待提示（转圈 + 文案）在这个秒数之前**完全不出现**。
 *
 * 官方是从 0 秒就显示「圖片較大請稍候」的。照搬有两个问题：
 *
 * 1. 每一张正常加载的图都要闪一下「图片较大」，快速翻页时尤其乱；
 * 2. 更要命的是**开销** —— 转圈是无限动画、秒数每秒重组一次子树，正常速度翻过去
 *    的页会白白创建再销毁这两样（详见调用处那段说明）。
 *
 * ⚠️ 这一档**不是「什么都不显示」**：页码占位是常驻的，一直都在。
 * 这个常量只决定「什么时候在页码下面**额外**加上转圈和等待文案」。
 */
private const val WAIT_HINT_GRACE_SECONDS = 2

/**
 * 等久了之后，页码**下面**那一行补充文案。**两级**：
 *
 * | 阶段 | 文案 |
 * |---|---|
 * | 过了 [WAIT_HINT_GRACE_SECONDS] | `图片较大，请稍候` |
 * | 过了 [WAIT_HINT_SLOW_SECONDS] | `已等待 {s} 秒，较大图片需要更久` |
 *
 * 官方 Fn #14085 那套两段式就是这两句。本项目只做了两处调整：**推迟**到
 * [WAIT_HINT_GRACE_SECONDS] 之后才出现，且始终**和页码一起**显示、不取代页码。
 */
private fun slowHint(waitedSeconds: Int): String =
    if (waitedSeconds >= WAIT_HINT_SLOW_SECONDS) {
        "已等待 $waitedSeconds 秒，较大图片需要更久"
    } else {
        "图片较大，请稍候"
    }
