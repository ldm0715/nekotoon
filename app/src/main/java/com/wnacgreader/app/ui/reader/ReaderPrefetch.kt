package com.wnacgreader.app.ui.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil3.compose.LocalPlatformContext
import coil3.imageLoader
import coil3.size.Size
import com.wnacgreader.app.data.repo.ReaderPage
import com.wnacgreader.app.ui.common.LocalWorkMode
import com.wnacgreader.app.ui.common.buildWorkSafeRequest
import com.wnacgreader.app.ui.common.imagesSuppressed

/**
 * 往后预热几页。
 *
 * 三种模式都用这一对常数：[PREFETCH_AHEAD] 页 × 按显示尺寸解码 ≈ 25MB（四页），
 * 一次正常翻页的间隔（秒级）足够网络取完，再多就是白占内存与带宽。
 */
private const val PREFETCH_AHEAD = 2

/**
 * 往**前**也预热同样多页。
 *
 * 2026-09-19 之前只有向后 2 页。补上向前是因为进度条现在可以拖了（见
 * `docs/changes/reader-progress-prefetch-and-zoom-float.md`）：往回拖和往前拖一样常见，
 * 而回头的页往往已经掉出内存缓存，不预热就得现等。
 */
private const val PREFETCH_BEHIND = 2

/** 尾页（「已经是最后一张了」）在 `LazyColumn` 里的 key。它不是一个 `ReaderPage`。 */
const val END_PAGE_KEY = "reader-end"

/**
 * 三种阅读模式共用的**页图预热**。
 *
 * 返回一个 `prefetch(center)` 回调：以 [center] 页为中心，把前后各
 * [PREFETCH_BEHIND] / [PREFETCH_AHEAD] 页的图按**显示尺寸**解出来塞进 Coil 的请求队列。
 * 滚到位时直接命中内存缓存，不再「每一页落地都是刚加载出来」。
 *
 * 调用方只需要把「当前页」喂进来：
 *
 * ```kotlin
 * val prefetch = rememberPrefetcher(pages, highSpeed)
 * LaunchedEffect(prefetch, listState) {
 *     snapshotFlow { listState.firstVisibleItemIndex }.distinctUntilChanged().collect(prefetch)
 * }
 * ```
 *
 * ## ⚠️ 等价性是命门
 *
 * Coil 的内存缓存按 `(data, size, extras)` 找条目。预热与显示必须走**同一条**
 * [buildWorkSafeRequest]，同样的磁盘 key、同样的 workMode extras、**同样的解码尺寸**。
 * 尺寸按「屏宽 × 页面宽高比」算，必须与 `ZoomablePage` 的 `fillMaxWidth + aspectRatio`
 * 占位在组件里解析出的约束尺寸一致（页面缺 `w`/`h` 时两边用同一个回落值 `0.72f`）。
 * **改任何一边的请求构造，另一边必须跟。**
 *
 * ## 为什么是「定长有界」
 *
 * 项目曾有一版给 Coil 的请求**没指定尺寸**，Coil 会按**原图尺寸**解码
 * （样本 `1813×2560` ≈ 18MB/张），预加载 4 张就 ~74MB —— 被否掉的是**那个**，
 * 不是「预加载」这个动作。这里永远是定长 4 页 + 按显示尺寸解码，上面还有
 * `AppContainer` 的内存缓存上限兜底。
 *
 * 本地已下载的页不预热（解码是瞬时磁盘读，预热只会白占一份缓存）；
 * `WorkMode.NO_IMAGES` 下整条不做。
 */
@Composable
fun rememberPrefetcher(
    pages: List<ReaderPage>,
    highSpeed: Boolean,
): (Int) -> Unit {
    val workMode = LocalWorkMode.current
    val context = LocalPlatformContext.current
    val imageLoader = context.imageLoader

    // ⚠️ 必须在组合期取，不能放进滚动回调里现算 —— 那样每次滚动都要过一遍 density。
    val screenWidthPx = with(LocalDensity.current) {
        LocalConfiguration.current.screenWidthDp.dp.toPx()
    }.toInt()

    // 返回的 lambda 以 pages / highSpeed / workMode 这几个值为键 `remember`，所以换书 /
    // 换画质 / 换工作模式时，**已预热集合与 lambda 一起作废**，调用方的
    // `LaunchedEffect(prefetch)` 也随之重启。两者必须同生共死，否则会出现
    // 「换画质之后同一页再也不预热」。
    return remember(pages, highSpeed, workMode, screenWidthPx) {
        // snapshotFlow 在滚动中连续发值，没有它同一页会被反复 enqueue
        val prefetched = mutableSetOf<Int>()

        val prefetch: (Int) -> Unit = prefetch@{ center ->
            if (imagesSuppressed(workMode)) return@prefetch
            val first = (center - PREFETCH_BEHIND).coerceAtLeast(0)
            val last = (center + PREFETCH_AHEAD).coerceAtMost(pages.lastIndex)
            // center 可能是尾页那一项（页码 ≥ pages.size），夹完之后上界可能压到下界底下。
            // 实测算下来最多差 2，所以这里只是保险，不是主要的正确性来源。
            if (first > last) return@prefetch
            for (index in first..last) {
                if (index in prefetched) continue
                val page = pages[index]
                prefetched += index
                // 本地页解码是瞬时磁盘读，预热只会白占一份内存缓存
                if (page.localFile != null) continue
                val request = buildWorkSafeRequest(
                    context = context,
                    data = page.dataFor(highSpeed),
                    mode = workMode,
                    size = Size(screenWidthPx, prefetchHeightPx(page, screenWidthPx)),
                ) ?: continue
                imageLoader.enqueue(request)
            }
        }
        prefetch
    }
}

/**
 * 预热解码的目标高（也是尾页占位高度的一半来源）。与 `ZoomablePage` 的 `aspectRatio`
 * 占位同一套宽高比（页面缺 `w`/`h` 时同样回落 `0.72f`）—— 两边对不上，内存缓存就不认。
 */
internal fun prefetchHeightPx(page: ReaderPage, widthPx: Int): Int {
    val aspect = if (page.width > 0 && page.height > 0) {
        page.width.toFloat() / page.height.toFloat()
    } else {
        0.72f
    }
    return (widthPx / aspect).toInt()
}
